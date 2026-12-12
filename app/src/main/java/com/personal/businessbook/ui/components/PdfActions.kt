package com.personal.businessbook.ui.components

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
fun PdfActions(fileName: String, enabled: Boolean, render: (OutputStream) -> Unit) =
    PdfActionsImpl(fileName, enabled, columns = null) { out, _ -> render(out) }

/**
 * Same as [PdfActions], but first asks which [columns] to include (all ticked by default).
 * [render] receives the indexes of the ticked columns.
 */
@Composable
fun PdfActions(fileName: String, enabled: Boolean, columns: List<String>, render: (OutputStream, Set<Int>) -> Unit) =
    PdfActionsImpl(fileName, enabled, columns) { out, selected -> render(out, selected ?: columns.indices.toSet()) }

private enum class PdfAction { SHARE, SAVE }

@Composable
private fun PdfActionsImpl(
    fileName: String,
    enabled: Boolean,
    columns: List<String>?,
    render: (OutputStream, Set<Int>?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentRender by rememberUpdatedState(render)
    var picking by remember { mutableStateOf<PdfAction?>(null) }
    // Columns chosen for the PDF being made right now (null = no picker, all columns).
    var chosen by remember { mutableStateOf<Set<Int>?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val selected = chosen
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)!!.use { currentRender(it, selected) } }.isSuccess
            }
            toast(context, if (ok) "PDF saved" else "Could not save PDF")
        }
    }

    fun share(selected: Set<Int>?) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "reports").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    File(dir, fileName).also { f -> f.outputStream().use { currentRender(it, selected) } }
                }.getOrNull()
            }
            if (file == null) toast(context, "Could not create PDF") else sharePdf(context, file)
        }
    }

    fun start(action: PdfAction, selected: Set<Int>?) {
        chosen = selected
        when (action) {
            PdfAction.SAVE -> saveLauncher.launch(fileName)
            PdfAction.SHARE -> share(selected)
        }
    }

    IconButton(enabled = enabled, onClick = { if (columns == null) start(PdfAction.SAVE, null) else picking = PdfAction.SAVE }) {
        Icon(AppIcons.Download, contentDescription = "Download PDF")
    }
    IconButton(enabled = enabled, onClick = { if (columns == null) start(PdfAction.SHARE, null) else picking = PdfAction.SHARE }) {
        Icon(Icons.Filled.Share, contentDescription = "Share PDF")
    }

    val action = picking
    if (action != null && columns != null) {
        ColumnPickerDialog(
            columns = columns,
            confirmLabel = if (action == PdfAction.SHARE) "Share" else "Download",
            onDismiss = { picking = null },
            onConfirm = { selected -> picking = null; start(action, selected) },
        )
    }
}

/**
 * Column chooser ("Columns in PDF", "Columns to show"): starts with [initial] ticked (all by default);
 * at least one must stay ticked. Returns the indexes of the ticked [columns].
 */
@Composable
fun ColumnPickerDialog(
    columns: List<String>,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Set<Int>) -> Unit,
    title: String = "Columns in PDF",
    initial: Set<Int> = columns.indices.toSet(),
) {
    var selected by remember(columns) { mutableStateOf(initial) }
    val allSelected = selected.size == columns.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    "Date is always included.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = allSelected, role = Role.Checkbox) {
                            selected = if (it) columns.indices.toSet() else emptySet()
                        }
                        .padding(vertical = 4.dp),
                ) {
                    Checkbox(checked = allSelected, onCheckedChange = null)
                    Text("Select all", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 12.dp))
                }
                HorizontalDivider()
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    columns.forEachIndexed { i, title ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(value = i in selected, role = Role.Checkbox) {
                                    selected = if (it) selected + i else selected - i
                                }
                                .padding(vertical = 2.dp),
                        ) {
                            Checkbox(checked = i in selected, onCheckedChange = null)
                            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
                if (selected.isEmpty()) {
                    Text(
                        "Tick at least one column.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = { onConfirm(selected) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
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
    val safe = businessName.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifEmpty { "DailyNotes" }
    return "$safe-$part.pdf"
}
