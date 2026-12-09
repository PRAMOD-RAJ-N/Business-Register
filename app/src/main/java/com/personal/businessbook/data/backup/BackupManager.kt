package com.personal.businessbook.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.personal.businessbook.data.Business
import com.personal.businessbook.data.BusinessRegistry
import com.personal.businessbook.data.DB_VERSION
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A decrypted and checked backup, ready to be shown to the user and restored. */
class BackupContents internal constructor(
    val createdAt: Long,
    val appVersionName: String,
    val dbVersion: Int,
    val businessNames: List<String>,
    internal val businesses: List<Business>,
    internal val files: Map<String, ByteArray>,
)

/**
 * Makes and restores password-protected backups of all businesses.
 *
 * Backup = [BackupCrypto] encryption of a ZIP holding `manifest.json` and `db/<dbName>` for each
 * business whose database file exists.
 */
class BackupManager(context: Context, private val registry: BusinessRegistry) {
    private val context = context.applicationContext ?: context

    /** Encrypted backup of ALL businesses. Caller guarantees no business database is open. */
    suspend fun writeBackup(out: OutputStream, password: String): Unit = withContext(Dispatchers.IO) {
        val businesses = registry.businesses.value
        val zipBytes = ByteArrayOutputStream()
        ZipOutputStream(zipBytes).use { zip ->
            val manifest = JSONObject()
                .put("format", FORMAT)
                .put("createdAt", System.currentTimeMillis())
                .put("appVersionName", appVersionName())
                .put("dbVersion", DB_VERSION)
            val list = JSONArray()
            businesses.forEach { list.put(JSONObject().put("id", it.id).put("name", it.name).put("db", it.dbName)) }
            manifest.put("businesses", list)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            for (business in businesses) {
                val file = context.getDatabasePath(business.dbName)
                if (!file.exists()) continue // never opened: listed in manifest only
                checkpoint(file)
                zip.putNextEntry(ZipEntry(DB_PREFIX + business.dbName))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        out.write(BackupCrypto.encrypt(zipBytes.toByteArray(), password))
        out.flush()
    }

    /** Reads, decrypts and checks a backup. Changes nothing. Throws [BackupException] with a user-readable message. */
    suspend fun readBackup(input: InputStream, password: String): BackupContents = withContext(Dispatchers.IO) {
        val data = readLimited(input)
        val plain = BackupCrypto.decrypt(data, password)
        parse(plain)
    }

    /** Replaces ALL businesses on this phone with the backup. Caller guarantees no database is open. */
    suspend fun restore(contents: BackupContents): Unit = withContext(Dispatchers.IO) {
        if (contents.businesses.isEmpty()) throw BackupException("This backup has no businesses.")
        // 1) Write every backup file to a temporary file first. If anything fails here,
        //    the data currently on the phone is left completely untouched.
        val staged = LinkedHashMap<File, File>() // temp -> final target
        try {
            for ((name, bytes) in contents.files) {
                val target = context.getDatabasePath(name)
                target.parentFile?.mkdirs()
                val temp = File(target.parentFile, "$name.restore-tmp")
                temp.outputStream().use { stream ->
                    stream.write(bytes)
                    stream.fd.sync()
                }
                staged[temp] = target
            }
        } catch (e: Exception) {
            staged.keys.forEach { it.delete() }
            throw IOException("Could not prepare the restore: ${e.message}", e)
        }
        // 2) Only now remove the current businesses, then move the staged files into place
        //    (a rename in the same folder, which does not fail for lack of space).
        registry.businesses.value.forEach { context.deleteDatabase(it.dbName) }
        contents.businesses.forEach { context.deleteDatabase(it.dbName) }
        for ((temp, target) in staged) {
            if (!temp.renameTo(target)) {
                staged.keys.forEach { it.delete() }
                throw IOException("Could not write ${target.name}")
            }
        }
        registry.replaceAll(contents.businesses)
    }

    private fun checkpoint(file: File) {
        val wal = File(file.path + "-wal")
        if (!wal.exists()) return
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        } finally {
            db.close()
        }
    }

    private fun appVersionName(): String = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_FILE_BYTES) throw BackupException("This file is too large to be a Business Book backup.")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun parse(plain: ByteArray): BackupContents {
        var manifestText: String? = null
        val files = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(plain)).use { zip ->
                var total = 0L
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    val isManifest = name == MANIFEST
                    val dbName = if (name.startsWith(DB_PREFIX)) name.removePrefix(DB_PREFIX) else null
                    if (entry.isDirectory || !(isManifest || (dbName != null && SAFE_DB_NAME.matches(dbName)))) throw damaged()
                    if (isManifest && manifestText != null) throw damaged()
                    if (dbName != null && files.containsKey(dbName)) throw damaged()
                    val bytes = readEntry(zip, MAX_UNZIPPED_BYTES - total)
                    total += bytes.size
                    if (isManifest) manifestText = String(bytes, Charsets.UTF_8) else files[dbName!!] = bytes
                    zip.closeEntry()
                }
            }
        } catch (e: ZipException) {
            throw damaged()
        } catch (e: IOException) {
            throw damaged()
        }

        val manifest = try {
            JSONObject(manifestText ?: throw damaged())
        } catch (e: JSONException) {
            throw damaged()
        }
        try {
            val format = manifest.getInt("format")
            val dbVersion = manifest.getInt("dbVersion")
            if (format > FORMAT || dbVersion > DB_VERSION) {
                throw BackupException("This backup was made by a newer version of the app. Update the app first.")
            }
            if (format < 1) throw damaged()
            val list = manifest.getJSONArray("businesses")
            val businesses = (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                Business(o.getLong("id"), o.getString("name"), o.getString("db"))
            }
            if (businesses.any { !SAFE_DB_NAME.matches(it.dbName) }) throw damaged()
            if (businesses.map { it.dbName }.toSet().size != businesses.size) throw damaged()
            if (businesses.map { it.id }.toSet().size != businesses.size) throw damaged()
            val listed = businesses.map { it.dbName }.toSet()
            if (!listed.containsAll(files.keys)) throw damaged()
            return BackupContents(
                createdAt = manifest.getLong("createdAt"),
                appVersionName = manifest.optString("appVersionName", "?"),
                dbVersion = dbVersion,
                businessNames = businesses.map { it.name },
                businesses = businesses,
                files = files,
            )
        } catch (e: JSONException) {
            throw damaged()
        }
    }

    private fun readEntry(zip: ZipInputStream, remaining: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = zip.read(buffer)
            if (n < 0) break
            total += n
            if (total > remaining) throw damaged()
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun damaged() = BackupException("This backup file is damaged.")

    companion object {
        const val MIME_TYPE = "application/octet-stream"
        private const val FORMAT = 1
        private const val MANIFEST = "manifest.json"
        private const val DB_PREFIX = "db/"
        private const val MAX_FILE_BYTES = 200L * 1024 * 1024
        private const val MAX_UNZIPPED_BYTES = 512L * 1024 * 1024
        private val SAFE_DB_NAME = Regex("^[A-Za-z0-9_.-]+\\.db$")

        fun suggestedFileName(date: LocalDate): String = "BusinessBook-backup-$date.bbk"
    }
}
