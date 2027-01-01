package top.yukonga.authix.transfer.google

import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import top.yukonga.authix.transfer.google.MigrationRejection.Reason as Rejection

class MigrationBatchTest {
    // Public synthetic vector: https://github.com/Bubka/2FAuth/blob/master/tests/Data/MigrationTestData.php#L7
    private val prefix = "otpauth-migration://offline?data="
    private val single = prefix + "CiQKCgcNEp61iE2P0RYSB2FjY291bnQaB3NlcnZpY2UgASgBMAIKLAoKBw0SnrWITY/RFhILYWNjb3VudF9iaXMaC3NlcnZpY2VfYmlzIAEoATACEAEYASAA"

    // The same two records, each with its own page header, batch ID 42.
    private val first = prefix + "CiQKCgcNEp61iE2P0RYSB2FjY291bnQaB3NlcnZpY2UgASgBMAIQARgCIAAoKg=="
    private val last = prefix + "CiwKCgcNEp61iE2P0RYSC2FjY291bnRfYmlzGgtzZXJ2aWNlX2JpcyABKAEwAhABGAIgASgq"

    private val token = "0a0199120161200128013002"
    private val header = "100118012000"
    private fun uri(hex: String) = prefix + Base64.encode(hex.hexToByteArray())
    private fun record(fields: String) = "0a" + (fields.length / 2).toString(16).padStart(2, '0') + fields
    private fun rejected(input: String, expected: Reason, batch: MigrationBatch = MigrationBatch()) {
        val failure = assertFailsWith<TransferFailure> { batch.add(input) }
        assertEquals(expected, failure.reason)
        assertNull(failure.cause)
    }

    private fun progress(result: MigrationResult) {
        assertIs<MigrationResult.Progress>(result)
        assertEquals(1, result.received)
        assertEquals(2, result.total)
    }

    @Test fun standalonePublicVectorTransfersOwnership() {
        val batch = MigrationBatch()
        val result = assertIs<MigrationResult.Complete>(batch.add(single))
        batch.clear()
        assertTrue(result.rejected.isEmpty())
        assertEquals(listOf("account", "account_bis"), result.accounts.map { it.otp.name })
        assertEquals(listOf("service", "service_bis"), result.accounts.map { it.otp.issuer })
        for (account in result.accounts) {
            assertEquals(Algorithm.SHA1, account.otp.algorithm)
            assertEquals(6, account.otp.digits)
            assertEquals(30, account.otp.period)
            assertContentEquals("070d129eb5884d8fd116".hexToByteArray(), account.otp.secret)
        }
    }

    @Test fun outOfOrderAndRepeatedScansOnlyCompleteOnceEveryPageIsPresent() {
        val batch = MigrationBatch()
        progress(batch.add(last))
        progress(batch.add(last))
        val result = assertIs<MigrationResult.Complete>(batch.add(first.replace("==", "%3D%3D")))
        assertEquals(listOf("account", "account_bis"), result.accounts.map { it.otp.name })
        progress(batch.add(first))
        batch.clear()
        progress(batch.add(last))
    }

    @Test fun mixedIdsTotalsAndConflictingPagesCannotReplaceAnAcceptedPage() {
        val batch = MigrationBatch()
        progress(batch.add(first))
        progress(batch.add(first.replace("==", "%3d%3d")))
        rejected(uri(record(token) + "100118022001282b"), Reason.MIGRATION_BATCH_MISMATCH, batch)
        rejected(uri(record(token) + "100118032001282a"), Reason.MIGRATION_BATCH_MISMATCH, batch)
        rejected(uri(record(token) + "100118022000282a"), Reason.MIGRATION_PAGE_CONFLICT, batch)
        val result = assertIs<MigrationResult.Complete>(batch.add(last))
        assertEquals(listOf("account", "account_bis"), result.accounts.map { it.otp.name })
    }

    @Test fun negativeBatchIdEscapesBinarySecretAndNonDefaultParameters() {
        // -1 uses a sign-extended ten-byte int32. The '+' is a literal, not a space.
        val start = prefix + "CiMKAwD7+xIO5pyN5YqhOiDnlKjmiLcaBuacjeWKoSACKAIwAhABGAIgACj///////////8B"
        val end = prefix + "ChsKAwD7%2FxIGc2Vjb25kGgbmnI3liqEgAygCMAIQARgCIAEo////////////AQ%3D%3D"
        val batch = MigrationBatch()
        progress(batch.add(start))
        progress(batch.add(start.replace("+", "%2B")))
        val result = assertIs<MigrationResult.Complete>(batch.add(end))
        val otp = result.accounts.map { it.otp }
        assertEquals(listOf(Algorithm.SHA256, Algorithm.SHA512), otp.map { it.algorithm })
        assertEquals(listOf(8, 8), otp.map { it.digits })
        assertEquals(listOf("用户", "second"), otp.map { it.name })
        assertEquals("服务", otp.first().issuer)
        assertContentEquals(byteArrayOf(0, -5, -5), otp.first().secret)
    }

