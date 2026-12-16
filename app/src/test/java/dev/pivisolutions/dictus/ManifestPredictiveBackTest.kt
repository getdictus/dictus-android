package dev.pivisolutions.dictus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.w3c.dom.Element
import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The app opts in to predictive back (#311): without it, Android 13-15 move the screen only after
 * the finger lifts.
 */
@RunWith(RobolectricTestRunner::class)
class ManifestPredictiveBackTest {
    private val androidNamespace = "http://schemas.android.com/apk/res/android"

    private fun mergedManifest(): org.w3c.dom.Document {
        val properties = Properties().apply {
            ManifestPredictiveBackTest::class.java.getResourceAsStream(
                "/com/android/tools/test_config.properties",
            )!!.use(::load)
        }
        val configuredPath = properties.getProperty("android_merged_manifest")
        val manifestFile = sequenceOf(File(configuredPath), File("app", configuredPath)).first(File::isFile)
        return DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(manifestFile)
    }

    @Test
    fun `the application opts in to predictive back and no activity opts out`() {
        val document = mergedManifest()
        val application = document.getElementsByTagName("application").item(0) as Element

        assertEquals("true", application.getAttributeNS(androidNamespace, "enableOnBackInvokedCallback"))
        val activities = document.getElementsByTagName("activity")
        for (i in 0 until activities.length) {
            val activity = activities.item(i) as Element
            assertNotEquals(
                activity.getAttributeNS(androidNamespace, "name"),
                "false",
                activity.getAttributeNS(androidNamespace, "enableOnBackInvokedCallback"),
            )
        }
    }
}
