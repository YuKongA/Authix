package top.yukonga.authix.icons

import top.yukonga.authix.otp.Otp
import top.yukonga.authix.transfer.TransferFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IconPackTest {
    private val sampleSvg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\"></svg>".encodeToByteArray()
    private val samplePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    @Test
    fun parsesStandardAegisPackAndMatchesIssuers() {
        val manifest = """
            {
              "uuid": "c553f06f-2a17-46ca-87f5-56af90dd0500",
              "name": "Aegis Icons",
              "version": 3,
              "icons": [
                {
                  "filename": "icons/github.svg",
                  "name": "GitHub",
                  "category": "Development",
                  "issuer": ["GitHub", "github.com"]
                },
                {
                  "filename": "icons/aws.png",
                  "name": "Amazon Web Services",
                  "issuer": ["Amazon Web Services", "AWS"]
                },
                {
                  "filename": "icons/cloudflare.svg",
                  "name": "Cloudflare",
                  "issuer": []
                }
              ]
            }
        """.trimIndent().encodeToByteArray()

        val pack = IconPackParser.parse(
            mapOf(
                "pack.json" to manifest,
                "icons/github.svg" to sampleSvg,
                "icons/aws.png" to samplePng,
                "icons/cloudflare.svg" to sampleSvg,
                "unused/readme.txt" to "ignored".encodeToByteArray(),
            ),
        )

        assertEquals("Aegis Icons", pack.metadata.name)
        assertEquals(3, pack.metadata.version)
        assertEquals(3, pack.metadata.iconCount)

        val gh = pack.find("GitHub", "alice")
        assertNotNull(gh)
        assertEquals("icons/github.svg", gh.filename)
        assertTrue(gh.isSvg)

        // Parentheses and domain stripping
        assertEquals("icons/github.svg", pack.find("github.com (Work)")?.filename)
        assertEquals("icons/github.svg", pack.find("https://www.github.com")?.filename)

        // Compact alphanumeric match
        val aws = pack.find("amazon-web-services")
        assertNotNull(aws)
        assertEquals("icons/aws.png", aws.filename)
        assertFalse(aws.isSvg)

        // Fallback to icon name / filename stem when issuer array is empty
        assertEquals("icons/cloudflare.svg", pack.find("Cloudflare")?.filename)
        assertEquals("icons/cloudflare.svg", pack.find("dash.cloudflare.com")?.filename)

        // Fallback to accountName prefix when issuer is blank
        assertEquals("icons/github.svg", pack.find(Otp(issuer = "", name = "GitHub:alice", secret = byteArrayOf(1)))?.filename)

        // Unmatched issuer returns null
        assertNull(pack.find("Unknown Service", "user@example.com"))
    }

    @Test
    fun supportsSingleNestedRootDirectory() {
        val manifest = """
            {
              "uuid": "11111111-1111-4111-8111-111111111111",
              "name": "Nested Pack",
              "version": 1,
              "icons": [
                { "filename": "Google.svg", "issuer": ["Google"] }
              ]
            }
        """.trimIndent().encodeToByteArray()

        val pack = IconPackParser.parse(
            mapOf(
                "nested-pack/pack.json" to manifest,
                "nested-pack/Google.svg" to sampleSvg,
            ),
        )

        assertEquals("Nested Pack", pack.metadata.name)
        assertEquals("Google.svg", pack.find("accounts.google.com")?.filename)
    }

    @Test
    fun rejectsTraversalAndInvalidManifest() {
        assertNull(IconPackParser.sanitizeZipPath("../evil.svg"))
        assertNull(IconPackParser.sanitizeZipPath("a/../b.svg"))
        assertEquals("icons/ok.svg", IconPackParser.sanitizeZipPath("/icons\\ok.svg"))

        val failure = assertFailsWith<TransferFailure> {
            IconPackParser.parse(mapOf("pack.json" to """{"name":"Empty","icons":[]}""".encodeToByteArray()))
        }
        assertEquals(TransferFailure.Reason.ICON_PACK_INVALID, failure.reason)
    }

    @Test
    fun matchesAcrossMultiplePacksWithPriorityAndFallback() {
        val packA = IconPackParser.parse(
            mapOf(
                "pack.json" to """
                    {
                      "uuid": "pack-a",
                      "name": "Aegis Icons",
                      "version": 1,
                      "icons": [
                        { "filename": "a/microsoft.svg", "issuer": ["Microsoft"] },
                        { "filename": "a/github.svg", "issuer": ["GitHub"] }
                      ]
                    }
                """.trimIndent().encodeToByteArray(),
                "a/microsoft.svg" to sampleSvg,
                "a/github.svg" to sampleSvg,
            ),
        )
        val packB = IconPackParser.parse(
            mapOf(
                "pack.json" to """
                    {
                      "uuid": "pack-b",
                      "name": "Simple Icons",
                      "version": 1,
                      "icons": [
                        { "filename": "b/vercel.svg", "issuer": ["Vercel"] },
                        { "filename": "b/github.svg", "issuer": ["GitHub"] }
                      ]
                    }
                """.trimIndent().encodeToByteArray(),
                "b/vercel.svg" to sampleSvg,
                "b/github.svg" to sampleSvg,
            ),
        )

        val aFirst = listOf(packA, packB)
        assertEquals("a/microsoft.svg", aFirst.findIcon("Microsoft")?.asset?.filename)
        assertEquals("b/vercel.svg", aFirst.findIcon("Vercel")?.asset?.filename)
        assertEquals("a/github.svg", aFirst.findIcon("GitHub")?.asset?.filename)
        assertEquals("pack-a", aFirst.findIcon("GitHub")?.pack?.metadata?.uuid)
        assertNull(aFirst.findIcon("Unmatched"))

        val bFirst = listOf(packB, packA)
        assertEquals("a/microsoft.svg", bFirst.findIcon("Microsoft")?.asset?.filename)
        assertEquals("b/vercel.svg", bFirst.findIcon("Vercel")?.asset?.filename)
        assertEquals("b/github.svg", bFirst.findIcon("GitHub")?.asset?.filename)
        assertEquals("pack-b", bFirst.findIcon("GitHub")?.pack?.metadata?.uuid)
    }
}
