package app.ember.tv

import app.ember.tv.player.PositionStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResumeKeepTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun positionsOlderThanTheChosenTimeAreLetGo() {
        val ctx = PersistenceContext(temp.newFolder())
        val store = PositionStore(ctx)
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        store.put("recent", 60_000, 3_600_000)
        ctx.getSharedPreferences("positions", 0).edit().putString("old", "60000,3600000,${now - 31 * day}").commit()
        ctx.getSharedPreferences("positions", 0).edit().putString("undated", "60000,3600000").commit()

        PositionStore.prune(ctx, 30, now)
        assertEquals(60_000L to 3_600_000L, store.get("recent"))
        assertNull(store.get("old"))
        // A position saved before dates were kept gets the full time from now.
        assertEquals(60_000L to 3_600_000L, store.get("undated"))

        ctx.getSharedPreferences("positions", 0).edit().putString("old", "60000,3600000,${now - 400 * day}").commit()
        PositionStore.prune(ctx, 0, now)
        assertEquals(60_000L to 3_600_000L, store.get("old"))
    }
}
