package top.yukonga.authix.transfer.google

import top.yukonga.authix.accounts.Account
import top.yukonga.authix.transfer.TransferFailure

sealed interface MigrationResult {
    class Progress(val received: Int, val total: Int) : MigrationResult
    class Complete(val accounts: List<Account>, val rejected: List<String>) : MigrationResult
}

/** Owns incomplete pages. A failed scan leaves prior pages intact; Complete hands secrets to the caller. */
class MigrationBatch {
    private val pages = mutableMapOf<Int, MigrationPage>()

    fun add(uri: String): MigrationResult {
        val page = decodeMigrationPage(uri)
        val first = pages.values.firstOrNull()
        if (first != null && (first.id != page.id || first.total != page.total)) {
            page.clear()
            throw TransferFailure("这不是同一批迁移码，请扫描原批次的下一张。")
        }
        val previous = pages[page.index]
        if (previous != null) {
            val same = previous.samePayload(page)
            page.clear()
            if (!same) throw TransferFailure("同一页的迁移码内容不一致，请核对后重新扫描。")
        } else {
            pages[page.index] = page
        }
        if (pages.size < page.total) return MigrationResult.Progress(pages.size, page.total)

        val accounts = mutableListOf<Account>()
        val rejected = mutableListOf<String>()
        var complete = false
        try {
            repeat(page.total) { pages.getValue(it).appendTo(accounts, rejected) }
            val result = MigrationResult.Complete(accounts, rejected)
            complete = true
            return result
        } finally {
            if (!complete) accounts.forEach(Account::clear)
            clear()
        }
    }

    fun clear() {
        pages.values.forEach(MigrationPage::clear)
        pages.clear()
    }
}
