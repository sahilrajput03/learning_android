package com.sahilrajput.pomodoro.ui.main

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent

class DeviceLockAccessibilityService : AccessibilityService() {
  override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

  override fun onInterrupt() = Unit

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
  }

  override fun onDestroy() {
    if (instance === this) instance = null
    super.onDestroy()
  }

  companion object {
    @Volatile
    private var instance: DeviceLockAccessibilityService? = null

    fun lockDevice(): Boolean {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
      return instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true
    }
  }
}
