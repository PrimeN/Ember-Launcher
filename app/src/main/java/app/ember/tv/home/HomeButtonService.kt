package app.ember.tv.home

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import app.ember.tv.MainActivity
import app.ember.tv.data.CrashLog
import app.ember.tv.data.Prefs

/** System-bound Home redirection; window contents are never requested or inspected. */
class HomeButtonService : AccessibilityService() {
    private val prefs by lazy {Prefs(applicationContext)}
    private val launches=HomeLaunchGate()
    private val keys=HomeKeySequence()
    private var windows:HomeWindowMatcher?=null
    private val callbacks=HomeCallbackGuard({issue,error,first->
        HomeServiceRuntime.problem(issue)
        if(first)CrashLog.note("Home button service: ${issue.name}",error)
    },HomeServiceRuntime::recovered)

    private var stopWake:(()->Unit)?=null
    fun openForStartup() {openEmber()}
    /** #465: Home after Ember updated itself, once. */
    fun openAfterUpdate() {
        StartupEvents.pending(this)?.takeIf {it.first=="update"}?.let {StartupEvents.consume(this,it)}
        openEmber()
    }
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance=this
        bound=true
        stopWake?.invoke();stopWake=StartupEvents.watch(this)
        HomeServiceRuntime.connected()
        applyConfig()
        callbacks.attempt(HomeServiceIssue.STARTUP) {
            if(prefs.homeOverride && prefs.homeAtBoot && SystemClock.elapsedRealtime()<3*60_000L && !DefaultHome.emberIsDefault(this))openEmber()
            // #465: the service comes back after Ember updated itself, maybe after the broadcast did.
            else if(StartupEvents.pendingUpdate(this))openAfterUpdate()
        }
    }

    override fun onDestroy() {
        disconnected()
        super.onDestroy()
    }
    override fun onUnbind(intent:Intent?):Boolean {
        disconnected()
        return super.onUnbind(intent)
    }
    private fun disconnected() {
        stopWake?.invoke();stopWake=null
        bound=false
        voiceLog.stop()
        keys.reset()
        // Pending reads of Google's screen would otherwise start a new watch thread after the service is gone.
        handler.removeCallbacksAndMessages(null);watchStarted=0L
        watchThread?.quitSafely();watchThread=null;watchHandler=null
        if(instance===this){instance=null;HomeServiceRuntime.disconnected()}
    }

    /** Retain Android's static capabilities; request key filtering only when explicitly selected. */
    fun applyConfig() {
        callbacks.attempt(HomeServiceIssue.HOME_DETECTION) {
            windows=HomeWindowMatcher(packageName,DefaultHome.STOCK_HOMES,DefaultHome.systemHomeTargets(this))
        }
        callbacks.attempt(HomeServiceIssue.CONFIGURATION) {
            val info=serviceInfo ?: return@attempt
            // #724: the mic button is caught too when it should open Ember's voice search.
            val probing=MicProbe.armed(SystemClock.elapsedRealtime())
            val mic=prefs.micButton!="off" || probing
            // #749: catching keys sends every remote press through this service first, which makes moving around
            // lag and jump; only remotes that have sent the mic button as a key (or the mic test) need it.
            val micKeys=probing || prefs.micButton!="off" && prefs.micKeySeen
            // #960: the remote's YouTube button does nothing once the TV's own home is off; it's caught to open YouTube.
            val catchKey=prefs.homeOverride && prefs.homeOverrideMode=="key" || micKeys || app.ember.tv.system.TuneUpStore.youtubeButton(this)
            // #752: with the log route, Google's screen isn't read, so its every content change needn't come here.
            val readScreen=mic && (probing || !voiceLog.possible())
            info.flags=if(catchKey)info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                else info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
            // #725: Google's listening screen may not hold focus, so every window on screen can be read.
            info.flags=if(readScreen)info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                else info.flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS.inv()
            // #725: with the mic setting on, Google's listening screen is watched too (and read, for what it heard).
            info.eventTypes=if(readScreen)AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            info.packageNames=((windows?.packages ?: DefaultHome.STOCK_HOMES) + (if(mic)GoogleVoice.PACKAGES else emptySet())).toTypedArray()
            serviceInfo=info
        }
        // #731: follow Google's voice requests in the log while the mic setting is on and Ember may read the log.
        if(prefs.micButton!="off" && voiceLog.possible())voiceLog.start() else voiceLog.stop()
    }

    private val voiceLog by lazy { GoogleVoiceLog.Watcher(this) { request -> handler.post { googleTitle(request) } } }

    /**
     * #731: Google Assistant or Gemini is opening a title on Google TV's page: open it in Ember instead.
     * Ember comes in a moment later, so it lands over Google's page when Google's home is on.
     */
    private fun googleTitle(request:GoogleVoiceLog.Request) {
        if(VoiceRequestCapture.running)return
        // #740: a title Gemini sends to another app opens in Ember only when that setting is on.
        if(request.otherApp && !prefs.micOverApps)return
        val words=request.words
        val mode=prefs.micButton
        val wanted=mode=="always" || mode=="ember" &&
            (MainActivity.onScreen || SystemClock.elapsedRealtime()-MainActivity.leftScreenAt<GoogleVoiceLog.PAIR_MS)
        // The other app takes a moment to come up; Ember waits a little longer so it lands on top.
        if(wanted)handler.postDelayed({ openVoice(words) },if(request.otherApp)1_500L else 600L)
    }

    private fun active()=prefs.homeOverride && SystemClock.elapsedRealtime()>bypassUntil && !DefaultHome.emberIsDefault(this)

    override fun onAccessibilityEvent(event:AccessibilityEvent?) {
        if(event!=null && event.packageName?.toString() in GoogleVoice.PACKAGES) { googleVoice(event); return }
        if(event?.eventType!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return
        callbacks.attempt(HomeServiceIssue.WINDOW_EVENT) {
            val detector=windows ?: HomeWindowMatcher(packageName,DefaultHome.STOCK_HOMES,emptySet())
            // Asking the system which app is Home is a call into it; it runs off the main thread.
            if(detector.matches(event.packageName?.toString(),event.className?.toString()))
                watcher().post { if(runCatching { active() }.getOrDefault(false))handler.post { openEmber() } }
        }
    }

    override fun onKeyEvent(event:KeyEvent?):Boolean {
        val now=SystemClock.elapsedRealtime()
        if(event!=null && event.action==KeyEvent.ACTION_DOWN && MicProbe.armed(now) && event.keyCode !in PROBE_IGNORED)
            MicProbe.saw(now,"Ember received the key ${KeyEvent.keyCodeToString(event.keyCode)} (${event.keyCode}).")
        if(event!=null && event.keyCode in MIC_KEYS) {
            // #749: from now on this TV's mic button is caught as a key.
            if(!prefs.micKeySeen){prefs.micKeySeen=true}
            return micKey(event)
        }
        if(event!=null && event.keyCode==KeyEvent.KEYCODE_BUTTON_3 && app.ember.tv.system.TuneUpStore.youtubeButton(this)) {
            if(event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0)app.ember.tv.system.TuneUp.openYoutube(this)
            return true
        }
        if(event?.keyCode!=KeyEvent.KEYCODE_HOME)return false
        if(event.action==KeyEvent.ACTION_UP)return keys.up()
        var handled=false
        callbacks.attempt(HomeServiceIssue.HOME_KEY) {
            if(event.action==KeyEvent.ACTION_DOWN)handled=keys.down(event.repeatCount>0,
                !event.isCanceled && prefs.homeOverrideMode=="key" && active(),::openEmber)
        }
        return handled
    }
    override fun onInterrupt(){keys.reset()}

    /** #724: the mic button opens Ember's voice search instead of Google's, by the Remote setting. */
    private fun micKey(event:KeyEvent):Boolean {
        if(!micWanted())return false
        if(event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0)openVoice(null)
        return true
    }

    /** "While Ember is on screen" counts Ember as on screen for a moment after Google's screen covers it. */
    private fun micWanted():Boolean {
        if(VoiceRequestCapture.running)return false
        val mode=prefs.micButton
        return mode=="always" || mode=="ember" && (MainActivity.onScreen || SystemClock.elapsedRealtime()-MainActivity.leftScreenAt<2_000)
    }

    private fun openVoice(heard:String?)=callbacks.attempt(HomeServiceIssue.LAUNCH) {
        startActivity(Intent(this,MainActivity::class.java).setAction(MainActivity.ACTION_VOICE_SEARCH)
            .putExtra(MainActivity.EXTRA_VOICE_TOKEN,MainActivity.voiceToken)
            .apply { heard?.let { putExtra(MainActivity.EXTRA_HEARD,it) } }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    // #725: Google's listening screen: read what it heard once the words stop changing, then close it and search in Ember.
    private val handler=android.os.Handler(android.os.Looper.getMainLooper())
    private var watchStarted=0L
    private var heard:String?=null
    private var heardAt=0L
    private var lastGoogleEventAt=0L
    private val watch=object:Runnable { override fun run() { if(bound)checkGoogleVoice() } }
    @Volatile private var bound=false

    private fun googleVoice(event:AccessibilityEvent) {
        val now=SystemClock.elapsedRealtime()
        // #738: Ember's own voice search is listening in Google's speech box; leave it be.
        if(now<MainActivity.ownVoiceUntil)return
        if(event.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            MicProbe.saw(now,"Google's listening screen opened (${event.packageName}). Ember can catch it this way.")
        lastGoogleEventAt=now
        // #739: with the log route on, Ember gets Google's own words from the log (#731); reading Google's screen
        // would close Gemini and open an empty search that listens again.
        if(voiceLog.running){watchStarted=0L;return}
        // Words Google shows can also come with its own update events. Its screen is read off the main thread.
        if(watchStarted!=0L) {
            val shown=event.text.map { it.toString() } + listOfNotNull(event.contentDescription?.toString())
            val source=event.source
            watcher().post {
                val words=runCatching { GoogleVoice.transcript(shown + texts(source)) }.getOrNull()
                if(words!=null)handler.post { if(watchStarted!=0L && words!=heard){heard=words;heardAt=now} }
            }
            return
        }
        if(!micWanted())return
        watchStarted=now;heard=null;heardAt=now
        handler.post(watch)
    }

    /** Reads Google's screen off the main thread, then decides on the main thread. */
    private fun checkGoogleVoice() {
        watcher().post {
            val read=runCatching { googleRoot().let { root -> (root!=null) to root?.let { GoogleVoice.transcript(texts(it)) } } }
            handler.post {
                callbacks.attempt(HomeServiceIssue.WINDOW_EVENT) {
                    val (present,words)=read.getOrElse { throw (it as? RuntimeException ?: RuntimeException(it)) }
                    if(bound)decideGoogleVoice(present,words)
                }
            }
        }
    }

    private fun decideGoogleVoice(present:Boolean,words:String?) {
        val now=SystemClock.elapsedRealtime()
        if(words!=null && words!=heard){heard=words;heardAt=now}
        val settled=heard!=null && now-heardAt>=GoogleVoice.SETTLE_MS
        val gone=!present && now-lastGoogleEventAt>1_500 && now-watchStarted>1_500
        when {
            settled -> finishGoogleVoice(heard,present)
            gone || now-watchStarted>GoogleVoice.GIVE_UP_MS -> finishGoogleVoice(heard,present)
            else -> handler.postDelayed(watch,300)
        }
    }

    private fun finishGoogleVoice(words:String?,googleShown:Boolean) {
        watchStarted=0L
        // #742: nothing read from Google's screen: leave Google (Gemini) to finish, rather than close it and listen again.
        if(words==null)return
        if(googleShown)performGlobalAction(GLOBAL_ACTION_BACK)
        openVoice(words)
    }

    /** Reading other apps' screens and asking the system about Home are calls into it; they run on this thread. */
    private var watchThread:android.os.HandlerThread?=null
    private var watchHandler:android.os.Handler?=null
    private fun watcher():android.os.Handler {
        watchHandler?.takeIf { watchThread?.isAlive==true }?.let { return it }
        val t=android.os.HandlerThread("ember-home-watch").apply { start() }
        watchThread=t
        return android.os.Handler(t.looper).also { watchHandler=it }
    }

    /** #747: Ember is following Google's requests in the log right now. */
    val followingGoogle get()=voiceLog.running

    /** Google's listening screen, wherever it is among the windows on screen. */
    private fun googleRoot():android.view.accessibility.AccessibilityNodeInfo? =
        runCatching { getWindows().firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName?.toString() in GoogleVoice.PACKAGES } } }.getOrNull()
            ?: rootInActiveWindow?.takeIf { it.packageName?.toString() in GoogleVoice.PACKAGES }

    private fun texts(node:android.view.accessibility.AccessibilityNodeInfo?,out:MutableList<String> = mutableListOf(),depth:Int=0):List<String> {
        if(node==null || depth>25 || out.size>80)return out
        node.text?.toString()?.let(out::add)
        node.contentDescription?.toString()?.let(out::add)
        for(i in 0 until node.childCount)texts(node.getChild(i),out,depth+1)
        return out
    }

    private fun openEmber():Boolean=launches.open(SystemClock.elapsedRealtime()) {
        callbacks.attempt(HomeServiceIssue.LAUNCH) {
            startActivity(Intent(this,MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }
    }

    companion object {
        /** The remote's Assistant/mic and Search keys. */
        val MIC_KEYS=setOf(KeyEvent.KEYCODE_ASSIST,KeyEvent.KEYCODE_VOICE_ASSIST,KeyEvent.KEYCODE_SEARCH)
        /** Moving around Settings to the test row isn't what the test is looking for. */
        private val PROBE_IGNORED=setOf(KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_BACK)
        @Volatile var instance:HomeButtonService?=null
        @Volatile var bypassUntil=0L
    }
}
