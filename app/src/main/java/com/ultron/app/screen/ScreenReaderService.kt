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
        instance = this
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

    /**
     * One read of the app in front RIGHT NOW, for a voice request ("open Settings then read the screen").
     * Null if ULTRON itself is in front (nothing to read). Same filters as the shortcut read (no passwords, banking blocked).
     */
    fun readNow(): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg.isEmpty() || pkg == packageName) return null
        val texts = mutableListOf<String>()
        collect(root, texts, 0)
        val app = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        return ScreenRules.snapshot(pkg, app, texts, System.currentTimeMillis()).also { snapshot.value = it }
    }

    private fun collect(n: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (n == null || depth > 40 || out.size > 300) return
        if (!n.isPassword && n.isVisibleToUser) {
            n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
            if (n.text == null) n.contentDescription?.toString()?.takeIf { it.isNotBlank() && it.length > 2 }?.let { out += it }
        }
        for (i in 0 until n.childCount) collect(n.getChild(i), out, depth + 1)
    }

    // ---------- Feature 03: voice phone control (only when YOU ask, and only if "Voice phone control" is ON) ----------

    /** Package of the app on screen now (read only when a command needs it). */
    fun foreground(): Pair<String, String> {
        val pkg = rootInActiveWindow?.packageName?.toString().orEmpty()
        val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        return pkg to label
    }

    fun global(op: com.ultron.app.actions.NavOp): Boolean {
        val a = when (op) {
            com.ultron.app.actions.NavOp.BACK -> GLOBAL_ACTION_BACK
            com.ultron.app.actions.NavOp.HOME -> GLOBAL_ACTION_HOME
            com.ultron.app.actions.NavOp.RECENTS -> GLOBAL_ACTION_RECENTS
            com.ultron.app.actions.NavOp.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            com.ultron.app.actions.NavOp.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            com.ultron.app.actions.NavOp.LOCK -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_LOCK_SCREEN else return false
            com.ultron.app.actions.NavOp.SCREENSHOT -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_TAKE_SCREENSHOT else return false
            com.ultron.app.actions.NavOp.SCROLL_DOWN, com.ultron.app.actions.NavOp.SCROLL_UP -> return scroll(op == com.ultron.app.actions.NavOp.SCROLL_DOWN)
        }
        return performGlobalAction(a)
    }

    private fun walk(n: AccessibilityNodeInfo?, depth: Int, visit: (AccessibilityNodeInfo) -> Unit) {
        if (n == null || depth > 40) return
        visit(n)
        for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1, visit)
    }

    private fun labelOf(n: AccessibilityNodeInfo): String? =
        (n.text?.toString()?.takeIf { it.isNotBlank() } ?: n.contentDescription?.toString()?.takeIf { it.isNotBlank() })?.trim()

    private fun clickableSelfOrParent(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var c: AccessibilityNodeInfo? = n
        var k = 0
        while (c != null && k < 6) { if (c.isClickable && c.isEnabled) return c; c = c.parent; k++ }
        return null
    }

    /** Labels on screen (visible, non-password), with whether they can be tapped. */
    fun items(): List<AutomationRules.Item> {
        val out = mutableListOf<AutomationRules.Item>()
        walk(rootInActiveWindow, 0) { n ->
            if (n.isVisibleToUser && !n.isPassword) labelOf(n)?.let { out += AutomationRules.Item(it.take(60), clickableSelfOrParent(n) != null, n.isEditable) }
        }
        return out
    }

    /** Result of "tap X": the label tapped, or the choices when several match, or why nothing was tapped. */
    data class TapOutcome(val tapped: String? = null, val choices: List<String> = emptyList(), val count: Int = 0, val notClickable: String? = null, val risky: String? = null)

    /** Taps the one control matching [said]. Never guesses between several equally good matches. */
    fun tap(said: String): TapOutcome {
        val nodes = mutableListOf<Pair<AccessibilityNodeInfo, AutomationRules.Item>>()
        walk(rootInActiveWindow, 0) { n ->
            if (n.isVisibleToUser && !n.isPassword) labelOf(n)?.let { nodes += n to AutomationRules.Item(it.take(60), clickableSelfOrParent(n) != null) }
        }
        return when (val c = AutomationRules.choose(said, nodes.map { it.second })) {
            AutomationRules.Choice.None -> TapOutcome()
            is AutomationRules.Choice.Many -> TapOutcome(choices = c.labels, count = c.count)
            is AutomationRules.Choice.One -> {
                val (node, item) = nodes[c.index]
                val target = clickableSelfOrParent(node) ?: return TapOutcome(notClickable = item.label)
                // You said something harmless but the matching button deletes/sends/buys: don't tap it unasked.
                if (AutomationRules.risky(item.label) && !AutomationRules.risky(said)) return TapOutcome(risky = item.label)
                if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) TapOutcome(tapped = item.label) else TapOutcome(notClickable = item.label)
            }
        }
    }

    enum class SearchStep { SUBMITTED, TYPED, NO_SEARCH, WRONG_APP, NOT_TYPED }

    data class Pick(val title: String? = null, val found: Int = 0, val wrongApp: Boolean = false, val ads: Int = 0)

    /**
     * Taps the [n]th real video in YouTube's results (you asked for it by voice). Videos are recognised by YouTube's own
     * accessibility descriptions ("… views … play video"); ads/sponsored items are skipped and never counted.
     */
    fun pickYouTubeResult(n: Int, pkg: String = "com.google.android.youtube"): Pick {
        if (front() != pkg) return Pick(wrongApp = true)
        val seen = LinkedHashMap<String, AccessibilityNodeInfo>()
        var ads = 0
        walk(rootInActiveWindow, 0) { node ->
            if (!node.isVisibleToUser) return@walk
            val d = node.contentDescription?.toString() ?: return@walk
            if (com.ultron.app.actions.YouTubeRules.isAd(d)) { ads++; return@walk }
            if (com.ultron.app.actions.YouTubeRules.isVideoResult(d) && d !in seen) seen[d] = node
        }
        val ordered = seen.entries.sortedBy { e -> android.graphics.Rect().also { e.value.getBoundsInScreen(it) }.top }
        val e = ordered.getOrNull(n - 1) ?: return Pick(found = ordered.size, ads = ads)
        val target = clickableSelfOrParent(e.value) ?: return Pick(found = ordered.size, ads = ads)
        if (front() != pkg) return Pick(wrongApp = true)
        return if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) Pick(com.ultron.app.actions.YouTubeRules.title(e.key), ordered.size, ads = ads)
        else Pick(found = ordered.size, ads = ads)
    }

    private fun front(): String? = rootInActiveWindow?.packageName?.toString()

    /** The app's search text field: the focused one, else one that looks like search, else the only text field. */
    private fun searchField(): AccessibilityNodeInfo? {
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable && !it.isPassword }?.let { return it }
        val edits = mutableListOf<AccessibilityNodeInfo>()
        walk(rootInActiveWindow, 0) { n -> if (n.isEditable && !n.isPassword && n.isVisibleToUser) edits += n }
        return edits.firstOrNull { AutomationRules.isSearchControl(it.hintText?.toString() ?: it.text?.toString() ?: it.contentDescription?.toString(), it.viewIdResourceName) }
            ?: edits.singleOrNull()
    }

    private fun searchControl(): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        walk(rootInActiveWindow, 0) { n ->
            if (best == null && n.isVisibleToUser && AutomationRules.isSearchControl(labelOf(n), n.viewIdResourceName)) best = clickableSelfOrParent(n)
        }
        return best
    }

    /**
     * Universal in-app search (you asked for it by voice): only in [pkg], checked before typing; taps the search control,
     * types [query], presses the keyboard's Enter/Search (Android 11+). Never into password fields.
     */
    suspend fun searchFlow(query: String, pkg: String): SearchStep {
        if (front() != pkg) return SearchStep.WRONG_APP
        var field = searchField()
        if (field == null) {
            val ctl = searchControl() ?: return SearchStep.NO_SEARCH
            ctl.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            for (i in 0 until 10) { kotlinx.coroutines.delay(250); field = searchField(); if (field != null) break }
        }
        val f = field ?: return SearchStep.NO_SEARCH
        if (front() != pkg) return SearchStep.WRONG_APP
        if (f.isPassword) return SearchStep.NOT_TYPED
        f.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
        if (!f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return SearchStep.NOT_TYPED
        f.refresh()
        if (f.text?.toString()?.contains(query, ignoreCase = true) != true) return SearchStep.NOT_TYPED
        if (Build.VERSION.SDK_INT >= 30 && f.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) return SearchStep.SUBMITTED
        return SearchStep.TYPED
    }

    /** Types into the focused field. Never into password fields. Returns true only if the field now shows the text. */
    fun type(text: String): String? {
        val f = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return "no text field is selected. Tap the field first, then ask again"
        if (f.isPassword) return "that is a password field, and I never type into those"
        if (!f.isEditable) return "the selected item isn't a text field"
        val args = android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "the app didn't accept the text"
        f.refresh()
        return if (f.text?.toString()?.contains(text) == true) null else "I typed it but couldn't confirm it appeared"
    }

    /** Scrolls the biggest scrollable area on screen (the main list, not a small carousel). */
    private fun scroll(forward: Boolean): Boolean {
        var target: AccessibilityNodeInfo? = null
        var bestArea = -1L
        val r = android.graphics.Rect()
        walk(rootInActiveWindow, 0) { n ->
            if (n.isScrollable && n.isVisibleToUser) {
                n.getBoundsInScreen(r)
                val area = r.width().toLong() * r.height().toLong()
                if (area > bestArea) { bestArea = area; target = n }
            }
        }
        val t = target ?: return false
        return t.performAction(if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* no background reading */ }
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        enabled.value = false
        if (instance === this) instance = null
        if (Build.VERSION.SDK_INT >= 26) buttonCallback?.let { accessibilityButtonController.unregisterAccessibilityButtonCallback(it) }
        return super.onUnbind(intent)
    }

    override fun onDestroy() { enabled.value = false; if (instance === this) instance = null; super.onDestroy() }

    companion object {
        const val EXTRA_SCREEN = "screen_read"
        val enabled = MutableStateFlow(false)
        /** The running service, for voice phone control. Null when you haven't enabled it. */
        @Volatile var instance: ScreenReaderService? = null
        /** The single latest read. Cleared by "forget the screen" or after 5 minutes of use. */
        val snapshot = MutableStateFlow<ScreenSnapshot?>(null)
    }
}
