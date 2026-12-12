package com.personal.businessbook.ui.payments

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.businessbook.domain.Money
import com.personal.businessbook.report.PaymentsPdfExporter
import com.personal.businessbook.ui.AppViewModelFactory
import com.personal.businessbook.ui.components.AmountRow
import com.personal.businessbook.ui.components.EmptyState
import com.personal.businessbook.ui.components.MonthSelector
import com.personal.businessbook.ui.components.MonthTitle
import com.personal.businessbook.ui.components.PdfActions
import com.personal.businessbook.ui.components.pdfFileName
import com.personal.businessbook.ui.LocalBusinessName
import com.personal.businessbook.ui.components.SectionTitle
import com.personal.businessbook.ui.theme.BoldAmount
import com.personal.businessbook.ui.theme.LocalStatusColors

private val DayFormat = java.time.format.DateTimeFormatter.ofPattern("dd EEE")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentsScreen(
    onAddPayment: () -> Unit,
    onOpenPayment: (Long) -> Unit,
    vm: PaymentsViewModel = viewModel(factory = AppViewModelFactory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Payments") },
                actions = {
                    val businessName = LocalBusinessName.current
                    PdfActions(
                        fileName = pdfFileName(businessName, "Payments-${state.month}"),
                        enabled = !state.loading && (state.payments.isNotEmpty() || state.total.collected != 0L),
                    ) { out -> PaymentsPdfExporter.render(state, out, businessName) }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddPayment,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add payment") },
            )
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        ) {
            item { MonthSelector(state.month, state.available, vm::selectMonth) }
            items(state.sources, key = { "src-${it.accountId ?: "cash"}" }) { source ->
                BalanceCard(
                    title = source.name,
                    collected = source.collected,
                    paid = source.paid,
                    remaining = source.remaining,
                    otherByType = source.otherByType,
                    paidExpenses = source.paidExpenses,
                )
                Spacer(Modifier.height(8.dp))
            }
            item {
                BalanceCard(
                    title = "TOTAL",
                    collected = state.total.collected,
                    paid = state.total.paid,
                    remaining = state.total.remaining,
                    highlight = true,
                    otherByType = state.otherByType,
                    paidExpenses = state.paidExpenses,
                )
            }
            item { SectionTitle("Payments") }
            if (state.payments.isEmpty()) {
                item {
                    EmptyState(
                        "No payments for ${state.month.format(MonthTitle)}",
                        "Tap \"Add payment\" to record money paid from an online account or Cash.",
                    )
                }
            } else {
                items(state.payments, key = { "pay-${it.id}" }) { payment ->
                    PaymentCard(payment, onClick = { onOpenPayment(payment.id) })
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun BalanceCard(
    title: String,
    collected: Long,
    paid: Long,
    remaining: Long,
    highlight: Boolean = false,
    /** Other payments in [collected], by type ("Party amount" 10000…). Shown under Collected as a breakdown. */
    otherByType: List<Pair<String, Long>> = emptyList(),
    /** Part of [paid] from the Expense tab. Shown under Paid as a breakdown. */
    paidExpenses: Long = 0,
) {
    val container = if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 2.dp))
            AmountRow("Collected", Money.format(collected), bold = otherByType.isNotEmpty())
            if (otherByType.isNotEmpty()) {
                // Collected = daily collection + each other payment type.
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Column(Modifier.padding(start = 12.dp)) {
                    AmountRow("Daily collection", Money.format(collected - otherByType.sumOf { it.second }), color = muted)
                    otherByType.forEach { (name, amount) -> AmountRow(name, Money.format(amount), color = muted) }
                }
            }
            AmountRow("Paid", if (paid > 0L) "− ${Money.format(paid)}" else Money.format(paid), bold = paidExpenses != 0L)
            if (paidExpenses != 0L) {
                // Paid = payments list + expenses paid from this source in the Expense tab.
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Column(Modifier.padding(start = 12.dp)) {
                    AmountRow("Payments", Money.format(paid - paidExpenses), color = muted)
                    AmountRow("Expenses", Money.format(paidExpenses), color = muted)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            AmountRow(
                "Remaining",
                Money.format(remaining),
                bold = true,
                color = if (remaining < 0L) LocalStatusColors.current.short else Color.Unspecified,
            )
        }
    }
}

@Composable
private fun PaymentCard(payment: PaymentRow, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                payment.date.format(DayFormat),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(64.dp),
            )
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    payment.note.ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    payment.sourceLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                Money.format(payment.amount),
                style = MaterialTheme.typography.titleSmall.merge(BoldAmount),
            )
        }
    }
}
