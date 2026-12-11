// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperRear, https://github.com/Lewewe/HyperRear)
package com.os4.rear

import android.app.Application
import android.content.SharedPreferences
import android.os.SystemClock
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

/** HyperRear's settings, written here through LSPosed and read by [RearHooks] in the rear launcher. */
object RearSettings {
    const val GROUP = "settings"
    /** Our card in place of the native music card. Off until HMC-E's Extensions page turns it on. */
    const val ENABLED = "enabled"
    const val VOLUME_RING = "volumeRing"
    /** With the lyric open, the progress bar moves to a ring round the lower camera. */
    const val PROGRESS_RING = "progressRing"
    /** Seconds without a touch before the card drops to the panel's slowest refresh; 0 is never. */
    const val REST_SECONDS = "restSeconds"
    const val REST_DEFAULT = 60
    /** At rest the backdrop goes pure black instead of dimmed, so the OLED pixels are off. */
    const val REST_OLED = "restOled"
    /** The lyrics' size on the card, in % of its default. */
    const val LYRICS_SIZE = "lyricsSize"
    const val LYRICS_SIZE_DEFAULT = 100

    /** The rear launcher answers this ordered broadcast while [RearHooks] is loaded there. */
    const val PING = "com.os4.rear.PING"
    const val LOADED = 1
    /** The answer while the hook stays out, with the reason in [PROBLEM]. */
    const val NOT_HOOKED = 2
    const val PROBLEM = "problem"
    /** The module APK's modified time, as the loaded hook sees it: an older hook answers another. */
    const val APK_TIME = "apkTime"

    fun enabled(p: SharedPreferences?) = p?.getBoolean(ENABLED, false) ?: false
    fun volumeRing(p: SharedPreferences?) = p?.getBoolean(VOLUME_RING, true) ?: true
    fun progressRing(p: SharedPreferences?) = p?.getBoolean(PROGRESS_RING, true) ?: true
    fun restSeconds(p: SharedPreferences?) = p?.getInt(REST_SECONDS, REST_DEFAULT) ?: REST_DEFAULT
    fun restOled(p: SharedPreferences?) = p?.getBoolean(REST_OLED, false) ?: false
    fun lyricsSize(p: SharedPreferences?) = p?.getInt(LYRICS_SIZE, LYRICS_SIZE_DEFAULT) ?: LYRICS_SIZE_DEFAULT
}

class RearApp : Application() {
    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(ScopeRequester)
    }
}

/** LSPosed owns the approval and the actual scope. The callback only tracks the prompt. */
internal object ScopeRequester : XposedServiceHelper.OnServiceListener {
    private var service: XposedService? = null
    private var request: XposedService.OnScopeEventListener? = null
    private var requestedAt = 0L
    private var failed = false

    @Synchronized override fun onServiceBind(service: XposedService) {
        if (this.service !== service) {
            this.service = service
            request = null
            failed = false
        }
    }

    @Synchronized override fun onServiceDied(service: XposedService) {
        if (this.service === service) {
            this.service = null
            request = null
            failed = false
        }
    }

    /** The settings the hook reads; null until LSPosed has bound this app (the module is off). */
    @Synchronized fun settings(): SharedPreferences? =
        service?.let { runCatching { it.getRemotePreferences(RearSettings.GROUP) }.getOrNull() }

    @Synchronized fun state(): String {
        val bound = service ?: return "enable-module"
        val scope = runCatching { bound.scope }.getOrNull() ?: return "enable-module"
        if (RearHooks.SUBSCREEN in scope) {
            request = null
            failed = false
            return "ready"
        }
        if (request != null && SystemClock.elapsedRealtime() - requestedAt >= 60_000L) {
            request = null
            failed = true
        }
        return when {
            request != null -> "awaiting-approval"
            failed -> "approval-failed"
            else -> "request-scopes"
        }
    }

    fun requestScope() {
        val (bound, listener) = synchronized(this) {
            val bound = service ?: return
            if (state() !in listOf("request-scopes", "approval-failed")) return
            val listener = object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(scope: List<String>) = finish(this, false)
                override fun onScopeRequestFailed(message: String) = finish(this, true)
            }
            request = listener
            requestedAt = SystemClock.elapsedRealtime()
            failed = false
            bound to listener
        }
        runCatching { bound.requestScope(listOf(RearHooks.SUBSCREEN), listener) }
            .onFailure { finish(listener, true) }
    }

    @Synchronized private fun finish(listener: XposedService.OnScopeEventListener, failed: Boolean) {
        if (request === listener) {
            request = null
            this.failed = failed
        }
    }
}
