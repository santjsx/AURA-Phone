package com.aura.phone.core.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LineSignatureIconsTest {

    private fun resolveModuleRoot(): File {
        val candidates = listOf(File("app"), File("."))
        return candidates.firstOrNull { File(it, "src/main/res/drawable").isDirectory }
            ?: error("Could not locate app/src/main/res/drawable from ${File(".").absolutePath}")
    }

    @Test
    fun all81LineSignatureDrawablesAreValidVectorDrawablesWithCorrectMetadata() {
        val drawableDir = File(resolveModuleRoot(), "src/main/res/drawable")
        val lineDrawables = drawableDir.listFiles { file ->
            file.isFile && file.name.startsWith("ic_line_") && file.extension == "xml"
        }?.sortedBy { it.name } ?: emptyList()

        assertEquals("Expected exact 81-icon Line Signature library", 81, lineDrawables.size)

        val expectedRtlMirrored = setOf(
            "ic_line_back",
            "ic_line_backspace",
            "ic_line_chevron_right",
            "ic_line_message",
            "ic_line_redo",
            "ic_line_undo",
        )

        val docFactory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }

        lineDrawables.forEach { file ->
            val name = file.nameWithoutExtension
            val doc = docFactory.newDocumentBuilder().parse(file)
            val root = doc.documentElement
            assertEquals("$name root tag", "vector", root.tagName)
            assertEquals("$name width", "24dp", root.getAttribute("android:width"))
            assertEquals("$name height", "24dp", root.getAttribute("android:height"))
            assertEquals("$name viewportWidth", "24", root.getAttribute("android:viewportWidth"))
            assertEquals("$name viewportHeight", "24", root.getAttribute("android:viewportHeight"))

            val isAutoMirrored = root.getAttribute("android:autoMirrored") == "true"
            if (name in expectedRtlMirrored) {
                assertTrue("$name should be RTL autoMirrored", isAutoMirrored)
            } else {
                assertFalse("$name must not be RTL autoMirrored", isAutoMirrored)
            }

            val paths = root.getElementsByTagName("path")
            assertTrue("$name must contain at least one <path>", paths.length > 0)
            for (i in 0 until paths.length) {
                val pathEl = paths.item(i) as org.w3c.dom.Element
                val pathData = pathEl.getAttribute("android:pathData")
                assertTrue("$name path[$i] must have non-empty pathData", pathData.isNotBlank())
                val strokeColor = pathEl.getAttribute("android:strokeColor")
                val fillColor = pathEl.getAttribute("android:fillColor")
                assertTrue(
                    "$name path[$i] must render ink for Compose tinting",
                    strokeColor.equals("#FFFFFFFF", ignoreCase = true) ||
                        fillColor.equals("#FFFFFFFF", ignoreCase = true)
                )
            }
        }
    }

    @Test
    fun protectedAssetsPreservedAndLegacyCallDrawablesAndMaterialIconsRemoved() {
        val moduleRoot = resolveModuleRoot()
        val drawableDir = File(moduleRoot, "src/main/res/drawable")

        listOf(
            "ic_sim_jio.xml",
            "ic_sim_airtel.xml",
            "ic_sim_vi.xml",
            "ic_sim_bsnl.xml",
            "ic_aura_launcher.xml",
            "ic_notification_call.xml",
        ).forEach { protectedFile ->
            assertTrue(
                "Protected asset must remain untouched: $protectedFile",
                File(drawableDir, protectedFile).isFile
            )
        }

        listOf(
            "ic_call_audio.xml",
            "ic_call_end.xml",
            "ic_call_hold.xml",
            "ic_call_keypad.xml",
            "ic_call_mute.xml",
            "ic_call_resume.xml",
            "ic_call_unmute.xml",
        ).forEach { legacyFile ->
            assertFalse(
                "Replaced legacy drawable should be removed: $legacyFile",
                File(drawableDir, legacyFile).exists()
            )
        }

        val mainKotlinFiles = File(moduleRoot, "src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue(mainKotlinFiles.isNotEmpty())

        val materialIconImport = Regex("""import\s+androidx\.compose\.material\.icons\.""")
        val offendingFiles = mainKotlinFiles.filter { file ->
            materialIconImport.containsMatchIn(file.readText())
        }.map { it.name }

        assertTrue(
            "Main UI sources must use Line Signature icons instead of Material Icons: $offendingFiles",
            offendingFiles.isEmpty()
        )
    }
}