    @Test fun unsupportedEntriesAreNotSilentlyConvertedToDefaultTotp() {
        val records = listOf(
            token,
            token.dropLast(2) + "013807", // HOTP with counter
            token.replace("2001", "2004"), // MD5
            token.replace("2801", "2800"), // unspecified digits
            token.dropLast(4), // missing type
            token + "3801", // TOTP with a non-zero counter
            token.replace("0a0199", "0a00"), // empty secret
        )
        val page = uri(records.joinToString("") { record(it) } + header)
        val result = assertIs<MigrationResult.Complete>(MigrationBatch().add(page))
        assertEquals("a", result.accounts.single().otp.name)
        assertEquals(
            listOf(
                MigrationRejection(1, 2, Rejection.HOTP),
                MigrationRejection(1, 3, Rejection.ALGORITHM),
                MigrationRejection(1, 4, Rejection.DIGITS),
                MigrationRejection(1, 5, Rejection.NOT_TOTP),
                MigrationRejection(1, 6, Rejection.NOT_TOTP),
                MigrationRejection(1, 7, Rejection.INVALID_ACCOUNT),
            ),
            result.rejected,
        )
    }

    @Test fun rejectedItemsUseExportPositionsRatherThanScanOrder() {
        val batch = MigrationBatch()
        val secondPage = record(token) + record(token.dropLast(4)) + "100118022001282a"
        progress(batch.add(uri(secondPage)))
        val firstPage = record(token.replace("2001", "2004")) + "100118022000282a"
        val result = assertIs<MigrationResult.Complete>(batch.add(uri(firstPage)))
        assertEquals(
            listOf(MigrationRejection(1, 1, Rejection.ALGORITHM), MigrationRejection(2, 2, Rejection.NOT_TOTP)),
            result.rejected,
        )
    }

    @Test fun malformedUriAndBase64HaveOneSanitizedDiagnostic() {
        for (input in listOf(
            single.replace("offline", "other"), single + "&data=AAAA", single + "#ref", prefix,
            prefix + "ABCD%", prefix + "ABCD%0G", prefix + "A?AA", prefix + "AA==AAAA",
            first.dropLast(1), first.dropLast(3) + "h==", first.replace("==", "%253D%253D"),
        )) {
            rejected(input, Reason.MIGRATION_INVALID)
        }
        rejected(prefix + "A".repeat(4096), Reason.MIGRATION_SIZE_LIMIT)
    }

    @Test fun malformedWireAfterValidRecordsCannotCompleteOrPolluteTheBatch() {
        val batch = MigrationBatch()
        progress(batch.add(first))
        val valid = record(token) + "100118022001282a"
        for (suffix in listOf(
            "2000", "3001", "0d", "0a", "0a00", "0a8100ff", "0affffffff07", "0affffffffffffffffff02",
            record("0a04ff"), record("1201ff"), record(token + "0a0198"), record(token + "4000"),
            record(token + "3080"), record("208180808010"),
        )) {
            rejected(uri(valid + suffix), Reason.MIGRATION_INVALID, batch)
        }
        val result = assertIs<MigrationResult.Complete>(batch.add(last))
        assertEquals(listOf("account", "account_bis"), result.accounts.map { it.otp.name })
    }

    @Test fun invalidOrUnboundedMetadataIsNotAccepted() {
        val entry = record(token)
        for (metadata in listOf("18012000", "100218012000")) {
            rejected(uri(entry + metadata), Reason.MIGRATION_VERSION)
        }
        for (metadata in listOf(
            "10012000",
            "100118002000",
            "100118012001",
            "100118022000",
            "100118022000288080808010",
            "10011802200028ffffffffffffffffff02",
        )) {
            rejected(uri(entry + metadata), Reason.MIGRATION_INVALID)
        }
        rejected(uri(header), Reason.MIGRATION_INVALID)
        rejected(uri(entry + "10011881012000282a"), Reason.MIGRATION_PAGE_LIMIT)
        rejected(uri(entry.repeat(33) + header), Reason.MIGRATION_ACCOUNT_LIMIT)
    }
}
