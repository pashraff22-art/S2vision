package com.s2vision

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class AimService : AccessibilityService() {

    companion object {
        var instance: AimService? = null
    }

    var controller: AimController? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        controller = AimController(this)
        instance = this
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        controller?.stop()
        controller = null
        instance = null
        super.onDestroy()
    }
}
