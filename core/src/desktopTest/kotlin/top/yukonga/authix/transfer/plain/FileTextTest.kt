package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.test.runTest
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FileTextTest {
    @Test fun readsUnicodeHeadersAndLabelsWithoutChangingSourceBytes() {
        val text = "name,secret\r\n工作,MY\r\n"
        for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            for (prefix in listOf("", "\uFEFF")) {
                val data = (prefix + text).toByteArray(charset)
                assertEquals(text, decodeAccountText(data))
                assertContentEquals((prefix + text).toByteArray(charset), data)
            }
        }
    }

    @Test fun detectsUtf16AfterANonAsciiColumn() {
        val csv = "账号,secret\r\n工作,MY"
        assertEquals(csv, decodeAccountText(csv.toByteArray(Charsets.UTF_16BE)))
        assertEquals(csv, decodeAccountText(csv.toByteArray(Charsets.UTF_16LE)))
    }

    @Test fun rejectsMalformedTextRatherThanGuessingOrReplacingBytes() {
        rejected("name,secret\n".encodeToByteArray() + byteArrayOf(0xe9.toByte(), 44, 77, 89))
        rejected("\uFEFFabc".toByteArray(Charsets.UTF_16LE) + 1.toByte())
        rejected("\uFEFFabc".toByteArray(Charsets.UTF_16BE) + byteArrayOf(0xd8.toByte(), 0))
        rejected("name,secret\na\u0000b,MY".encodeToByteArray())
        rejected("\uFEFF".encodeToByteArray() + "name,secret".toByteArray(Charsets.UTF_16LE))
    }

    @Test fun readsOnlyRootExportDataAndChecksTheRestOfTheArchive() {
        val archive = zip(
            "files/" to byteArrayOf(),
            "files/a___export.data" to byteArrayOf(0xff.toByte()),
            "export.data" to ("\uFEFF" + json).encodeToByteArray(),
            attributes,
            "files/b___附件" to byteArrayOf(1, 2, 3),
        )
        assertEquals(json, decodeAccountText(archive))
        rejected(archive.copyOf(archive.size - 1))
        // Corrupt the final attachment's data descriptor after export.data was already read.
        archive[archive.signature(ZipEntry.CENSIG) - 12]++
        rejected(archive)
    }

    @Test fun onePasswordExportImportsOnlyTheTotpAndLoginIdentity() = runTest {
        val item = """{
            "overview":{"title":"Bank"},
            "details":{
                "loginFields":[{"designation":"username","value":"alice"},{"designation":"password","value":"MZXW6"}],
                "notesPlain":"otpauth://totp/ignored?secret=MZXW6",
                "sections":[{"fields":[{"value":{"totp":"otpauth://totp/Bank:alice?secret=MY&issuer=Bank"}}]}]
            }
        }"""
        val data = """{"accounts":[{"vaults":[{"attrs":{"name":"Work"},"items":[$item]}]}]}"""
        val input = zip(attributes, "export.data" to data.encodeToByteArray())
        val result = AccountFiles.decode(input)
        val account = result.accounts.single()
        assertEquals("Bank", account.otp.issuer)
        assertEquals("alice", account.otp.name)
        assertContentEquals(byteArrayOf(102), account.otp.secret)
        account.clear()
    }

    @Test fun rejectsMissingAmbiguousOrUnrelatedExports() {
        rejected(zip())
        rejected(zip("accounts.json" to json.encodeToByteArray()))
        rejected(zip(payload))
        rejected(zip(attributes, "files/export.data" to json.encodeToByteArray()))
        rejected(zip(attributes, "export.data" to json.toByteArray(Charsets.UTF_16BE)))
        rejected(zip(attributes, "export.data" to byteArrayOf(123, 0xc0.toByte(), 125)))
        rejected(zip(attributes, "export.data" to "name,secret\na,MY".encodeToByteArray()))
        rejected(zip(attributes, "export.data" to """{"items":[]}""".encodeToByteArray()))
        val duplicate = zip(attributes, payload, "export.datb" to json.encodeToByteArray())
        val other = "export.datb".encodeToByteArray()
        for (i in 0..duplicate.size - other.size) {
            if (other.indices.all { duplicate[i + it] == other[it] }) duplicate[i + other.lastIndex] = 'a'.code.toByte()
        }
        rejected(duplicate)
    }

    @Test fun refusesTraversalAndInconsistentOrEncryptedHeaders() {
        for (name in listOf("../export.data", "/export.data", "files/../export.data", "files/a/../../b", "files/a\\..\\b")) {
            rejected(zip(attributes, payload, name to byteArrayOf()))
        }
        val archive = zip(attributes, payload)
        val central = archive.signature(ZipEntry.CENSIG)
        rejected(archive.copyOf().also { it[central + ZipEntry.CENHDR]++ })
        rejected(archive.copyOf().also { it[central + ZipEntry.CENCRC]++ })
        rejected(archive.copyOf().also { it[central + ZipEntry.CENLEN]-- })
        rejected(archive.copyOf().also { it[ZipEntry.LOCFLG]++ }, Reason.ACCOUNT_FILE_ENCRYPTED)
        rejected(archive.copyOf().also { it[central + ZipEntry.CENFLG]++ }, Reason.ACCOUNT_FILE_ENCRYPTED)
    }

    @Test fun enforcesTotalExpandedSizeIncludingAttachments() {
        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            zip.putNextEntry(ZipEntry("export.data"))
            zip.write(json.encodeToByteArray())
            zip.putNextEntry(ZipEntry("export.attributes"))
            zip.write(attributes.second)
            zip.putNextEntry(ZipEntry("files/large"))
            val block = ByteArray(8192)
            repeat(AccountFiles.MAX_BYTES / block.size) { zip.write(block) }
        }
        rejected(archive.toByteArray(), Reason.FILE_SIZE_LIMIT)
    }

    private val json = """{"accounts":[{"vaults":[]}]}"""
    private val payload = "export.data" to json.encodeToByteArray()
    private val attributes = "export.attributes" to
        """{"version":3,"description":"1Password Unencrypted Export","createdAt":1}""".encodeToByteArray()

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun ByteArray.signature(value: Long): Int = (0..size - 4).first { start ->
        (0..3).all { this[start + it] == (value shr (8 * it)).toByte() }
    }

    private fun rejected(data: ByteArray, reason: Reason = Reason.ACCOUNT_FILE_INVALID) {
        val failure = assertFailsWith<TransferFailure> { decodeAccountText(data) }
        assertEquals(reason, failure.reason)
        assertEquals(reason.name, failure.message)
        assertNull(failure.cause)
    }
}
