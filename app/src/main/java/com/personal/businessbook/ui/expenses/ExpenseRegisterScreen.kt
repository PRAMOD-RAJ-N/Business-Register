package com.personal.businessbook.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.domain.Money
import com.personal.businessbook.report.ExpenseRegisterPdfExporter
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.components.MonthSelector
import com.personal.businessbook.ui.components.PdfActions
import com.personal.businessbook.ui.components.pdfFileName
import com.personal.businessbook.ui.LocalBusinessName
import com.personal.businessbook.ui.theme.BoldAmount
import java.time.format.DateTimeFormatter

private val DayFormat = DateTimeFormatter.ofPattern("dd EEE")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseRegisterScreen(
    onAdd: (headId: Long?) -> Unit,
    onOpen: (id: Long) -> Unit,
    vm: ExpenseRegisterViewModel = viewModel(factory = AppViewModelFactory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expense register") },
                actions = {
                    val businessName = LocalBusinessName.current
                    PdfActions(
                        fileName = pdfFileName(businessName, "Expenses-${state.month}"),
                        enabled = !state.loading && !state.isEmpty,
                    ) { out -> ExpenseRegisterPdfExporter.render(state, out, businessName) }
                },
            )
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            item { MonthSelector(state.month, state.available, vm::selectMonth) }
            item {
                MonthTotalCard(state.monthTotal)
                Spacer(Modifier.height(12.dp))
            }
            items(state.sections, key = { "head-${it.headId}" }) { section ->
                SectionCard(section, isOther = false, onAdd = { onAdd(section.headId) }, onOpen = onOpen)
                Spacer(Modifier.height(8.dp))
            }
            if (state.sections.isEmpty()) {
                item {
                    Text(
                        "Add monthly expense names in Settings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            item(key = "other") {
                SectionCard(state.other, isOther = true, onAdd = { onAdd(null) }, onOpen = onOpen)
            }
        }
    }
}

@Composable
private fun MonthTotalCard(total: Long) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                "Month total",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                Money.format(total),
                style = MaterialTheme.typography.headlineSmall.merge(BoldAmount),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SectionCard(section: ExpenseSection, isOther: Boolean, onAdd: () -> Unit, onOpen: (Long) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (section.isActive) section.name else "${section.name} (off)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text(
                    "Total ${Money.format(section.total)}",
                    style = MaterialTheme.typography.titleSmall.merge(BoldAmount),
                )
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))
            if (section.items.isEmpty()) {
                Text(
                    "No payments yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            } else {
                section.items.forEach { item ->
                    ExpenseRow(item, showName = isOther, onClick = { onOpen(item.id) })
                }
            }
            TextButton(
                onClick = onAdd,
                modifier = Modifier.padding(horizontal = 4.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(if (isOther) "Add other expense" else "Add")
            }
        }
    }
}

@Composable
private fun ExpenseRow(item: ExpenseItem, showName: Boolean, onClick: () -> Unit) {
    val details = buildList {
        if (showName) add(item.name)
        add(item.payLabel)
        if (item.note.isNotBlank()) add(item.note)
    }.joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.date.format(DayFormat),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(64.dp),
        )
        Text(
            details,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Text(
            Money.format(item.amount),
            style = MaterialTheme.typography.titleSmall.merge(BoldAmount),
        )
    }
}
