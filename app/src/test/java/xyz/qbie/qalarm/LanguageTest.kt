package xyz.qbie.qalarm

import java.io.File
import java.time.LocalTime
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class LanguageTest {
    @Test fun localeSelectionCanLeadApplicationResourcesAfterUpgrade() {
        assertTrue(staleLanguage("en", currentEnglish = false))
        assertTrue(staleLanguage("zh", currentEnglish = true))
        assertFalse(staleLanguage("en", currentEnglish = true))
        assertFalse(staleLanguage("zh", currentEnglish = false))
        assertFalse(staleLanguage(null, currentEnglish = false))
        assertFalse(staleLanguage("ja", currentEnglish = true))
    }

    @Test fun inputRoundTripsAllTimesIncludingNoonAndMidnight() {
        for (full in listOf(true, false)) for (minute in 0 until 1440) {
            val hour = minute / 60
            val rebuilt = resolveHour(inputHour(hour, full), full, hour >= 12)!!
            assertEquals(minute, rebuilt * 60 + minute % 60)
        }
        assertEquals(0, resolveHour(12, false, false))
        assertEquals(12, resolveHour(12, false, true))
        assertEquals(19, resolveHour(7, false, true))
        assertNull(resolveHour(null, false, false))
        assertNull(resolveHour(0, false, true))
        assertNull(resolveHour(13, false, false))
        assertNull(resolveHour(24, true, true))
    }

    @Test fun timeFormattingDoesNotModifyAlarmOrDuration() {
        val alarm = Alarm(minute = 13 * 60 + 3, name = "鬧鐘", note = "Badge")
        val clock = LocalTime.ofSecondOfDay(alarm.minute * 60L)
        assertEquals("1:03 PM", clock.format(timeFormat(false, true)))
        assertEquals("13:03", clock.format(timeFormat(true, false)))
        assertTrue(clock.format(timeFormat(false, false)).contains("下午"))
        assertEquals("13:03:00", countdownDigits(alarm.minute * 60_000L))
        assertEquals("鬧鐘", alarm.name)
    }

    @Test fun outputDescriptionsDistinguishHeadphonesAndPhone() {
        assertEquals("Phone speaker, Bluetooth audio", routes(listOf(2, 8, 7), en = true))
        assertEquals("手機喇叭、藍牙音訊", routes(listOf(2, 8, 7), en = false))
    }

    @Test fun languageResourcesMatchAcrossAllScreens() {
        val parser = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        fun names(folder: String): Set<String> = buildSet {
            for (file in File("src/main/res/$folder").listFiles().orEmpty().filter { it.extension == "xml" }) {
                val nodes = parser.parse(file).documentElement.childNodes
                for (i in 0 until nodes.length) {
                    val element = nodes.item(i) as? Element ?: continue
                    if (element.tagName !in listOf("string", "string-array", "plurals") ||
                        element.getAttribute("translatable") == "false") continue
                    val name = element.getAttribute("name")
                    assertTrue(name, element.textContent.isNotBlank())
                    assertTrue(name, add(name))
                }
            }
        }
        val base = names("values")
        assertTrue(base.containsAll(listOf("app_name", "alarm_tab", "widget_description", "speaker_test")))
        assertEquals(base, names("values-zh-rTW"))
    }
}
