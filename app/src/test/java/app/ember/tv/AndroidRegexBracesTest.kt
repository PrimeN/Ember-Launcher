package app.ember.tv

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #649: Android's regex engine (ICU) refuses a "{" or "}" that is not escaped and not part of a
 * {n,m} count, while the desktop JVM these tests run on accepts it. One such pattern in an object
 * broke every downloaded subtitle on TVs, so the sources are checked here instead.
 */
class AndroidRegexBracesTest {
    private val call = Regex("""(?:Regex|Pattern\.compile)\s*\(\s*(?:"{3}([\s\S]*?)"{3}|"((?:[^"\\]|\\.)*)")""")

    private fun unescapedBrace(rx: String): Boolean {
        var i = 0; var inClass = false
        while (i < rx.length) {
            val c = rx[i]
            when {
                c == '\\' -> { i += 2; continue }
                inClass -> if (c == ']') inClass = false
                c == '[' -> inClass = true
                c == '{' -> {
                    val count = Regex("""\{\d+(,\d*)?\}""").find(rx, i)
                    if (count == null || count.range.first != i) return true
                    i = count.range.last + 1; continue
                }
                c == '}' -> return true
            }
            i++
        }
        return false
    }

    /** A Kotlin string literal as the regex engine will see it (only the escapes that matter here). */
    private fun unquote(s: String) = buildString {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) { append(if (s[i + 1] == '\\') "\\" else "\\" + s[i + 1]); i += 2 } else { append(s[i]); i++ }
        }
    }

    @Test fun noUnescapedBracesInPatterns() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val bad = root.walk().filter { it.extension == "kt" }.flatMap { file ->
            val text = file.readText()
            call.findAll(text).mapNotNull { m ->
                val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
                if ("\${" in raw) return@mapNotNull null
                val rx = if (m.groupValues[1].isNotEmpty()) raw else unquote(raw)
                if (unescapedBrace(rx)) "${file.name}:${text.substring(0, m.range.first).count { it == '\n' } + 1}" else null
            }
        }.toList()
        assertTrue("Escape { and } in these patterns (Android rejects them): $bad", bad.isEmpty())
    }
}
