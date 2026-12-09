package com.personal.businessbook.ui.components

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/**
 * Top-bar actions: Share PDF and Download (save) PDF.
 * [render] writes the PDF bytes to the given stream; it runs on a background thread.
 * Download uses Android's "Save as" picker, so no storage permission is needed.
 */
@Composable
fun PdfActions(fileName: String, enabled: Boolean, render: (OutputStream) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentRender by rememberUpdatedState(render)

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)!!.use { currentRender(it) } }.isSuccess
            }
            toast(context, if (ok) "PDF saved" else "Could not save PDF")
        }
    }

    IconButton(enabled = enabled, onClick = { saveLauncher.launch(fileName) }) {
        Icon(AppIcons.Download, contentDescription = "Download PDF")
    }
    IconButton(
        enabled = enabled,
        onClick = {
            scope.launch {
                val file = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
                        dir.listFiles()?.forEach { it.delete() }
                        File(dir, fileName).also { f -> f.outputStream().use { currentRender(it) } }
                    }.getOrNull()
                }
                if (file == null) toast(context, "Could not create PDF") else sharePdf(context, file)
            }
        },
    ) { Icon(Icons.Filled.Share, contentDescription = "Share PDF") }
}

private fun sharePdf(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/pdf")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share report"))
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

/** "Sri-Ganesh-Stores-Payments-2026-12.pdf" — safe file name built from the business name. */
fun pdfFileName(businessName: String, part: String): String {
    val safe = businessName.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifEmpty { "BusinessBook" }
    return "$safe-$part.pdf"
}
