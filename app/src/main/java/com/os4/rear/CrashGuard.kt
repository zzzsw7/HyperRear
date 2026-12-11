// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperRear, https://github.com/Lewewe/HyperRear)
package com.os4.rear

import io.github.libxposed.api.XposedModule
import java.io.File

/**
 * Counts the rear launcher's crashes while HyperRear is hooked into it. [LIMIT] of them within
 * [WINDOW_MS] keep the hooks out ([tripped]) until the rear launcher or HyperRear is updated
 * ([key] changes), so the rear screen falls back to Xiaomi's own card instead of a crash loop.
 */
internal class CrashGuard(dir: String, private val key: String) {
    private val file = File(dir, "hyperrear_crashes")
    private val times = mutableListOf<Long>()
    val tripped: Boolean

    init {
        // Line 1 the key, line 2 "off" or the recent crash times.
        val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
        val same = lines.firstOrNull() == key
        tripped = same && lines.getOrNull(1) == OFF
        if (same && !tripped) lines.getOrNull(1)?.split(',')?.mapNotNullTo(times) { it.toLongOrNull() }
        if (!same) save(times.joinToString(","))
    }

    /** Counts each uncaught exception, as it takes the process down. */
    fun watch(module: XposedModule) {
        module.hook(Thread::class.java.getDeclaredMethod("dispatchUncaughtException", Throwable::class.java))
            .intercept { chain ->
                runCatching { crashed(System.currentTimeMillis()) }
                chain.proceed()
            }
    }

    @Synchronized fun crashed(now: Long) {
        times.removeAll { now - it > WINDOW_MS }
        times += now
        save(if (times.size >= LIMIT) OFF else times.joinToString(","))
    }

    private fun save(line2: String) = runCatching { file.writeText("$key\n$line2\n") }

    companion object {
        const val LIMIT = 5
        const val WINDOW_MS = 10 * 60_000L
        private const val OFF = "off"
    }
}
