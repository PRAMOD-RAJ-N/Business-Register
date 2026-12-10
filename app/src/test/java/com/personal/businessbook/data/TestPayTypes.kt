package com.personal.businessbook.data

/** Test-only handles for the starter payment options (looked up by name in each database). */
enum class PayType(val label: String) {
    CASH("Cash"), UPI("UPI"), ONLINE("Online transfer"), CARD("Card"), CHEQUE("Cheque"), OTHER("Other"),
}

/** Starter payment option ids of this database, by test handle. */
suspend fun BookRepository.payIds(): Map<PayType, Long> {
    val methods = allAccounts().filter { it.kind == AccountKind.PAYMETHOD }
    return PayType.entries.associateWith { t -> methods.first { it.name == t.label }.id }
}

suspend fun BookRepository.payId(t: PayType): Long = payIds().getValue(t)

/** A split by test handle, as the id -> amount map the repository expects. */
suspend fun BookRepository.pays(vararg split: Pair<PayType, Number>): Map<Long, Long> {
    val ids = payIds()
    return split.associate { (t, v) -> ids.getValue(t) to v.toLong() }
}

/** An expense's split by test handle. */
suspend fun BookRepository.byType(x: ExpenseWithPays): Map<PayType, Long> {
    val back = payIds().entries.associate { (t, id) -> id to t }
    return x.split.mapKeys { back.getValue(it.key) }
}
