package com.s2vision

object Config {
    var espOn = true
    var aimOn = true

    var aimFov = 420f
    var aimOffsetY = 18f
    var sensitivity = 1.0f

    var maxStepPerTick = 70f
    var minStepPerTick = 3f
    var snapDist = 220f
    var tickMs = 12L
    var strokeMs = 20L

    var instantSnap = false
    var humanJitter = true
    var holdMs = 60L
    var releaseCooldownMs = 40L

    var swipeLeft = 0.55f
    var swipeRight = 0.95f
    var swipeTop = 0.20f
    var swipeBottom = 0.85f
    var swipeAnchorX = 0.78f
    var swipeAnchorY = 0.55f
}
