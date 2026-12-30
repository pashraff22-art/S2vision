package com.s2vision

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class AimService : AccessibilityService() {

    companion object {
        var instance: AimService? = null
    }

    lateinit var controller: AimController
        private set

    override fun onServiceConnected() {
        instance = this
        controller = AimController(this)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        controller.stop()
        instance = null
        super.onDestroy()
    }
}
