package app.ember.tv

import app.ember.tv.system.TvHealth
import org.junit.Assert.assertEquals
import org.junit.Test

class TvHealthTest {
    /** #955: the heaviest apps, from the system's memory report, with an app's extra processes added in. */
    @Test fun readsTheHeaviestAppsFromTheMemoryReport() {
        val out = """
            Applications Memory Usage (in Kilobytes):

            Total RSS by process:
                367,120K: app.ember.tv (pid 1234 / activities)
                210,004K: com.google.android.katniss:search (pid 2222)
                 90,500K: com.google.android.katniss (pid 2223)
                 50,000K: system (pid 100)

            Total RSS by OOM adjustment:
        """.trimIndent()
        val top = TvHealth.parseTop(out)
        assertEquals("app.ember.tv" to 367_120L, top[0])
        assertEquals("com.google.android.katniss" to 300_504L, top[1])
        assertEquals(3, top.size)
    }
}
