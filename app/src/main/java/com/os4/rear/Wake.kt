// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperRear, https://github.com/Lewewe/HyperRear)
package com.os4.rear

import android.app.Activity
import android.os.Bundle

/**
 * Started by HMC-E, without root, when HyperOS will not let it cold-start [Bridge] (its AutoStart
 * check rejects providers, not an activity the foreground app opens). Starting it starts this
 * process; it closes at once, and the bridge answers from then on.
 */
class Wake : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }
}
