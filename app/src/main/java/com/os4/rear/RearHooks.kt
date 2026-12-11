// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperRear, https://github.com/Lewewe/HyperRear)
package com.os4.rear

import android.app.Application
import android.app.Instrumentation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import org.luckypray.dexkit.DexKitBridge

/**
 * HyperRear inside com.xiaomi.subscreencenter, the rear screen's launcher.
 *
 * - The music card (SmartAssistant widget `unified.music`) is a MAML widget built by the card's
 *   `r(Context)`; its view is swapped for [RearCardView], so no MAML is shown.
 * - The system only gives the card to whitelisted players (`m2.a.c`). The package SystemUI
 *   reports as the top media session (`m2.d.q` checks that bundle) is let through too, so every
 *   player gets it.
 *
 * Class and method names are obfuscated and change between subscreencenter builds; the comments
 * below use the 17 Pro build's. [Names.KNOWN] has one set per build, and the first set whose
 * every class and member is there is used. An unknown build is left alone.
 *
 * A build with no set is looked up with DexKit ([Names.find]).
 * shortcut: the DexKit lookup runs on every launch of such a build; cache it if launches slow down.
 */
class RearHooks : XposedModule() {
    @Volatile private var topMediaPkg = ""
    /** Set from HMC-E's Extensions page through HyperRear's bridge; null if LSPosed has none for us. */
    private val settings: SharedPreferences? by lazy {
        runCatching { getRemotePreferences(RearSettings.GROUP) }
            .onFailure { log(Log.WARN, TAG, "no settings, defaults used", it) }.getOrNull()
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (param.packageName != SUBSCREEN || !param.isFirstPackage) return
        val cl = param.classLoader
        val app = param.applicationInfo
        val moduleTime = java.io.File(moduleApplicationInfo.sourceDir).lastModified()
        val guard = CrashGuard(app.deviceProtectedDataDir, "${java.io.File(app.sourceDir).lastModified()} $moduleTime")
        if (guard.tripped) {
            log(Log.ERROR, TAG, "the rear launcher crashed ${CrashGuard.LIMIT} times with HyperRear, not hooked")
            runCatching { answerPing(moduleTime, CRASHED) }.onFailure { log(Log.ERROR, TAG, "ping receiver failed", it) }
            return
        }
        val n = Names.KNOWN.firstOrNull { it.fits(cl) }
            ?: runCatching { Names.find(app.sourceDir, Build.VERSION.INCREMENTAL) }
                .onFailure { log(Log.WARN, TAG, "names not found", it) }.getOrNull()?.takeIf { it.fits(cl) }
            ?: run {
                log(Log.ERROR, TAG, "unknown subscreencenter build, not hooked")
                runCatching { answerPing(moduleTime, UNKNOWN_BUILD) }.onFailure { log(Log.ERROR, TAG, "ping receiver failed", it) }
                return
            }
        log(Log.INFO, TAG, "subscreencenter names: ${n.build}")
        runCatching { guard.watch(this) }.onFailure { log(Log.ERROR, TAG, "crash guard failed", it) }
        runCatching { hookCard(cl, n) }.onFailure { log(Log.ERROR, TAG, "card hook failed", it) }
        runCatching { hookWhitelist(cl, n) }.onFailure { log(Log.ERROR, TAG, "whitelist hook failed", it) }
        runCatching { answerPing(moduleTime, null) }.onFailure { log(Log.ERROR, TAG, "ping receiver failed", it) }
        runCatching { hookNotification(cl, n) }.onFailure { log(Log.ERROR, TAG, "notification hook failed", it) }
        runCatching { hookCameraSwipe(cl, n) }.onFailure { log(Log.ERROR, TAG, "camera swipe hook failed", it) }
    }

