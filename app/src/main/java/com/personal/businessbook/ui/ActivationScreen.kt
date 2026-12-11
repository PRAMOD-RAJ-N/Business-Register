package com.personal.businessbook.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.businessbook.Branding
import com.personal.businessbook.data.LicenseStore
import com.personal.businessbook.ui.components.DeveloperCredit
import com.personal.license.License
import com.personal.license.LicenseCheck
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Shown before anything else until this phone has a valid activation code. */
@Composable
fun ActivationScreen(license: LicenseStore) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val shownId = License.formatDeviceId(license.deviceId)
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val status = license.status

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Activate Daily Notes", style = MaterialTheme.typography.titleLarge)
            Text(
                if (status is LicenseCheck.Expired) {
                    "Your licence ended on ${formatDay(status.expiryDay)}. Ask for a new activation code to continue. " +
                        "Your data is safe and will be back after activation."
                } else {
                    "This copy of Daily Notes needs an activation code for this phone."
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )

            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("1. Send this Device ID to the seller", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Text(
                            shownId,
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(shownId)) }) { Text("Copy") }
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Daily Notes activation request\nDevice ID: $shownId")
                            }
                            context.startActivity(Intent.createChooser(send, "Send Device ID"))
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = null, Modifier.size(18.dp))
                            Text("Share", Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }

            Text(
                "2. Paste the activation code you receive",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = code,
                onValueChange = { code = it; error = null },
                label = { Text("Activation code") },
                minLines = 3,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { clipboard.getText()?.text?.let { code = it; error = null } },
                    modifier = Modifier.weight(1f),
                ) { Text("Paste") }
                Button(
                    onClick = {
                        error = when (val r = license.activate(code)) {
                            is LicenseCheck.Expired -> "This code ended on ${formatDay(r.expiryDay)}. Ask for a new one."
                            is LicenseCheck.Valid -> null
                            else -> "This code is not valid for this phone. Check that it was made for Device ID $shownId."
                        }
                    },
                    enabled = code.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text("Activate") }
            }

            Text(
                "Need a code? Contact ${Branding.SUPPORT_EMAIL}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            DeveloperCredit()
        }
    }
}

/** "Lifetime" or "Valid till 10 Dec 2027", for App settings. */
fun licenceSummary(status: LicenseCheck): String = when (status) {
    is LicenseCheck.Valid -> status.expiryDay?.let { "Valid till ${formatDay(it)}" } ?: "Lifetime"
    is LicenseCheck.Expired -> "Ended on ${formatDay(status.expiryDay)}"
    else -> "Not activated"
}

private fun formatDay(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("d MMM yyyy"))
