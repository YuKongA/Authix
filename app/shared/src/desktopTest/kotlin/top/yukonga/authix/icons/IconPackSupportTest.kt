package top.yukonga.authix.icons

import kotlinx.coroutines.test.runTest
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class IconPackSupportTest {
    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun samplePng(): ByteArray {
        val img = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = Color(0x25, 0x63, 0xEB)
        g.fillRect(0, 0, 32, 32)
        g.dispose()
        val out = ByteArrayOutputStream()
        assertTrue(ImageIO.write(img, "png", out))
        return out.toByteArray()
    }

    @Test fun multiPackStoragePriorityAndSkikoDecodeRoundTrip() = runTest {
        val svgBytes = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
              <rect width="24" height="24" rx="6" fill="#24292F"/>
              <circle cx="12" cy="12" r="6" fill="#FFFFFF"/>
            </svg>
        """.trimIndent().encodeToByteArray()
        val pngBytes = samplePng()
        val packAZip = zipOf(
            mapOf(
                "pack.json" to """
                    {
                      "uuid": "pack-a",
                      "name": "Aegis Icons",
                      "version": 1,
                      "icons": [
                        { "filename": "icons/microsoft.svg", "name": "Microsoft", "issuer": ["Microsoft"] },
                        { "filename": "icons/github.svg", "name": "GitHub", "issuer": ["GitHub"] }
                      ]
                    }
                """.trimIndent().encodeToByteArray(),
                "icons/microsoft.svg" to svgBytes,
                "icons/github.svg" to svgBytes,
            ),
        )
        val packBZip = zipOf(
            mapOf(
                "pack.json" to """
                    {
                      "uuid": "pack-b",
                      "name": "Simple Icons",
                      "version": 1,
                      "icons": [
                        { "filename": "icons/vercel.png", "name": "Vercel", "issuer": ["Vercel"] },
                        { "filename": "icons/github.png", "name": "GitHub", "issuer": ["GitHub"] }
                      ]
                    }
                """.trimIndent().encodeToByteArray(),
                "icons/vercel.png" to pngBytes,
                "icons/github.png" to pngBytes,
            ),
        )

        val dir = Files.createTempDirectory("authix-icon-pack-test").toFile()
        try {
            val storage = FileIconPackStorage(dir)
            assertTrue(storage.loadAll().isEmpty())

            storage.save("pack-a", packAZip, listOf("pack-a"))
            storage.save("pack-b", packBZip, listOf("pack-a", "pack-b"))

            val loadedAB = storage.loadAll().map { IconPackParser.parse(readZipEntries(it)) }
            assertEquals(listOf("pack-a", "pack-b"), loadedAB.map { it.metadata.uuid })
            assertEquals("icons/microsoft.svg", loadedAB.findIcon("Microsoft")?.asset?.filename)
            assertEquals("icons/vercel.png", loadedAB.findIcon("Vercel")?.asset?.filename)
            assertEquals("pack-a", loadedAB.findIcon("GitHub")?.pack?.metadata?.uuid)

            // Reorder priority: pack-b first
            storage.saveOrder(listOf("pack-b", "pack-a"))
            val loadedBA = storage.loadAll().map { IconPackParser.parse(readZipEntries(it)) }
            assertEquals(listOf("pack-b", "pack-a"), loadedBA.map { it.metadata.uuid })
            assertEquals("pack-b", loadedBA.findIcon("GitHub")?.pack?.metadata?.uuid)

            // Decode both SVG and PNG via Skiko
            val svgMatched = loadedBA.findIcon("Microsoft")
            assertNotNull(svgMatched)
            val svgBitmap = decodeIconBitmap(svgMatched.asset.bytes, svgMatched.asset.isSvg, 96)
            assertNotNull(svgBitmap)
            assertEquals(96, svgBitmap.width)

            val pngMatched = loadedBA.findIcon("Vercel")
            assertNotNull(pngMatched)
            val pngBitmap = decodeIconBitmap(pngMatched.asset.bytes, pngMatched.asset.isSvg, 96)
            assertNotNull(pngBitmap)
            assertEquals(32, pngBitmap.width)

            // Remove pack-b and verify pack-a remains
            storage.remove("pack-b", listOf("pack-a"))
            val remaining = storage.loadAll().map { IconPackParser.parse(readZipEntries(it)) }
            assertEquals(listOf("pack-a"), remaining.map { it.metadata.uuid })
        } finally {
            dir.deleteRecursively()
        }
    }
}