    /**
     * The swipe from the left that opens the camera (Z1.b, CommonLaunchCameraGesture) asks `g()`
     * whether it may start; while the player is on screen it may not, so a swipe on the card
     * does not throw it into the camera.
     */
    private fun hookCameraSwipe(cl: ClassLoader, n: Names) {
        hook(cl.loadClass(n.cameraGesture).getDeclaredMethod("g", android.view.MotionEvent::class.java)).intercept { chain ->
            if (RearCardView.shownCard.get()?.onScreen() == true) false else chain.proceed()
        }
    }

    /**
     * A new notification opens NotificationPanel full screen from `U1.h1.run()` (case 2), on the
     * main thread, with the entry in `m1.h` (g2.b: b icon, c title, d large icon, e content) and the
     * panel in `m1.i`. While our card is on screen it becomes the card's pill instead.
     */
    private fun hookNotification(cl: ClassLoader, n: Names) {
        val runnable = cl.loadClass(n.notifRunnable)
        val case = runnable.getDeclaredField("a").apply { isAccessible = true }
        val owner = runnable.getDeclaredField("b").apply { isAccessible = true }
        val manager = cl.loadClass(n.notifManager)
        val entryField = manager.getDeclaredField("h").apply { isAccessible = true }
        val panelField = manager.getDeclaredField("i").apply { isAccessible = true }
        val enabled = cl.loadClass("com.xiaomi.subscreencenter.NotificationPanel").getDeclaredField("r")
            .apply { isAccessible = true }
        val entry = cl.loadClass(n.notifEntry)
        fun field(n: String) = entry.getDeclaredField(n).apply { isAccessible = true }
        val icon = field("b"); val title = field("c"); val large = field("d"); val content = field("e")
        hook(runnable.getDeclaredMethod("run")).intercept { chain ->
            val handled = runCatching {
                if (case.getInt(chain.thisObject) != 2) return@runCatching false
                val m = owner.get(chain.thisObject)
                val panel = panelField.get(m) ?: return@runCatching false
                // The panel is off while another service card holds the screen: nothing would show.
                if (!enabled.getBoolean(panel)) return@runCatching false
                val e = entryField.get(m) ?: return@runCatching false
                val card = RearCardView.shownCard.get() ?: return@runCatching false
                card.showNotification(title.get(e) as String? ?: "", content.get(e) as String? ?: "",
                    (large.get(e) ?: icon.get(e)) as android.graphics.Bitmap?)
                    .also { log(Log.INFO, TAG, "notification ${if (it) "shown as the pill" else "left to the panel"}") }
            }.onFailure { log(Log.WARN, TAG, "notification not taken", it) }.getOrDefault(false)
            if (handled) null else chain.proceed()
        }
    }

