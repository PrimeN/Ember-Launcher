package app.ember.tv

import app.ember.tv.data.PlainHttp
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlainHttpTest {
    @Test fun httpsAndHomeNetworkLinksNeedNoWarning() {
        assertNull(PlainHttp.warning("https://addon.example.com/key/manifest.json"))
        assertNull(PlainHttp.warning("http://192.168.1.20:8096"))
        assertNull(PlainHttp.warning("http://10.0.0.5/manifest.json"))
        assertNull(PlainHttp.warning("http://nas.local:8096"))
        assertNull(PlainHttp.warning("http://jellyfin:8096"))
        assertNull(PlainHttp.warning("not a link"))
    }

    @Test fun plainHttpAcrossTheInternetIsCalledOut() {
        assertNotNull(PlainHttp.warning("http://addon.example.com/key/manifest.json"))
        assertNotNull(PlainHttp.warning("http://8.8.8.8/manifest.json"))
    }
}
