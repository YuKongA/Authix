package top.yukonga.authix.transfer

import top.yukonga.authix.accounts.Account
import top.yukonga.authix.otp.Otp
import kotlin.test.*

class ImportPreviewTest {
    private fun account(name: String, secret: Int = 1) = Account(Otp("Example", name, byteArrayOf(secret.toByte())))

    @Test fun mergeSkipsExactAndPreservesChosenConflicts() {
        val local = listOf(account("local"))
        val incoming = listOf(account("local"), account("local", 9), account("new"), account("new"))
        val preview = ImportPreview("test", local, incoming)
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
        val preview = ImportPreview("test", before, listOf(account("new")))
        assertFailsWith<TransferFailure> { preview.merge(before + account("new"), emptySet()) }
        val current = listOf(Account(Otp("", "different", byteArrayOf(2)), id = before.first().id))
        val collision = ImportPreview("test", before, current)
        assertFailsWith<TransferFailure> { collision.merge(before, emptySet()) }
        val merged = collision.merge(before, setOf(collision.rows.single().account.id))
        assertNotEquals(merged[0].id, merged[1].id)
    }
}