    /**
     * Tells HyperRear's bridge (HMC-E's setup) that this build of the hook is loaded here, or with
     * a [problem] ([CRASHED], [UNKNOWN_BUILD]) why it is not.
     */
    private fun answerPing(apkTime: Long, problem: String?) {
        hook(Instrumentation::class.java.getDeclaredMethod("callApplicationOnCreate", Application::class.java))
            .intercept { chain ->
                val result = chain.proceed()
                (chain.getArg(0) as Application).registerReceiver(object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        resultCode = if (problem == null) RearSettings.LOADED else RearSettings.NOT_HOOKED
                        getResultExtras(true).putLong(RearSettings.APK_TIME, apkTime)
                        problem?.let { getResultExtras(true).putString(RearSettings.PROBLEM, it) }
                    }
                }, IntentFilter(RearSettings.PING), Context.RECEIVER_EXPORTED)
                result
            }
    }

    private fun hookCard(cl: ClassLoader, n: Names) {
        // The card's Bundle: the only Bundle field of the cards' base class.
        val bundleField = cl.loadClass(n.card).declaredFields.single { it.type == Bundle::class.java }
            .apply { isAccessible = true }
        // The panel's double tap (Z1.d, DoubleClickGesture) sleeps the rear screen unless its `k`
        // is set during the touch; the native MAML card sets it ("interceptDoubleClick") from its
        // buttons. Its gestures see each event before the views, so setting it on our ACTION_DOWN
        // holds for that tap.
        val doubleClick = cl.loadClass(n.doubleClick)
        val intercept = doubleClick.getDeclaredField("k").apply { isAccessible = true }
        fun gestureOf(context: Context): Any? {
            var c: Context? = context
            while (c != null && c !is android.app.Activity) c = (c as? android.content.ContextWrapper)?.baseContext
            val activity = c ?: return null
            val field = generateSequence<Class<*>>(activity.javaClass) { it.superclass }
                .flatMap { it.declaredFields.asSequence() }.firstOrNull { it.type == doubleClick } ?: return null
            return field.apply { isAccessible = true }.get(activity)
        }
        hook(cl.loadClass(n.mamlCard).getDeclaredMethod("r", Context::class.java)).intercept { chain ->
            val native = chain.proceed()
            val card = bundleField.get(chain.thisObject) as? Bundle
            if (card?.getString("package_name") != MUSIC_CARD) return@intercept native
            // Read when a card is built: HMC-E restarts the rear launcher when this changes.
            if (!RearSettings.enabled(settings)) return@intercept native
            val context = chain.getArg(0) as Context
            RearMedia.update(context, card.getBundle("media_data"))
            log(Log.INFO, TAG, "music card swapped for ${RearMedia.key}, art=${RearMedia.art?.width}x${RearMedia.art?.height}, " +
                "shown=${RearMedia.shown}, running=${RearMedia.running}, dur=${RearMedia.duration}")
            // shortcut: the MAML view is still built and loaded off-screen (the card keeps sending
            // it AOD/edit commands); stop building it when RearCardView grows its own AOD.
            (native as? View)?.let {
                RearCardView(context, {
                    runCatching { gestureOf(context)?.let { g -> intercept.setBoolean(g, true) } }
                        .onFailure { log(Log.WARN, TAG, "double tap not held", it) }
                }, { RearSettings.volumeRing(settings) }, { RearSettings.progressRing(settings) }, { RearSettings.restSeconds(settings) },
                    { RearSettings.restOled(settings) }, { RearSettings.lyricsSize(settings) })
            } ?: native
        }
        // The notification card's K(view) passes its Bundle to the MAML view whenever the data
        // changes (another player, new extras): the same moment feeds RearMedia.
        cl.loadClass(n.notifCard).declaredMethods.filter { it.name == n.notifCardData && it.parameterCount == 1 }.forEach { k ->
            hook(k).intercept { chain ->
                val result = chain.proceed()
                val card = bundleField.get(chain.thisObject) as? Bundle
                if (card?.getString("package_name") == MUSIC_CARD) {
                    val view = (chain.getArg(0) as? View)
                    view?.context?.let { RearMedia.update(it, card.getBundle("media_data")) }
                }
                result
            }
        }
    }

    private fun hookWhitelist(cl: ClassLoader, n: Names) {
        hook(cl.loadClass(n.topMedia).getDeclaredMethod(n.topMediaCheck, Bundle::class.java)).intercept { chain ->
            val ok = chain.proceed() as Boolean
            if (ok) topMediaPkg = (chain.getArg(0) as Bundle).getString("packageName", "")
            ok
        }
        hook(cl.loadClass(n.musicList).getDeclaredMethod("c", String::class.java)).intercept { chain ->
            val native = chain.proceed() as Boolean
            // Off, the rear screen keeps its own list too.
            native || RearSettings.enabled(settings) &&
                (chain.getArg(0) as String?).let { it != null && it.isNotEmpty() && it == topMediaPkg }
        }
    }

    /** One subscreencenter build's obfuscated names; field and other method names did not change. */
    class Names(
        val build: String,
        val cameraGesture: String, val doubleClick: String,
        val notifRunnable: String, val notifManager: String, val notifEntry: String,
        val card: String, val mamlCard: String, val notifCard: String, val notifCardData: String,
        val topMedia: String, val topMediaCheck: String, val musicList: String,
    ) {
        /** Every class and member the hooks use is there. */
        fun fits(cl: ClassLoader) = runCatching {
            cl.loadClass(cameraGesture).getDeclaredMethod("g", android.view.MotionEvent::class.java)
            cl.loadClass(doubleClick).getDeclaredField("k")
            cl.loadClass(notifRunnable).run { getDeclaredField("a"); getDeclaredField("b"); getDeclaredMethod("run") }
            cl.loadClass(notifManager).run { getDeclaredField("h"); getDeclaredField("i") }
            cl.loadClass(notifEntry).run { listOf("b", "c", "d", "e").forEach { getDeclaredField(it) } }
            cl.loadClass("com.xiaomi.subscreencenter.NotificationPanel").getDeclaredField("r")
            cl.loadClass(card).declaredFields.single { it.type == Bundle::class.java }
            cl.loadClass(mamlCard).getDeclaredMethod("r", Context::class.java)
            check(cl.loadClass(notifCard).declaredMethods.any { it.name == notifCardData && it.parameterCount == 1 })
            cl.loadClass(topMedia).getDeclaredMethod(topMediaCheck, Bundle::class.java)
            cl.loadClass(musicList).getDeclaredMethod("c", String::class.java)
        }.isSuccess

        companion object {
            /**
             * Looks the names up in the rear launcher's [apk] by strings that stayed put across
             * builds; the ones not found by string (field names, `g`, `k`, `r`, `c`) are the same
             * as before, which [fits] checks.
             */
            fun find(apk: String, build: String): Names {
                System.loadLibrary("dexkit")
                return DexKitBridge.create(apk).use { dex ->
                    fun cls(vararg s: String) = dex.findClass { matcher { usingStrings = s.toList() } }.single().name
                    val notifCard = cls("notification_received")
                    val topMedia = dex.findMethod { matcher {
                        usingStrings = listOf("active", "packageName"); returnType = "boolean"
                        paramTypes = listOf("android.os.Bundle")
                    } }.single()
                    Names("found on $build", cls("CommonLaunchCameraGesture"), cls("DoubleClickGesture"),
                        cls("receive notification, panel enable: "), cls("post_time DESC"), cls("', mLargeIcon="),
                        cls("mrmSnapshotPath"), cls("MamlVidget"), notifCard,
                        dex.findMethod { matcher { declaredClass = notifCard; paramCount = 1; usingStrings = listOf("miui.rear.param") } }.single().name,
                        topMedia.className, topMedia.name,
                        cls("/data/system/theme_magic/users/\$user_id/subscreencenter/smart_assistant/music"))
                }
            }

            val KNOWN = listOf(
                // Xiaomi 17 Pro, versionCode 426092316.
                Names("RELEASE-1.0.2609231642", "Z1.b", "Z1.d", "U1.h1", "U1.m1", "g2.b",
                    "q2.v", "q2.k", "q2.n", "K", "m2.d", "q", "m2.a"),
                // Xiaomi 17 Pro OS4.0.10.0, versionCode 426110614.
                Names("RELEASE-1.0.2611061453", "a2.b", "a2.d", "V1.f1", "V1.k1", "h2.b",
                    "r2.v", "r2.k", "r2.n", "K", "n2.d", "q", "n2.a"),
                // Xiaomi 17 Pro Max OS4.0.6.0.XPBCNXM, versionCode 426091419.
                Names("RELEASE-1.0.2609141923", "p2.b", "p2.c", "k2.H0", "k2.L0", "v2.b",
                    "E2.w", "E2.j", "E2.n", "J", "A2.g", "o", "A2.a"),
            )
        }
    }

    companion object {
        const val TAG = "HyperRear"
        const val SUBSCREEN = "com.xiaomi.subscreencenter"
        const val MUSIC_CARD = "unified.music"
        const val CRASHED = "crashed"
        const val UNKNOWN_BUILD = "unknownBuild"
    }
}
