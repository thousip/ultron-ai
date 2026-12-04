package com.ultron.app.screen

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.ultron.app.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * M9 consent-based screen awareness.
 * - Works only after YOU enable "ULTRON screen reader" in Android → Accessibility.
 * - Reads the screen ONLY when you press the accessibility shortcut/button — never in the background, never continuously.
 * - Password fields, banking/payment apps and OTP-like text are skipped. Kept in memory only; never sent to Cloud AI (D7).
 */
class ScreenReaderService : AccessibilityService() {
    private var buttonCallback: AccessibilityButtonController.AccessibilityButtonCallback? = null

    override fun onServiceConnected() {
        enabled.value = true
        if (Build.VERSION.SDK_INT >= 26) {
            serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_ACCESSIBILITY_BUTTON }
            buttonCallback = object : AccessibilityButtonController.AccessibilityButtonCallback() {
                override fun onClicked(controller: AccessibilityButtonController) = readOnce()
            }.also { accessibilityButtonController.registerAccessibilityButtonCallback(it) }
        }
    }

    /** One read of the current screen, then ULTRON opens and tells you what it saw. */
    private fun readOnce() {
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString().orEmpty()
        if (root == null || pkg.isEmpty() || pkg == packageName) {
            Toast.makeText(this, "Open the app you want ULTRON to read, then press the shortcut.", Toast.LENGTH_SHORT).show()
            return
        }
        val texts = mutableListOf<String>()
        collect(root, texts, 0)
        val app = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        snapshot.value = ScreenRules.snapshot(pkg, app, texts, System.currentTimeMillis())
        Toast.makeText(this, "ULTRON read this screen once", Toast.LENGTH_SHORT).show()
        // Allowed: accessibility services may open their own app. ULTRON then speaks a short summary.
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_SCREEN, true))
    }

    private fun collect(n: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (n == null || depth > 40 || out.size > 300) return
        if (!n.isPassword && n.isVisibleToUser) {
            n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
            if (n.text == null) n.contentDescription?.toString()?.takeIf { it.isNotBlank() && it.length > 2 }?.let { out += it }
        }
        for (i in 0 until n.childCount) collect(n.getChild(i), out, depth + 1)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* no background reading */ }
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        enabled.value = false
        if (Build.VERSION.SDK_INT >= 26) buttonCallback?.let { accessibilityButtonController.unregisterAccessibilityButtonCallback(it) }
        return super.onUnbind(intent)
    }

    override fun onDestroy() { enabled.value = false; super.onDestroy() }

    companion object {
        const val EXTRA_SCREEN = "screen_read"
        val enabled = MutableStateFlow(false)
        /** The single latest read. Cleared by "forget the screen" or after 5 minutes of use. */
        val snapshot = MutableStateFlow<ScreenSnapshot?>(null)
    }
}
