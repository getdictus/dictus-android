package dev.pivisolutions.dictus.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pins the dedicated voice IME declaration (#572) so FlorisBoard, HeliBoard, and AOSP can discover
 * Dictus Voice as an auxiliary voice IME without modifying DictusImeService or method.xml (#195).
 */
class VoiceImeDeclarationTest {

    @Test
    fun `method_voice declares an auxiliary voice subtype hidden from the picker`() {
        val doc = parseXml("ime/src/main/res/xml/method_voice.xml")
        val root = doc.documentElement
        assertEquals("input-method", root.tagName)
        assertEquals("false", root.getAttribute("android:showInInputMethodPicker"))
        assertEquals("dev.pivisolutions.dictus.MainActivity", root.getAttribute("android:settingsActivity"))

        val subtypes = doc.getElementsByTagName("subtype")
        assertEquals(1, subtypes.length)
        val subtype = subtypes.item(0) as Element
        assertEquals("voice", subtype.getAttribute("android:imeSubtypeMode"))
        assertEquals("true", subtype.getAttribute("android:isAuxiliary"))
        assertEquals("true", subtype.getAttribute("android:overridesImplicitlyEnabledSubtype"))
    }

    @Test
    fun `manifest declares both DictusImeService and DictusVoiceImeService cleanly`() {
        val doc = parseXml("ime/src/main/AndroidManifest.xml")
        val services = doc.getElementsByTagName("service")
        val byName = (0 until services.length)
            .map { services.item(it) as Element }
            .associateBy { it.getAttribute("android:name") }

        val keyboardService = byName["dev.pivisolutions.dictus.ime.DictusImeService"]
        assertNotNull(keyboardService)
        assertEquals("@string/ime_name", keyboardService!!.getAttribute("android:label"))
        assertEquals("@xml/method", metaDataResource(keyboardService))

        val voiceService = byName["dev.pivisolutions.dictus.ime.DictusVoiceImeService"]
        assertNotNull(voiceService)
        assertEquals("@string/voice_ime_name", voiceService!!.getAttribute("android:label"))
        assertEquals("android.permission.BIND_INPUT_METHOD", voiceService.getAttribute("android:permission"))
        assertEquals("true", voiceService.getAttribute("android:exported"))
        assertEquals("@xml/method_voice", metaDataResource(voiceService))
    }

    private fun metaDataResource(service: Element): String? {
        val meta = service.getElementsByTagName("meta-data")
        return (0 until meta.length)
            .map { meta.item(it) as Element }
            .firstOrNull { it.getAttribute("android:name") == "android.view.im" }
            ?.getAttribute("android:resource")
    }

    private val repoRoot: File by lazy {
        generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
    }

    private fun parseXml(relativePath: String) =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(repoRoot, relativePath))
}
