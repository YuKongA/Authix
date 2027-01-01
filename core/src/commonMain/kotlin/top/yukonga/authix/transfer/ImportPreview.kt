package top.yukonga.authix.transfer

import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure.Reason
import top.yukonga.authix.transfer.google.MigrationRejection
import top.yukonga.authix.transfer.plain.FileIssue

/** The preview owns all incoming secrets up to commit. Existing records are borrowed. */
class ImportPreview(
    val source: Source,
    private val original: List<Account>,
    incoming: List<Account>,
    val rejected: List<MigrationRejection> = emptyList(),
    val freshRestore: Boolean = false,
    val fileIssues: List<FileIssue> = emptyList(),
    val skippedWithoutOtp: Int = 0,
) {
    enum class Source { BACKUP, GOOGLE, QR, JSON, CSV, TXT }
    enum class Match { NEW, SAME, CONFLICT }
    class Row(val account: Account, val match: Match)

    val canRestore get() = freshRestore && (rows.isNotEmpty() || source == Source.BACKUP)
    val rows: List<Row>
    init {
        rows = if (freshRestore) {
            require(original.isEmpty())
            incoming.map { Row(it, Match.NEW) }
        } else {
            classify(incoming)
        }
    }

    private fun classify(incoming: List<Account>): List<Row> {
        val byName = original.groupByTo(mutableMapOf()) { it.otp.issuer to it.otp.name }
        val ids = original.mapTo(mutableSetOf()) { it.id }
        return incoming.map { item ->
            val otp = item.otp
            val matching = byName.getOrPut(otp.issuer to otp.name) { mutableListOf() }
            val kind = when {
                matching.any { it.otp.sameToken(otp) } -> Match.SAME
                matching.isNotEmpty() || item.id in ids -> Match.CONFLICT
                else -> Match.NEW
            }
            val account = if (ids.add(item.id)) item else Account(otp, item.group).also { ids.add(it.id) }
            if (kind != Match.SAME) matching.add(account)
            Row(account, kind)
        }
    }

    fun merge(current: List<Account>, conflicts: Set<String>): List<Account> {
        if (original !== current) throw TransferFailure(Reason.ACCOUNTS_CHANGED)
        val added = rows.filter { it.match == Match.NEW || (it.match == Match.CONFLICT && it.account.id in conflicts) }
        if (added.isEmpty()) throw TransferFailure(Reason.NO_ACCOUNTS_SELECTED)
        return current + added.map { it.account }
    }

    fun release(keep: List<Account> = emptyList()) {
        val retained = keep.toHashSet()
        rows.forEach { if (it.account !in retained) it.account.clear() }
    }

    private fun Otp.sameToken(other: Otp): Boolean = algorithm == other.algorithm && digits == other.digits &&
        period == other.period && secret.contentEquals(other.secret)
}
