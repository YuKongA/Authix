package top.yukonga.authix.transfer.plain

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import top.yukonga.authix.accounts.Account
import top.yukonga.authix.crypto.Algorithm
import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.plain.FileIssue.Reason
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonAccountsTest {
    private val valid = """{"name":"first","secret":"MY"}"""

    @Test fun exportsBitwardenItemsWithFreshIdsAndSharedFoldersAndRoundTrips() = runTest {
        val first = Account(Otp(" 服务 \"一\" ", "a\\b, 研发", "foo".encodeToByteArray(), Algorithm.SHA256, 8, 45), " 组 ", "local-only")
        val second = Account(Otp("", "second", byteArrayOf(1)), first.group)
        val third = Account(Otp("", "third", byteArrayOf(2)))
        val accounts = listOf(first, second, third)
        val bytes = AccountFiles.encode(AccountFormat.JSON, accounts)
        val text = bytes.decodeToString()
        val root = Json.parseToJsonElement(text).jsonObject
        assertFalse(text.contains(first.id))
        assertEquals(Json.parseToJsonElement("false"), root["encrypted"])
        val folder = root.getValue("folders").jsonArray.single().jsonObject
        assertEquals(first.group, folder.getValue("name").jsonPrimitive.content)
        val items = root.getValue("items").jsonArray.map { it.jsonObject }
        val ids = items.map { it.getValue("id").jsonPrimitive.content }
        assertEquals(3, ids.distinct().size)
        val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
        assertTrue(ids.all(uuid::matches))
        assertTrue(uuid.matches(folder.getValue("id").jsonPrimitive.content))
        assertEquals(folder["id"], items[0]["folderId"])
        assertEquals(folder["id"], items[1]["folderId"])
        assertEquals(JsonNull, items[2]["folderId"])
        val exported = items.first()
        assertEquals(first.otp.issuer, exported.getValue("name").jsonPrimitive.content)
        assertEquals("second", items[1].getValue("name").jsonPrimitive.content)
        assertEquals(Json.parseToJsonElement("1"), exported["type"])
        assertEquals(Json.parseToJsonElement("false"), exported["favorite"])
        for (field in listOf("organizationId", "collectionIds", "notes")) assertEquals(JsonNull, exported[field])
        val login = exported.getValue("login").jsonObject
        assertEquals(setOf("username", "totp"), login.keys)
        assertEquals(first.otp.name, login.getValue("username").jsonPrimitive.content)
        val uri = login.getValue("totp").jsonPrimitive.content
        assertTrue(uri.startsWith("otpauth://totp/"))
        assertTrue("secret=MZXW6" in uri)
        val again = Json.parseToJsonElement(AccountFiles.encode(AccountFormat.JSON, accounts).decodeToString()).jsonObject
        assertNotEquals(exported["id"], again.getValue("items").jsonArray.first().jsonObject["id"])
        val imported = AccountFiles.decode(bytes)
        assertEquals(AccountFormat.JSON, imported.format)
        assertEquals(emptyList(), imported.issues)
        assertEquals(accounts.size, imported.accounts.size)
        for ((original, copy) in accounts.zip(imported.accounts)) {
            assertEquals(original.otp.issuer, copy.otp.issuer)
            assertEquals(original.otp.name, copy.otp.name)
            assertContentEquals(original.otp.secret, copy.otp.secret)
            assertEquals(original.otp.algorithm, copy.otp.algorithm)
            assertEquals(original.otp.digits, copy.otp.digits)
            assertEquals(original.otp.period, copy.otp.period)
            assertEquals(original.group, copy.group)
            assertNotEquals(original.id, copy.id)
        }
    }

    @Test fun readsAndroidIosAndPasswordManagerLoginsWithoutMiningVaultSecrets() = runTest {
        val result = decode(
            """
            {"encrypted":false,"folders":[{"id":"f","name":"Work"}],"collections":[{"id":"c","name":"Team"}],"items":[
                {"type":1,"favorite":false,"name":"Mail","login":{"totp":"otpauth://totp/Mail%3Aa%26amp%3Bb?secret=MY&issuer=Mail"}},
                {"type":1,"name":"Display title","login":{"username":"backup","totp":"otpauth://totp/Site:user?issuer=Site&secret=MZXW6&digits=8&period=45&algorithm=SHA256"}},
                {"type":"login","folderId":"f","name":"Code","login":{"username":"dev","password":"private-password","totp":"MY"}},
                {"type":null,"collectionIds":["c"],"name":"Title only","login":{"totp":"MY"}},
                {"name":"No label","login":{"username":"fallback","totp":"otpauth://totp/?secret=MY"}},
                {"type":2,"secret":"MY","notes":"otpauth://totp/never?secret=MY","secureNote":{"type":0}},
                {"type":1,"name":"Password","key":"MY","login":{"password":"MY","totp":null,"uris":[{"uri":"otpauth://totp/never?secret=MY"}]}},
                {"type":1,"name":"Invalid","login":{"username":"bad","totp":"private-invalid!","password":"private-password"}},
                {"type":1,"login":{"totp":"steam://ABC"}}
            ]}
        """,
        )
        assertEquals(listOf("a&b", "user", "dev", "Title only", "fallback"), result.accounts.map { it.otp.name })
        assertEquals(listOf("Mail", "Site", "Code", "", "No label"), result.accounts.map { it.otp.issuer })
        assertEquals(listOf("", "", "Work", "Team", ""), result.accounts.map { it.group })
        val otp = result.accounts[1].otp
        assertContentEquals("foo".encodeToByteArray(), otp.secret)
        assertEquals(Algorithm.SHA256, otp.algorithm)
        assertEquals(8, otp.digits)
        assertEquals(45, otp.period)
        assertEquals(2, result.skipped)
        assertEquals(listOf(FileIssue(8, Reason.KEY), FileIssue(9, Reason.TYPE)), result.issues)
        assertFalse(result.issues.toString().contains("private"))
    }

    @Test fun reads1puxAcrossVaultsOnlyFromDesignatedFieldsAndRetainsEveryToken() = runTest {
        val result = decode(
            """
            {"accounts":[{"attrs":{"name":"private-owner"},"vaults":[
                {"attrs":{"name":"Personal"},"items":[
                    {"overview":{"title":"Archive"},"details":{"notesPlain":"otpauth://totp/never?secret=MY","sections":[
                        {"fields":[{"title":"totp","value":{"concealed":"MY"}}]}
                    ]}},
                    {"overview":{"title":"Site","subtitle":"private-subtitle"},"details":{
                        "loginFields":[{"designation":"password","value":"MY"},{"designation":"username","value":"alice"}],
                        "sections":[{"fields":[{"value":{"totp":"MY"}},{"value":{"totp":"otpauth://totp/App:bob?secret=MZXW6&issuer=App"}}]}]
                    }}
                ]},
                {"attrs":{"name":"Team"},"items":[
                    {"overview":{"title":"Bad"},"details":{"sections":[{"fields":[{"value":{"totp":"!"}}]}]}},
                    {"overview":{"title":"Other"},"details":{"sections":[{"fields":[{"value":{"totp":"MY"}}]}]}}
                ]}
            ]}]}
        """,
        )
        assertEquals(listOf("alice", "bob", "Other"), result.accounts.map { it.otp.name })
        assertEquals(listOf("Site", "App", ""), result.accounts.map { it.otp.issuer })
        assertEquals(listOf("Personal", "Personal", "Team"), result.accounts.map { it.group })
        assertEquals(1, result.skipped)
        assertEquals(listOf(FileIssue(3, Reason.KEY)), result.issues)
    }

    @Test fun readsAegisInfoAndResolvesNamedGroupsWithoutImportingNotesOrHotp() = runTest {
        val result = decode(
            """
            {"version":1,"header":{"slots":null,"params":null},"db":{"version":3,
                "groups":[{"uuid":"g","name":"Work"}],"entries":[
                    {"type":"totp","name":"alex","issuer":"Office","groups":["gone","g"],"note":"private",
                     "info":{"secret":"MZXW6","algo":"SHA512","digits":8,"period":60}},
                    {"type":"hotp","name":"counter","info":{"secret":"MY","counter":0}},
                    {"type":"totp","name":"old","group":"Legacy","info":{"secret":"MY"}},
                    {"type":"totp","name":"missing","note":"otpauth://totp/never?secret=MY","info":{}}
                ]}}
        """,
        )
        assertEquals(listOf("alex", "old"), result.accounts.map { it.otp.name })
        assertEquals(listOf("Work", "Legacy"), result.accounts.map { it.group })
        val first = result.accounts.first().otp
        assertEquals("Office", first.issuer)
        assertEquals(Algorithm.SHA512, first.algorithm)
        assertEquals(8, first.digits)
        assertEquals(60, first.period)
        assertEquals(listOf(FileIssue(2, Reason.TYPE), FileIssue(4, Reason.MISSING_KEY)), result.issues)
    }

    @Test fun reads2fasOtpMetadataWithoutTreatingServiceBrandOrZeroCounterAsHotp() = runTest {
        val result = decode(
            """
            {"schemaVersion":4,"servicesEncrypted":null,"groups":[{"id":"g","name":"Work"}],"services":[
                {"name":"Custom","type":"Brand","secret":"MY","groupId":"g","otp":{"account":"first","label":"unused",
                    "issuer":"Service","tokenType":"TOTP","counter":0,"period":45,"digits":8,"algorithm":"SHA256"}},
                {"name":"Fallback","secret":"MZXW6","otp":{"account":null,"label":"second"}},
                {"name":"Other","secret":"MY","otp":{"tokenType":"HOTP","counter":0}},
                {"name":"Unsupported","secret":"MY","otp":{"algorithm":"SHA224"}}
            ]}
        """,
        )
        assertEquals(listOf("first", "second"), result.accounts.map { it.otp.name })
        assertEquals(listOf("Service", "Fallback"), result.accounts.map { it.otp.issuer })
        val first = result.accounts.first()
        assertEquals("Work", first.group)
        assertEquals(Algorithm.SHA256, first.otp.algorithm)
        assertEquals(8, first.otp.digits)
        assertEquals(45, first.otp.period)
        assertEquals(listOf(FileIssue(3, Reason.TYPE), FileIssue(4, Reason.ALGORITHM)), result.issues)
    }

    @Test fun readsStratumAndAuthenticatorProEnumsAndJoinsCategoriesBySecret() = runTest {
        val result = decode(
            """
            {"Authenticators":[
                {"Type":2,"Issuer":"Office","Username":"first","Secret":"MY","Algorithm":0,"Counter":0,"Digits":6,"Period":30},
                {"Type":2,"Issuer":"Two","Username":null,"Secret":"MZXW6","Algorithm":1,"Counter":0,"Digits":8,"Period":45},
                {"Type":2,"Issuer":"Three","Username":"user","Secret":"Zm9v","Encoding":"Base64","Algorithm":2},
                {"Type":1,"Issuer":"Counter","Secret":"MY","Algorithm":0},
                {"Type":2,"Issuer":"Unknown","Secret":"MY","Algorithm":9}
            ],"Categories":[{"Id":"a","Name":"Work"}],"AuthenticatorCategories":[{"AuthenticatorSecret":"MY","CategoryId":"a"}]}
        """,
        )
        assertEquals(listOf("first", "Two", "user"), result.accounts.map { it.otp.name })
        assertEquals(listOf(Algorithm.SHA1, Algorithm.SHA256, Algorithm.SHA512), result.accounts.map { it.otp.algorithm })
        assertEquals("Work", result.accounts.first().group)
        assertEquals(45, result.accounts[1].otp.period)
        assertEquals(8, result.accounts[1].otp.digits)
        assertContentEquals("foo".encodeToByteArray(), result.accounts[1].otp.secret)
        assertContentEquals("foo".encodeToByteArray(), result.accounts[2].otp.secret)
        assertEquals(listOf(FileIssue(4, Reason.TYPE), FileIssue(5, Reason.ALGORITHM)), result.issues)
    }

    @Test fun handlesRaivoAndLastPassSpecificPeriodsAndFolders() = runTest {
        val raivo = decode("""[{"kind":"TOTP","counter":"0","timer":"45","issuer":"A","account":"alex","secret":"MY","digits":"8","algorithm":"SHA256"}]""")
        assertEquals(45, raivo.accounts.single().otp.period)
        assertEquals("alex", raivo.accounts.single().otp.name)
        val lastPass = decode(
            """
            {"deviceSecret":"private","accounts":[{"issuerName":"B","userName":"beth","timeStep":60,"secret":"MY",
             "folderData":{"folderId":"7"}}],"folders":[{"id":7,"name":"Home"}]}
        """,
        )
        val account = lastPass.accounts.single()
        assertEquals(60, account.otp.period)
        assertEquals("B", account.otp.issuer)
        assertEquals("beth", account.otp.name)
        assertEquals("Home", account.group)
    }

    @Test fun readsSingleAndWrappedRowsWithAliasesNestedInfoAndUriValues() = runTest {
        assertEquals("first", decode(valid).accounts.single().otp.name)
        val nested = decode("""{"name":"work","otp":{"key":"MY","digits":8,"period":45}}""").accounts.single().otp
        assertEquals("work", nested.name)
        assertEquals(45, nested.period)
        assertEquals(8, nested.digits)
        assertEquals("solo", decode("\"otpauth://totp/solo?secret=MY\"").accounts.single().otp.name)
        val result = decode(
            """
            {"version":1,"accounts":[
                {"Service":"公司","LABEL":"\u5f20\u4e09","info":{"key":"MZXW6","algo":"SHA512","digits":"8","interval":"60"},"favorite":true},
                {"username":"second","secret":"MY","algorithm":"","digits":null,"group":null},
                {"otp":"otpauth://totp/third?secret=MY"},"otpauth://totp/fourth?secret=MY",$valid
            ]}
        """,
        )
        assertEquals(listOf("张三", "second", "third", "fourth", "first"), result.accounts.map { it.otp.name })
        val first = result.accounts.first().otp
        assertEquals("公司", first.issuer)
        assertContentEquals("foo".encodeToByteArray(), first.secret)
        assertEquals(Algorithm.SHA512, first.algorithm)
        assertEquals(8, first.digits)
        assertEquals(60, first.period)
        val second = result.accounts[1]
        assertEquals("", second.otp.issuer)
        assertEquals("", second.group)
        assertEquals(Algorithm.SHA1, second.otp.algorithm)
        assertEquals(6, second.otp.digits)
        assertEquals(30, second.otp.period)
    }

    @Test fun rejectsMalformedDocumentsAndDuplicateJsonKeysWithoutExposingInput() = runTest {
        for (text in listOf(
            "null", "[]", "{}", """{"accounts":$valid}""", "[$valid,]", "[$valid] trailing",
            """[{"name":"private-label","secret":"MY"""", """[{"name":"private-label","secret":MY}]""",
            """[{"name":"private-label","secret":"MY","other":unquoted}]""",
            """[{"name":"private-label","secret":"MY","digits":06}]""",
            """[{"name":"first","name":"last","secret":"MY"}]""",
            """[{"name":"first","\u006eame":"last","secret":"MY"}]""",
            """{"accounts":[$valid],"accounts":[$valid]}""", """{"items":[$valid],"accounts":[$valid]}""",
            """{"items":[{"login":{"totp":"MY","totp":"private-key"}}]}""",
            "[".repeat(50) + valid + "]".repeat(50),
        )) {
            val failure = assertFailsWith<TransferFailure> { decode(text) }
            assertNull(failure.cause)
            assertFalse(failure.message.orEmpty().contains("private"))
        }
    }

    @Test fun keepsValidRecordsAndReportsOnlyThePositionsOfAmbiguousOrInvalidRows() = runTest {
        val conflicts = decode("""[{"name":"first","secret":"MY","KEY":"MZXW6"},{"name":"x","secret":"MY","period":null,"info":{"interval":60}}]""")
        assertEquals(emptyList(), conflicts.accounts)
        assertEquals(listOf(FileIssue(1, Reason.CONFLICT), FileIssue(2, Reason.CONFLICT)), conflicts.issues)
        for (row in listOf(
            "null", "[]", "{}", """{"secret":"MY"}""", """{"name":"x","secret":null}""",
            """{"name":1,"secret":"MY"}""", """{"name":"x","secret":22}""",
            """{"name":"x","secret":"MY","issuer":true}""", """{"name":"x","secret":"MY","group":{}}""",
            """{"name":"x","secret":"MY","period":3.5}""", """{"name":"\uD800","secret":"MY"}""",
            """{"name":"x","secret":"MY","digits":[8]}""",
        )) {
            val result = decode("[$valid,$row,{\"name\":\"last\",\"secret\":\"MY\"}]")
            assertEquals(listOf("first", "last"), result.accounts.map { it.otp.name })
            assertEquals(2, result.issues.single().index)
        }
    }

    @Test fun rejectsEncryptedExportsBeforeLookingAtAnyDecoyPlaintext() = runTest {
        for (text in listOf(
            """{"encrypted":true,"items":[$valid]}""",
            """{"passwordProtected":true,"data":"private"}""",
            """{"version":1,"header":{"slots":[{}],"params":{}},"db":"private"}""",
            """{"services":[],"servicesEncrypted":"private"}""",
            """{"services":[],"reference":"private"}""",
            """{"kdfParams":{},"encryptedData":"private"}""",
        )) {
            val failure = assertFailsWith<TransferFailure> { decode(text) }
            assertEquals(TransferFailure.Reason.ACCOUNT_FILE_ENCRYPTED, failure.reason)
            assertNull(failure.cause)
            assertFalse(failure.message.orEmpty().contains("private"))
        }
    }

    private suspend fun decode(text: String) = AccountFiles.decode(text.encodeToByteArray())
}
