package top.yukonga.authix.transfer

import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.ImportPreview.Source
import top.yukonga.authix.transfer.TransferFailure.Reason
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class ImportPreviewTest {
    private fun account(name: String, secret: Int = 1) = Account(Otp("Example", name, byteArrayOf(secret.toByte())))

    @Test fun mergeSkipsExactAndPreservesChosenConflicts() {
        val local = listOf(account("local"))
        val incoming = listOf(account("local"), account("local", 9), account("new"), account("new"))
        val preview = ImportPreview(Source.GOOGLE, local, incoming)
        assertEquals(listOf(local[0], incoming[2]), preview.merge(local, emptySet()))
        val selected = preview.merge(local, setOf(incoming[0].id, incoming[1].id))
        assertEquals(listOf(local[0], incoming[1], incoming[2]), selected)
        preview.release(selected)
        assertContentEquals(byteArrayOf(0), incoming[0].otp.secret)
        assertContentEquals(byteArrayOf(9), selected[1].otp.secret)
        assertContentEquals(byteArrayOf(1), local[0].otp.secret)
    }

    @Test fun changesAfterPreviewRequireASecondReview() {
        val before = listOf(account("original"))
        val preview = ImportPreview(Source.QR, before, listOf(account("new")))
        val changed = assertFailsWith<TransferFailure> { preview.merge(before + account("new"), emptySet()) }
        assertEquals(Reason.ACCOUNTS_CHANGED, changed.reason)
        val current = listOf(Account(Otp("", "different", byteArrayOf(2)), id = before.first().id))
        val collision = ImportPreview(Source.BACKUP, before, current)
        val unselected = assertFailsWith<TransferFailure> { collision.merge(before, emptySet()) }
        assertEquals(Reason.NO_ACCOUNTS_SELECTED, unselected.reason)
        val merged = collision.merge(before, setOf(collision.rows.single().account.id))
        assertNotEquals(merged[0].id, merged[1].id)
    }
}
