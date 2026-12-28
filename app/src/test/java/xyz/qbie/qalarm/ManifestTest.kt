package xyz.qbie.qalarm

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

/** Keep the platform permission contract covered alongside the AlarmManager gate. */
class ManifestTest {
    private val android = "http://schemas.android.com/apk/res/android"
    private val manifest = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))

    private fun elements(tag: String): List<Element> {
        val nodes = manifest.getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    @Test fun exactAlarmPermissionIsAlwaysPresentAndNoAudioOverridesOrBroadMediaAccess() {
        val nodes = elements("uses-permission")
        val all = nodes.associateBy { it.getAttributeNS(android, "name").removePrefix("android.permission.") }
        val exact = requireNotNull(all["USE_EXACT_ALARM"])
        assertFalse(exact.hasAttributeNS(android, "maxSdkVersion"))
        assertTrue(all.keys.containsAll(listOf("RECEIVE_BOOT_COMPLETED", "WAKE_LOCK",
            "FOREGROUND_SERVICE_MEDIA_PLAYBACK", "POST_NOTIFICATIONS", "USE_FULL_SCREEN_INTENT")))
        assertTrue(all.keys.containsAll(listOf("INTERNET", "ACCESS_NETWORK_STATE",
            "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION")))
        assertTrue(all.keys.intersect(setOf("ACCESS_FINE_LOCATION", "READ_MEDIA_AUDIO", "RECORD_AUDIO",
            "MANAGE_EXTERNAL_STORAGE", "WRITE_SETTINGS", "MODIFY_AUDIO_SETTINGS", "BLUETOOTH_CONNECT")).isEmpty())
    }

    @Test fun onlyTheLauncherIsPublicAndTheAlarmCanRunAtLockedBoot() {
        val nodes = listOf("activity", "receiver", "service").flatMap(::elements)
        val public = nodes.filter { it.getAttributeNS(android, "exported") == "true" }
        val job = public.single { it.getAttributeNS(android, "name") == ".WeatherJob" }
        assertEquals("android.permission.BIND_JOB_SERVICE", job.getAttributeNS(android, "permission"))
        assertEquals(".MainActivity", (public - job).single().getAttributeNS(android, "name"))
        for (name in listOf(".ClockReceiver", ".RingingService", ".RingingActivity")) {
            val node = nodes.single { it.getAttributeNS(android, "name") == name }
            assertEquals("true", node.getAttributeNS(android, "directBootAware"))
        }
    }
}
