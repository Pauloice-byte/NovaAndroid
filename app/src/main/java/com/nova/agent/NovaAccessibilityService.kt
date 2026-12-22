package com.nova.agent

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class NovaAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val root = rootInActiveWindow ?: return
        val collected = StringBuilder()
        fun walk(node: AccessibilityNodeInfo?, depth: Int = 0) {
            if (node == null || depth > 20 || collected.length > 12000) return
            node.text?.let { if (it.isNotBlank()) collected.append(it).append('\n') }
            node.contentDescription?.let { if (it.isNotBlank()) collected.append(it).append('\n') }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root)
        NovaScreenState.latestText = collected.toString()
    }
    override fun onInterrupt() {}
    companion object { @Volatile var instance: NovaAccessibilityService? = null }
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onDestroy() { instance = null; super.onDestroy() }
    fun performBack() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performHome() = performGlobalAction(GLOBAL_ACTION_HOME)
}
object NovaScreenState { @Volatile var latestText: String = "" }
