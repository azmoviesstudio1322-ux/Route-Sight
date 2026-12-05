package app.routesight.mobile

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class I18nTest {
    private val src = listOf("src/main/java/app/routesight/mobile", "app/src/main/java/app/routesight/mobile").map(::File).first { it.isDirectory }
    private val lit = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
    private fun unescape(s: String) = s.replace("\\\"", "\"").replace("\\$", "$")

    /** Every literal passed to t(...) / t(if … "a" else "b") anywhere in the app, plus data lists shown through t(). */
    private fun keys(): Set<String> {
        val out = linkedSetOf<String>()
        src.listFiles()!!.filter { it.extension == "kt" && it.name != "Hindi.kt" }.forEach { f ->
            val s = f.readText()
            Regex("\\bt\\(" + lit.pattern).findAll(s).forEach { out += unescape(it.groupValues[1]) }
            Regex("\\bt\\(listOf\\(([^)]*)\\)").findAll(s).forEach { m -> lit.findAll(m.groupValues[1]).forEach { out += unescape(it.groupValues[1]) } }
            Regex("\\b(?:Step|Slide)\\(([^\\n]*)\\)").findAll(s).forEach { m -> lit.findAll(m.groupValues[1]).forEach { out += unescape(it.groupValues[1]) } }
        }
        out += Warehouse.stages + Warehouse.verbs.map { "$it at %s" } + Warehouse.stages.map { "Confirm " + it.lowercase() }
        out += Warehouse.closures.keys + destinations + listOf("Undo", "Correction", "Strong match", "Possible match", "Weak match")
        return out.filter { Regex("[a-z]{2}").containsMatchIn(it) && it != "Confirm " }.toSet()
    }

    @Test fun everyUiStringHasHindi() {
        val missing = keys().filter { it !in Hindi.words }
        assertTrue("Missing Hindi for: $missing", missing.isEmpty())
        assertTrue(keys().size > 250)
    }

    @Test fun placeholdersSurviveTranslation() {
        fun spec(s: String) = Regex("%(?:\\d\\$)?[sd]").findAll(s).map { it.value.replace(Regex("\\d\\$"), "") }.sorted().toList()
        Hindi.words.forEach { (en, hi) -> assertEquals("Placeholders differ for '$en'", spec(en), spec(hi)) }
    }

    @Test fun switchingLanguageChangesTextAndKeepsValues() {
        AppSettings.language = "en"
        assertEquals("Picked up at M05", handoff(0, "M05"))
        AppSettings.language = "hi"
        assertEquals("M05 पर उठाया गया", handoff(0, "M05"))
        assertEquals("E09 पर पिकअप", t("%s at %s", t("Pickup"), "E09"))
        assertEquals("जगह मेल नहीं खाती। M05 पर लेबल जाँचें।", tm("Location does not match. Check the label at M05."))
        assertEquals("Unknown text", t("Unknown text"))
    }

    @After fun reset() { AppSettings.language = "en" }
}
