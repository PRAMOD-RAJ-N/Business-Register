package com.personal.businessbook.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One business. Each business has its own database file [dbName], so data can never mix. */
data class Business(val id: Long, val name: String, val dbName: String)

/** List of businesses, kept in local preferences (backup to cloud is disabled app-wide). */
class BusinessRegistry(private val context: Context) {
    private val prefs = context.getSharedPreferences("businesses", Context.MODE_PRIVATE)
    private val _businesses = MutableStateFlow(loadOrCreate())
    val businesses: StateFlow<List<Business>> = _businesses.asStateFlow()

    fun get(id: Long): Business? = _businesses.value.firstOrNull { it.id == id }

    /** Returns an error message, or null if [name] can be used. */
    fun validateName(name: String, excludingId: Long? = null): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "Enter a business name"
            n.length > MAX_NAME -> "Keep it under $MAX_NAME characters"
            _businesses.value.any { it.id != excludingId && it.name.equals(n, ignoreCase = true) } -> "This business already exists"
            else -> null
        }
    }

    fun add(name: String): Business {
        val id = (_businesses.value.maxOfOrNull { it.id } ?: 0L) + 1
        val business = Business(id, name.trim(), "business_$id.db")
        save(_businesses.value + business)
        return business
    }

    fun rename(id: Long, name: String) = save(_businesses.value.map { if (it.id == id) it.copy(name = name.trim()) else it })

    /** Deletes the business and its whole database. Its database must be closed first. */
    fun delete(id: Long) {
        val business = get(id) ?: return
        context.deleteDatabase(business.dbName)
        save(_businesses.value.filterNot { it.id == id })
    }

    /** Used by restore: replace the whole list (database files are written by the caller). */
    fun replaceAll(list: List<Business>) = save(list)

    private fun save(list: List<Business>) {
        val json = JSONArray()
        list.forEach { json.put(JSONObject().put("id", it.id).put("name", it.name).put("db", it.dbName)) }
        prefs.edit().putString(KEY, json.toString()).commit()
        _businesses.value = list
    }

    private fun loadOrCreate(): List<Business> {
        val raw = prefs.getString(KEY, null)
        if (raw != null) {
            val json = JSONArray(raw)
            return (0 until json.length()).map { i ->
                json.getJSONObject(i).let { Business(it.getLong("id"), it.getString("name"), it.getString("db")) }
            }
        }
        // First run of the multi-business version: existing data (if any) becomes the first business.
        val legacy = context.getDatabasePath(LEGACY_DB).exists()
        val first = Business(1, DEFAULT_NAME, if (legacy) LEGACY_DB else "business_1.db")
        val json = JSONArray().put(JSONObject().put("id", first.id).put("name", first.name).put("db", first.dbName))
        prefs.edit().putString(KEY, json.toString()).commit()
        return listOf(first)
    }

    companion object {
        const val MAX_NAME = 40
        const val DEFAULT_NAME = "My Business"
        private const val KEY = "list"
        private const val LEGACY_DB = "business_book.db"
    }
}
