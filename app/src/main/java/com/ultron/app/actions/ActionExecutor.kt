package com.ultron.app.actions

import android.Manifest
import com.ultron.app.media.MediaRules.State as MState
import android.app.AlarmManager
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import androidx.core.net.toUri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.ultron.app.memory.MemoryRules
import com.ultron.app.screen.ScreenReaderService
import com.ultron.app.screen.ScreenRules
import com.ultron.app.memory.MemoryStore
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Runs phone actions with normal Android APIs and intents. No root, no shell, no hidden tricks.
 * Every result says honestly whether ULTRON could check it ([ActionResult.verified]).
 */
class ActionExecutor(private val ctx: Context) {
    val memory = MemoryStore(ctx)
    val features = com.ultron.app.features.FeatureExecutor(ctx)
    private val mediaAgent = com.ultron.app.media.MediaAgent(ctx)
    private val prefs = com.ultron.app.core.Prefs(ctx)
    private fun aliases() = AliasRules.decode(prefs.appAliases)


    private fun s(te: Boolean, en: String, tel: String) = if (te) tel else en
    private fun ok(msg: String, verified: Boolean = true) = ActionResult(true, verified, msg)
    private fun fail(msg: String) = ActionResult(false, false, msg)

    /**
     * Starts an activity. Uses ULTRON's visible screen when it is in front (Android's preferred, foreground way),
     * otherwise the app context. Returns false if Android refused; the reason goes to Diagnostics → Phone control.
     * NOTE: "true" only means Android accepted the request. Android silently drops starts it blocks from the background,
     * so app launches are checked afterwards with [launchChecked].
     */
    private fun start(i: Intent): Boolean = try {
        val host = com.ultron.app.core.AppForeground.activity()
        (host ?: ctx).startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        phoneLog("start refused: no app handles ${i.action ?: i.component?.packageName ?: "intent"}")
        false
    } catch (e: SecurityException) {
        phoneLog("start refused by Android security (${e.javaClass.simpleName})")
        false
    } catch (e: RuntimeException) {
        phoneLog("start failed: ${e.javaClass.simpleName}")
        false
    }

    private fun phoneLog(text: String) = com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.PHONE, text)

    /** The app in front according to the Accessibility service, or null if it is off. */
    private fun frontPackage(): String? = try {
        ScreenReaderService.instance?.foreground()?.first?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) { null }

    /**
     * Starts [intent] and waits (up to ~2.5 s) for evidence that it opened. [targetPkg] null = any app other than ULTRON.
     * Returns null if Android refused outright (no app / security), else the [LaunchRules.Verdict].
     */
    /** Details of the last [launchChecked] call, for Diagnostics → App launch. */
    private data class LaunchCheck(val wasVisible: Boolean, val accessibility: Boolean, val accepted: Boolean, val observed: String?)
    private var lastCheck: LaunchCheck? = null

    /** The app that came to the front since [since], from Android's usage events (needs Usage access; null otherwise). */
    private fun usageFront(since: Long): String? = try {
        val usm = ctx.getSystemService(android.app.usage.UsageStatsManager::class.java)
        val ev = usm.queryEvents(since - 300, System.currentTimeMillis() + 1000)
        val e = android.app.usage.UsageEvents.Event()
        var last: String? = null
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            @Suppress("DEPRECATION")
            if (e.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) last = e.packageName
        }
        last
    } catch (_: Exception) { null }

    private suspend fun launchChecked(intent: Intent, targetPkg: String?): LaunchRules.Verdict? {
        val wasVisible = com.ultron.app.core.AppForeground.visible
        val a11y = ScreenReaderService.instance != null
        val coveredBefore = com.ultron.app.core.AppForeground.coveredCount
        val t0 = System.currentTimeMillis()
        if (!start(intent)) { lastCheck = LaunchCheck(wasVisible, a11y, false, null); return null }
        var v = LaunchRules.Verdict.UNKNOWN
        var observed: String? = null
        val until = System.currentTimeMillis() + 2500
        while (System.currentTimeMillis() < until) {
            delay(150)
            val covered = com.ultron.app.core.AppForeground.coveredCount != coveredBefore
            // Evidence of WHICH app is in front: the Accessibility service, else Android's usage events (Usage access).
            observed = frontPackage() ?: usageFront(t0)?.takeIf { it != ctx.packageName || !covered }
            v = LaunchRules.verdict(wasVisible, covered, observed, targetPkg, ctx.packageName)
            if (v == LaunchRules.Verdict.CONFIRMED) break
            if (v == LaunchRules.Verdict.LIKELY && System.currentTimeMillis() - t0 > 1500) break   // give usage events a moment to arrive
        }
        lastCheck = LaunchCheck(wasVisible, a11y, true, observed)
        phoneLog("launch ${targetPkg ?: intent.action ?: "intent"}: $v (ULTRON was ${if (wasVisible) "in front" else "in background"}, " +
            "accessibility ${if (ScreenReaderService.instance != null) "connected" else "not connected"})")
        return v
    }

    suspend fun run(c: Command, te: Boolean, lastReply: String?, contact: Contact? = null): ActionResult = try {
        when (c) {
            is Command.OpenApp -> openApp(AliasRules.resolve(c.name, aliases()), te)
            is Command.Torch -> torch(c.on, te)
            is Command.Volume -> volume(c, te)
            is Command.Alarm -> alarm(c, te)
            is Command.Timer -> timer(c.seconds, te)
            is Command.OpenSettings -> settings(c.page, te)
            is Command.Status -> status(c.what, te)
            is Command.Search -> search(c.query, te)
            is Command.CalendarAdd -> calendarAdd(c.title, te)
            Command.CalendarOpen -> calendarOpen(te)
            Command.CopyLastReply -> copy(lastReply, te)
            Command.ReadClipboard -> readClipboard(te)
            Command.ShareLastReply -> share(lastReply, te)
            is Command.Call -> call(contact, te)
            is Command.YouTubePlay -> youtubePlay(c.query, c.n, te)
            is Command.ContactLookup -> contactLookup(c.who, te)
            Command.PreviousApp -> previousApp(te)
            is Command.Message -> if (c.whatsapp) whatsapp(contact, c.text, te) else sms(contact, c.text, te)
            is Command.Remember -> remember(c.text, te)
            Command.ListMemories -> listMemories(te)
            is Command.Forget -> forget(c.about, te)
            Command.ForgetAll -> forgetAll(te)
            is Command.ReadScreen -> readScreen(c.full, te)
            is Command.Media -> mediaSession(c.op, te) ?: media(c.op, te)
            Command.MediaNowPlaying -> nowPlaying(te)
            is Command.MediaResume -> resume(c.app?.let { AliasRules.resolve(it, aliases()) } ?: prefs.musicApp.ifBlank { null }, te)
            is Command.PlaySearch -> playSearch(c.query, c.app?.let { AliasRules.resolve(it, aliases()) } ?: prefs.musicApp.ifBlank { null }, te)
            is Command.AppSearch -> appSearch(AliasRules.resolve(c.app, aliases()), c.query, te)
            is Command.PlaceSearch -> placeSearch(c.query, te)
            is Command.SetMusicApp -> setMusicApp(c.app, te)
            is Command.SetAlias -> setAlias(c.alias, c.app, te)
            is Command.RemoveAlias -> removeAlias(c.alias, te)
            Command.ListAliases -> listAliases(te)
            is Command.Navigate -> navigate(c.destination, te)
            is Command.Nav -> if (c.op == NavOp.HOME && (ScreenReaderService.instance == null || !com.ultron.app.core.Prefs(ctx).phoneControl)) homeIntent(te) else features.run(c, te)
            Command.ForgetScreen -> { ScreenReaderService.snapshot.value = null; ok(s(te, "Done. I forgot what I read from your screen.", "స్క్రీన్ నుండి చదివినది మర్చిపోయాను.")) }
            is Command.Blocked -> fail(blockedMessage(te))
            else -> features.run(c, te)
        }
    } catch (e: Exception) {
        fail(s(te, "That didn't work: ${e.message ?: "unknown error"}.", "అది పని చేయలేదు: ${e.message ?: ""}"))
    }

    fun blockedMessage(te: Boolean) = s(
        te, "I can't help with payments, banking, OTPs or passwords. That's blocked to keep you safe.",
        "పేమెంట్లు, బ్యాంకింగ్, OTPలు, పాస్‌వర్డ్‌లు నేను చేయను. నీ భద్రత కోసం అవి బ్లాక్ చేయబడ్డాయి.",
    )

    // ---------- apps ----------
    fun launcherApps(): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(i, 0).map { it.loadLabel(pm).toString() to it.activityInfo.packageName }.distinctBy { it.second }
    }

    /**
     * "Open YouTube": finds the installed app by its visible name (PackageManager, no hard-coded packages), asks if
     * several apps match, opens it with its own launch intent, and reports what really happened.
     */
    private suspend fun openApp(name: String, te: Boolean): ActionResult {
        val apps = withContext(Dispatchers.IO) { launcherApps() }
        val res = AppMatcher.resolve(name, apps)
        phoneLog("open app \"${name.take(40)}\": ${apps.size} launcher apps visible → ${res.javaClass.simpleName}")
        // An app with exactly that name wins; otherwise core words ("phone", "camera", "messages") use their Android role,
        // so a near-name like "Phone Clone" is never opened by mistake.
        if (!(res is AppMatcher.Resolution.Found && res.exact)) openByRole(name, te)?.let { return it }
        fun note(result: String, reason: String) = com.ultron.app.diag.LaunchDiag.add(com.ultron.app.diag.LaunchDiag.Record(
            System.currentTimeMillis(), if (planRunning) "plan" else "voice/text", com.ultron.app.diag.LaunchDiag.lastCommand, name, null, null,
            false, com.ultron.app.core.AppForeground.visible, ScreenReaderService.instance != null, false, null, result, reason))
        when (res) {
            is AppMatcher.Resolution.Ambiguous -> note("AMBIGUOUS", "several apps match: " + res.options.joinToString(", ") { it.first })
            AppMatcher.Resolution.None -> note("NOT_FOUND", "no app among ${apps.size} launcher apps matches")
            else -> {}
        }
        return when (res) {
            is AppMatcher.Resolution.Found -> openPackage(res.label, res.pkg, te, name)
            is AppMatcher.Resolution.Ambiguous -> fail(s(te,
                "I found more than one app for \"$name\": ${res.options.joinToString(", ") { it.first }}. Say \"open\" and the full name.",
                "\"$name\" కి చాలా యాప్‌లు ఉన్నాయి: ${res.options.joinToString(", ") { it.first }}. పూర్తి పేరు చెప్పు."))
            AppMatcher.Resolution.None -> fail(s(te,
                if (apps.isEmpty()) "I can't see any apps on this phone, so I can't open \"$name\". (Android hid the app list from ULTRON.)"
                else "I couldn't find an app called \"$name\" on this phone.",
                "\"$name\" అనే యాప్ ఈ ఫోన్‌లో కనిపించలేదు."))
        }
    }

    /**
     * THE one way ULTRON opens an app: voice/text, the app library, panels and plans all come here.
     * Launches from the visible screen, checks the result with evidence, records Diagnostics → App launch, and if Android
     * blocked it in the background, puts up a "Tap to open" notification (your tap is allowed to open it).
     * Banking apps open only because you chose them; SONU never reads, taps or types inside them.
     */
    suspend fun launchApp(label: String, pkg: String, te: Boolean, source: String, recognised: String = label): ActionResult {
        fun record(result: String, reason: String, intentFound: Boolean, c: LaunchCheck?) = com.ultron.app.diag.LaunchDiag.add(com.ultron.app.diag.LaunchDiag.Record(
            System.currentTimeMillis(), source, if (source == "voice/text" || source == "plan") com.ultron.app.diag.LaunchDiag.lastCommand else "",
            recognised, label, pkg, intentFound, c?.wasVisible ?: com.ultron.app.core.AppForeground.visible,
            c?.accessibility ?: (ScreenReaderService.instance != null), c?.accepted ?: false, c?.observed, result, reason))
        if (pkg == ctx.packageName) return ok(s(te, "I'm already open!", "నేను ఇప్పటికే తెరిచే ఉన్నాను!"))
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: launcherIntentFor(pkg)
        if (intent == null) {
            record("NO_INTENT", "the app has no launcher screen", false, null)
            return fail(s(te, "$label is installed but has no screen Android lets me open directly.", "$label ని నేరుగా తెరవలేను."))
        }
        lastCheck = null
        val v = launchChecked(intent, pkg)
        if (v == null) {
            record("REFUSED", "Android refused the start (see Diagnostics → Phone control)", true, lastCheck)
            return fail(s(te, "Android didn't let me open $label.", "$label ని తెరవడానికి Android అనుమతించలేదు.") + tapToOpen(label, pkg, intent, te))
        }
        val reason = when (v) {
            LaunchRules.Verdict.CONFIRMED -> "seen in front"
            LaunchRules.Verdict.LIKELY -> "ULTRON was covered; which app came up wasn't confirmed (allow Usage access or the screen reader to confirm)"
            LaunchRules.Verdict.BLOCKED -> "ULTRON stayed in front: Android/ColorOS blocked it or showed a prompt"
            LaunchRules.Verdict.UNKNOWN -> "ULTRON was in the background and nothing could confirm it"
        }
        record(v.name, reason, true, lastCheck)
        if (v == LaunchRules.Verdict.CONFIRMED || v == LaunchRules.Verdict.LIKELY) rememberLaunch(pkg, label)
        val r = LaunchRules.message(v, label, te)
        return if (v == LaunchRules.Verdict.BLOCKED || v == LaunchRules.Verdict.UNKNOWN) r.copy(message = r.message + tapToOpen(label, pkg, intent, te)) else r
    }

    /**
     * Android allows an app to be opened when YOU tap a notification. When a launch was blocked or couldn't be confirmed
     * in the background, ULTRON posts "Tap to open X" (removed after 2 minutes). Returns the sentence to add, or "".
     */
    private fun tapToOpen(label: String, pkg: String, intent: Intent, te: Boolean): String {
        if (android.os.Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return ""
        return try {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
            nm.createNotificationChannel(android.app.NotificationChannel("launch", "Open apps", android.app.NotificationManager.IMPORTANCE_HIGH))
            val pi = android.app.PendingIntent.getActivity(ctx, pkg.hashCode(), Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(7000 + (pkg.hashCode() and 0xfff), android.app.Notification.Builder(ctx, "launch")
                .setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle(s(te, "Tap to open $label", "$label తెరవడానికి నొక్కు"))
                .setContentText(s(te, "Android didn't let ULTRON open it from the background.", "బ్యాక్‌గ్రౌండ్ నుండి తెరవడానికి Android అనుమతించలేదు."))
                .setContentIntent(pi).setAutoCancel(true).setTimeoutAfter(120_000).build())
            s(te, " I put a \"Tap to open $label\" notification up for you.", " \"$label తెరవడానికి నొక్కు\" నోటిఫికేషన్ పెట్టాను.")
        } catch (_: Exception) { "" }
    }

    /** Opens one installed app by package, with honest reporting (voice/text and plans). */
    private suspend fun openPackage(label: String, pkg: String, te: Boolean, recognised: String = label): ActionResult =
        launchApp(label, pkg, te, if (planRunning) "plan" else "voice/text", recognised)

    /** Set by the screen while a multi-step plan runs (for Diagnostics). */
    @Volatile var planRunning = false

    // ---------- previous app (from ULTRON's own verified launches; Android doesn't tell apps your app history) ----------
    /** Called after a confirmed/likely launch (the screen adds it to the library's "Recent"). */
    var onLaunched: ((String) -> Unit)? = null

    private fun rememberLaunch(pkg: String, label: String) = synchronized(HISTORY) {
        onLaunched?.invoke(pkg)
        HISTORY.removeAll { it.first == pkg }
        HISTORY.addLast(pkg to label)
        while (HISTORY.size > 10) HISTORY.removeFirst()
    }

    /** Apps you used most recently (newest first), from Android's usage stats if you allowed Usage access. */
    private fun recentFromUsage(): List<String> = try {
        val usm = ctx.getSystemService(android.app.usage.UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val home = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        usm.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY, now - 6 * 3600_000L, now).orEmpty()
            .filter { it.lastTimeUsed > 0 && it.packageName != home && !it.packageName.startsWith("com.android.systemui") }
            .sortedByDescending { it.lastTimeUsed }.map { it.packageName }.distinct()
    } catch (_: Exception) { emptyList() }

    private suspend fun previousApp(te: Boolean): ActionResult {
        val front = frontPackage()
        val fromUsage = recentFromUsage().firstOrNull { it != front && it != ctx.packageName }
            ?.let { p -> launcherApps().firstOrNull { it.second == p }?.let { it.second to it.first } }
        // Android's usage history knows apps you opened yourself too; ULTRON's own launch list is the fallback.
        val target = fromUsage
            ?: synchronized(HISTORY) { HISTORY.toList() }.reversed().firstOrNull { it.first != front && it.first != ctx.packageName }
            ?: return fail(s(te, "I don't know which app was before. I only remember apps I opened for you; say \"open\" and the app's name.",
                "ముందు ఏ యాప్ ఉందో తెలియదు. యాప్ పేరు చెప్పు."))
        return openPackage(target.second, target.first, te)
    }

    // ---------- YouTube: search, tap the Nth real result, check it plays ----------
    private suspend fun youtubePlay(query: String, n: Int, te: Boolean): ActionResult {
        val yt = "com.google.android.youtube"
        val opened = appSearch("youtube", query, te)
        if (!opened.success) return opened
        val svc = ScreenReaderService.instance
        if (svc == null || !prefs.phoneControl || !installed(yt)) return ActionResult(false, false, s(te,
            "I opened YouTube results for \"$query\", but I can't tap result $n myself: turn on Phone control and the ULTRON screen reader (Settings → Phone control).",
            "YouTube లో \"$query\" ఫలితాలు తెరిచాను, కానీ వీడియో నొక్కడానికి Phone control + screen reader కావాలి."))
        var pick = ScreenReaderService.Pick()
        val until = System.currentTimeMillis() + 7000
        while (System.currentTimeMillis() < until) {
            delay(500)
            pick = withContext(Dispatchers.Main) { svc.pickYouTubeResult(n, yt) }
            if (pick.title != null || (pick.found >= n)) break
        }
        phoneLog("youtube pick $n: found ${pick.found} videos, ${pick.ads} ads skipped, ${if (pick.title != null) "tapped" else if (pick.wrongApp) "YouTube not in front" else "not tapped"}")
        val title = pick.title ?: return ActionResult(false, false, when {
            pick.wrongApp -> s(te, "YouTube wasn't in front, so I didn't tap anything.", "YouTube ముందు లేదు, ఏమీ నొక్కలేదు.")
            pick.found in 1 until n -> s(te, "I see only ${pick.found} video results on screen, so I didn't pick number $n. Say \"tap\" and a title.",
                "${pick.found} వీడియోలే కనిపిస్తున్నాయి.")
            else -> s(te, "YouTube results are open, but I couldn't recognise the videos on screen, so I didn't tap anything. Say \"tap\" and a title.",
                "ఫలితాలు తెరిచాను కానీ వీడియోలు గుర్తించలేకపోయాను.")
        })
        val playing = mediaAgent.waitFor(yt, 8000) { it.state == com.ultron.app.media.MediaRules.State.PLAYING }
        return if (playing != null) ok(s(te, "Playing \"${playing.title ?: title}\" on YouTube (result $n${if (pick.ads > 0) ", ads skipped" else ""}).",
            "YouTube లో \"${playing.title ?: title}\" ప్లే అవుతోంది."))
        else ActionResult(true, false, s(te, "I tapped result $n, \"$title\", but couldn't confirm it's playing" +
            (if (mediaAgent.sessions() == null) " (allow Notification access so I can check)." else "."),
            "\"$title\" నొక్కాను, కానీ ప్లే అవుతోందో నిర్ధారించలేకపోయాను."))
    }

    // ---------- contacts ----------
    private suspend fun contactLookup(who: String, te: Boolean): ActionResult {
        if (!hasContactsPermission()) return fail(s(te, "I need permission to read your contacts to find $who. Say it again and allow it.",
            "$who ని వెతకడానికి కాంటాక్ట్స్ అనుమతి కావాలి."))
        val l = findContacts(who)
        if (l.isEmpty()) return fail(s(te, "I couldn't find $who in your contacts.", "$who కాంటాక్ట్స్‌లో లేరు."))
        val shown = l.take(3).joinToString("; ") { "${it.name}: ${it.number}" }
        return ok(if (l.size == 1) s(te, "$shown.", "$shown.") else s(te, "I found ${l.size} contacts: $shown.", "${l.size} కాంటాక్ట్‌లు: $shown."))
    }

    /** Fallback when getLaunchIntentForPackage gives nothing: the app's launcher activity, found the same way as the list. */
    private fun launcherIntentFor(pkg: String): Intent? {
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        @Suppress("DEPRECATION")
        val ri = ctx.packageManager.queryIntentActivities(q, 0).firstOrNull() ?: return null
        return Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(pkg, ri.activityInfo.name)
    }

    /**
     * Core apps whose name differs between phones (OPPO "Phone" vs "Dialer"…): opened by their Android role instead.
     * Only for these exact words, so a typo never launches an unrelated app. Null = not a core-app word.
     */
    private suspend fun openByRole(name: String, te: Boolean): ActionResult? {
        val (intent, label) = when (AppMatcher.coreRole(name)) {
            "camera" -> Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) to s(te, "the camera", "కెమెరా")
            "dialer" -> Intent(Intent.ACTION_DIAL) to s(te, "the phone app", "ఫోన్ యాప్")
            "messaging" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING) to s(te, "messages", "మెసేజెస్")
            "browser" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER) to s(te, "the browser", "బ్రౌజర్")
            "maps" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS) to s(te, "maps", "మ్యాప్స్")
            "music" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC) to s(te, "the music app", "మ్యూజిక్ యాప్")
            "gallery" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY) to s(te, "the gallery", "గ్యాలరీ")
            "contacts" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS) to s(te, "contacts", "కాంటాక్ట్స్")
            "settings" -> Intent(Settings.ACTION_SETTINGS) to s(te, "Settings", "సెట్టింగ్స్")
            else -> return null
        }
        val v = launchChecked(intent, null)
            ?: return fail(s(te, "I couldn't find an app for $label on this phone.", "$label కోసం యాప్ కనిపించలేదు."))
        return LaunchRules.message(v, label, te)
    }

    /** Home without the Accessibility service: Android's normal "go to the home screen" intent. */
    private suspend fun homeIntent(te: Boolean): ActionResult = when (launchChecked(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), null)) {
        LaunchRules.Verdict.CONFIRMED, LaunchRules.Verdict.LIKELY -> ok(s(te, "Home: done.", "హోమ్: చేశాను."))
        LaunchRules.Verdict.UNKNOWN -> ok(s(te, "I asked Android to go Home, but I can't check it.", "హోమ్‌కి వెళ్ళమని అడిగాను, చెక్ చేయలేను."), verified = false)
        else -> fail(s(te, "Android didn't let me go Home.", "హోమ్‌కి వెళ్ళలేకపోయాను."))
    }

    // ---------- media ----------
    /**
     * Sends a standard media button (down + up) to the app that is playing, like a headset button. No permission needed.
     * ULTRON can't check that the app reacted, so it never says "paused" as a fact unless the playing state changed.
     */
    private suspend fun media(op: MediaOp, te: Boolean): ActionResult {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return fail(s(te, "Audio isn't available.", "ఆడియో అందుబాటులో లేదు."))
        val key = when (op) {
            MediaOp.PLAY_PAUSE -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaOp.PLAY -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
            MediaOp.PAUSE -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaOp.NEXT -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            MediaOp.PREVIOUS -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val before = am.isMusicActive
        if (op == MediaOp.PAUSE && !before) return ok(s(te, "Nothing is playing right now.", "ఇప్పుడు ఏదీ ప్లే అవ్వడం లేదు."))
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key))
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key))
        delay(600)
        val after = am.isMusicActive
        return when (op) {
            MediaOp.PAUSE -> if (!after) ok(s(te, "Paused.", "ఆపాను.")) else fail(s(te, "I sent Pause, but something is still playing. The app may not accept media buttons.", "Pause పంపాను, కానీ ఇంకా ప్లే అవుతోంది."))
            MediaOp.PLAY -> if (after) ok(s(te, "Playing.", "ప్లే అవుతోంది.")) else fail(s(te, "I sent Play, but nothing started. Open your music app first, then say \"play\".", "Play పంపాను, కానీ ఏదీ మొదలవలేదు. ముందు మ్యూజిక్ యాప్ తెరువు."))
            else -> ok(s(te, "Sent \"${op.label}\" to the app that's playing.", "\"${op.label}\" పంపాను."), verified = false)
        }
    }

    // ---------- maps ----------
    /** Directions to a place you named. Opens the maps app with the destination; YOU press Start. No location is read. */
    private suspend fun navigate(dest: String, te: Boolean): ActionResult {
        val asApp = AppMatcher.resolve(dest, withContext(Dispatchers.IO) { launcherApps() })
        if (asApp is AppMatcher.Resolution.Found && asApp.exact) return openPackage(asApp.label, asApp.pkg, te)
        val q = Uri.encode(dest)
        val nav = Intent(Intent.ACTION_VIEW, ("google.navigation:q=$q").toUri())
        val geo = Intent(Intent.ACTION_VIEW, ("geo:0,0?q=$q").toUri())
        val v = launchChecked(nav, null) ?: launchChecked(geo, null)
            ?: return fail(s(te, "I couldn't find a maps app to show directions.", "దారి చూపించడానికి మ్యాప్స్ యాప్ కనిపించలేదు."))
        return checked(v, s(te, "Directions", "దారి"), te,
            s(te, "Opened directions to $dest. Check the place, then press Start.", "$dest కి దారి తెరిచాను. చూసుకుని Start నొక్కు."))
    }

    /** A launch result in words: [okText] only with evidence; otherwise LaunchRules' honest message. */
    private fun checked(v: LaunchRules.Verdict, label: String, te: Boolean, okText: String): ActionResult =
        if (LaunchRules.settled(v)) ok(okText, verified = v == LaunchRules.Verdict.CONFIRMED || v == LaunchRules.Verdict.LIKELY) else LaunchRules.message(v, label, te)

    private fun installed(pkg: String) = ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    /** Package of a music app you named: known id if installed, else an installed app with that name. */
    private suspend fun musicPackage(app: String?): String? {
        app ?: return null
        com.ultron.app.media.MediaRules.packageFor(app)?.takeIf { installed(it) }?.let { return it }
        val r = AppMatcher.resolve(app, withContext(Dispatchers.IO) { launcherApps() })
        return (r as? AppMatcher.Resolution.Found)?.pkg
    }

    private fun noAccessNote(te: Boolean) = s(te,
        " (To see and check songs I need \"Notification access\" for ULTRON: Alerts panel → Allow.)",
        " (పాటలు చూడటానికి ULTRON కి \"Notification access\" కావాలి.)")

    // ---------- media agent: Android media sessions (needs Notification access) ----------
    private fun nowPlaying(te: Boolean): ActionResult {
        val ss = mediaAgent.sessions() ?: return fail(s(te,
            "I can't see what's playing yet. Allow \"Notification access\" for ULTRON (Alerts panel → Allow), then ask again.",
            "ఏం ప్లే అవుతోందో చూడటానికి \"Notification access\" ఇవ్వాలి."))
        return ok(com.ultron.app.media.MediaRules.nowPlaying(ss, te))
    }

    /**
     * Play/pause/next/previous through the playing app's media session, checked afterwards (state or track changed).
     * Null = no session access or no session: the caller falls back to the plain media key.
     */
    private suspend fun mediaSession(op: MediaOp, te: Boolean): ActionResult? {
        val ss = mediaAgent.sessions() ?: return null
        val target = com.ultron.app.media.MediaRules.pick(ss) ?: return null
        val c = mediaAgent.controllerFor(target) ?: return null
        val tc = c.transportControls
        val R = com.ultron.app.media.MediaRules
        return when (op) {
            MediaOp.PAUSE -> {
                if (target.state != MState.PLAYING && target.state != MState.BUFFERING) return ok(s(te, "Nothing is playing right now.", "ఇప్పుడు ఏదీ ప్లే అవ్వడం లేదు."))
                tc.pause()
                if (mediaAgent.waitFor(target.pkg, 2500) { it.state == MState.PAUSED || it.state == MState.STOPPED } != null)
                    ok(s(te, "Paused ${R.describe(target)}.", "${R.describe(target)} ఆపాను."))
                else fail(s(te, "I asked ${target.app} to pause, but it's still playing.", "${target.app} ఇంకా ప్లే అవుతోంది."))
            }
            MediaOp.PLAY, MediaOp.PLAY_PAUSE -> {
                if (op == MediaOp.PLAY_PAUSE && target.state == MState.PLAYING) return mediaSession(MediaOp.PAUSE, te)
                if (target.state == MState.PLAYING) return ok(s(te, "Already playing ${R.describe(target)} in ${target.app}.", "${R.describe(target)} ఇప్పటికే ప్లే అవుతోంది."))
                tc.play()
                val now = mediaAgent.waitFor(target.pkg, 3000) { it.state == MState.PLAYING }
                if (now != null) ok(s(te, "Playing ${R.describe(now)} in ${now.app}.", "${now.app} లో ${R.describe(now)} ప్లే అవుతోంది."))
                else fail(s(te, "I asked ${target.app} to play, but it didn't start.", "${target.app} ప్లే అవ్వలేదు."))
            }
            MediaOp.NEXT, MediaOp.PREVIOUS -> {
                if (op == MediaOp.NEXT) tc.skipToNext() else tc.skipToPrevious()
                val now = mediaAgent.waitFor(target.pkg, 3000) { R.changed(target, it) }
                if (now != null) ok(s(te, "Now playing ${R.describe(now)}.", "ఇప్పుడు ${R.describe(now)}."))
                // "previous" often restarts the same song first: that's a real, observable result too.
                else if (op == MediaOp.PREVIOUS) ok(s(te, "Sent \"previous\" to ${target.app}. It may have restarted ${R.describe(target)}; say it again for the song before.", "\"previous\" పంపాను."), verified = false)
                else fail(s(te, "I asked ${target.app} to skip, but the song didn't change.", "పాట మారలేదు."))
            }
        }
    }

    /**
     * "Play my last paused song" / "open Spotify and play my last paused song".
     * 1) a paused session (in that app) → play it and check it plays; 2) open the app, wait for its session, play;
     * 3) send Android's Play media button (music apps resume their last track) and check; 4) say honestly it failed.
     */
    private suspend fun resume(app: String?, te: Boolean): ActionResult {
        val R = com.ultron.app.media.MediaRules
        val pkg = musicPackage(app)
        if (app != null && pkg == null) return fail(s(te, "$app isn't installed on this phone.", "$app ఈ ఫోన్‌లో లేదు."))
        val appName = app?.replaceFirstChar { it.uppercase() } ?: s(te, "your music app", "మ్యూజిక్ యాప్")
        var ss = mediaAgent.sessions()
        val access = ss != null
        com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.PHONE, "resume ${pkg ?: "any"}: session access ${if (access) "yes (${ss!!.size})" else "no"}")

        // 1) An existing session.
        R.pick(ss.orEmpty(), pkg)?.let { target ->
            if (target.state == MState.PLAYING) return ok(s(te, "${R.describe(target)} is already playing in ${target.app}.", "${R.describe(target)} ఇప్పటికే ప్లే అవుతోంది."))
            mediaAgent.controllerFor(target)?.transportControls?.play()
            mediaAgent.waitFor(target.pkg, 3500) { it.state == MState.PLAYING }?.let {
                return ok(s(te, "Resumed ${R.describe(it)} in ${it.app}.", "${it.app} లో ${R.describe(it)} మళ్ళీ ప్లే చేశాను."))
            }
        }
        // 2) Open the app so it creates its session (its last track), then play.
        if (pkg != null && (ss == null || ss.none { it.pkg == pkg })) {
            val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) launchChecked(intent, pkg)
            if (access) mediaAgent.waitFor(pkg, 5000) { true }?.let { found ->
                if (found.state != MState.PLAYING) mediaAgent.controllerFor(found)?.transportControls?.play()
                mediaAgent.waitFor(pkg, 3500) { it.state == MState.PLAYING }?.let {
                    return ok(s(te, "Opened ${it.app} and resumed ${R.describe(it)}.", "${it.app} తెరిచి ${R.describe(it)} ప్లే చేశాను."))
                }
            }
        }
        // 3) The standard Play button, like a headset: the last music app resumes its last track.
        val am = ctx.getSystemService(android.media.AudioManager::class.java)
        am?.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
        am?.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY))
        if (access) {
            mediaAgent.waitFor(pkg, 3500) { it.state == MState.PLAYING }?.let {
                return ok(s(te, "Resumed ${R.describe(it)} in ${it.app}.", "${it.app} లో ${R.describe(it)} ప్లే చేశాను."))
            }
        } else {
            delay(1500)
            if (am?.isMusicActive == true) return ok(s(te, "Music is playing again, but I can't see which song.", "మ్యూజిక్ మళ్ళీ ప్లే అవుతోంది.") + noAccessNote(te), verified = false)
        }
        // 4) Honest failure + what to do next.
        return fail(s(te,
            "I couldn't find a paused song to resume in $appName. Want something else? Say \"play\" and a song or artist${app?.let { " on $it" } ?: ""}.",
            "$appName లో ఆపిన పాట దొరకలేదు. వేరే పాట కావాలంటే \"play\" అని పాట పేరు చెప్పు.") + if (access) "" else noAccessNote(te))
    }

    /**
     * "Play Arijit Singh on Spotify": Android's standard play-from-search request (MEDIA_PLAY_FROM_SEARCH), then a
     * check that the app is really playing. If it doesn't start, ULTRON opens the app's own search instead.
     */
    private suspend fun playSearch(query: String, app: String?, te: Boolean): ActionResult {
        val R = com.ultron.app.media.MediaRules
        val pkg = musicPackage(app) ?: if (app == null) R.DEFAULT_ORDER.mapNotNull { R.packageFor(it) }.firstOrNull { installed(it) } else null
        if (app != null && pkg == null) return fail(s(te, "$app isn't installed on this phone.", "$app ఈ ఫోన్‌లో లేదు."))
        val i = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query).putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        pkg?.let { i.setPackage(it) }
        val before = mediaAgent.sessions()
        if (!start(i)) {
            return if (pkg != null) appSearch(R.KNOWN.entries.firstOrNull { it.value == pkg }?.key ?: (app ?: "music"), query, te)
            else fail(s(te, "No music app on this phone accepts \"play\" requests. Install Spotify or YouTube Music, or say \"search YouTube for $query\".", "పాటలు ప్లే చేసే యాప్ లేదు."))
        }
        if (before == null) {
            delay(3000)
            val am = ctx.getSystemService(android.media.AudioManager::class.java)
            return if (am?.isMusicActive == true) ok(s(te, "Something started playing for \"$query\", but I can't see which song.", "\"$query\" కోసం ఏదో ప్లే అవుతోంది.") + noAccessNote(te), verified = false)
            else fail(s(te, "I asked for \"$query\", but I can't confirm anything started.", "\"$query\" అడిగాను, కానీ ప్లే అయిందో చెప్పలేను.") + noAccessNote(te))
        }
        val now = mediaAgent.waitFor(pkg, 8000) { it.state == MState.PLAYING && (before.none { b -> b.pkg == it.pkg && b.title == it.title && b.state == MState.PLAYING }) }
        if (now != null) return ok(s(te, "Playing ${R.describe(now)} in ${now.app}.", "${now.app} లో ${R.describe(now)} ప్లే అవుతోంది."))
        // Recovery: open the app's search so you can pick.
        val key = R.KNOWN.entries.firstOrNull { it.value == pkg }?.key
        if (key == "spotify" || key == "youtube music") {
            val r = appSearch(key, query, te)
            if (r.success) return ActionResult(true, r.verified, s(te, "${key.replaceFirstChar { it.uppercase() }} didn't start playing by itself, so I opened its search for \"$query\". Tap a song.",
                "\"$query\" కోసం సెర్చ్ తెరిచాను. పాట నొక్కు."))
        }
        return fail(s(te, "I asked for \"$query\", but nothing started playing.", "\"$query\" అడిగాను, కానీ ఏదీ ప్లే అవ్వలేదు."))
    }

    /** Search inside an app with that app's own search screen. Results are the app's real results; ULTRON invents none. */
    private suspend fun appSearch(app: String, query: String, te: Boolean): ActionResult {
        val q = Uri.encode(query)
        val (pkg, intents) = when (app.lowercase()) {
            "youtube" -> "com.google.android.youtube" to listOf(
                Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra(SearchManager.QUERY, query),
                Intent(Intent.ACTION_VIEW, ("https://www.youtube.com/results?search_query=$q").toUri()).setPackage("com.google.android.youtube"))
            "spotify" -> "com.spotify.music" to listOf(Intent(Intent.ACTION_VIEW, ("spotify:search:$q").toUri()).setPackage("com.spotify.music"))
            "youtube music" -> "com.google.android.apps.youtube.music" to listOf(
                Intent(Intent.ACTION_VIEW, ("https://music.youtube.com/search?q=$q").toUri()).setPackage("com.google.android.apps.youtube.music"))
            "play store" -> "com.android.vending" to listOf(Intent(Intent.ACTION_VIEW, ("market://search?q=$q").toUri()).setPackage("com.android.vending"))
            else -> null to emptyList()
        }
        val label = app.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        if (pkg == null) return searchInsideApp(app, query, te)
        if (!installed(pkg)) {
            if (app == "youtube") {   // no YouTube app: the same results in the browser
                val v = launchChecked(Intent(Intent.ACTION_VIEW, ("https://www.youtube.com/results?search_query=$q").toUri()), null)
                    ?: return fail(s(te, "YouTube isn't installed and no browser opened.", "YouTube లేదు."))
                return checked(v, "YouTube", te, s(te, "YouTube isn't installed, so I opened YouTube search for \"$query\" in your browser.", "బ్రౌజర్‌లో YouTube సెర్చ్ తెరిచాను."))
            }
            return fail(s(te, "$label isn't installed on this phone.", "$label ఈ ఫోన్‌లో లేదు."))
        }
        for (i in intents) {
            val v = launchChecked(i, pkg) ?: continue
            val tapHint = if (ScreenReaderService.instance != null) s(te, " Say \"tap\" and a title to open one.", " ఒకటి తెరవడానికి \"tap\" అని పేరు చెప్పు.") else ""
            return checked(v, label, te, s(te, "Opened $label search for \"$query\".", "$label లో \"$query\" వెతికాను.") + tapHint)
        }
        return fail(s(te, "$label didn't accept a search request.", "$label సెర్చ్ అంగీకరించలేదు."))
    }

    /**
     * Universal search adapter for apps without a public search link (Flipkart, Zomato, Settings…), through the
     * Accessibility service you enabled: open the app (checked), make sure it is really in front, tap its search
     * control, type the query into the search field, press the keyboard's Search/Enter. Each step is checked;
     * it stops at the first one that fails and says which. Never in banking apps or password fields.
     */
    private suspend fun searchInsideApp(app: String, query: String, te: Boolean): ActionResult {
        val apps = withContext(Dispatchers.IO) { launcherApps() }
        val found = AppMatcher.resolve(app, apps) as? AppMatcher.Resolution.Found
            ?: return openApp(app, te)   // not installed / ambiguous: openApp gives the honest answer
        if (SafetyGate.isFinancePackage(found.pkg) || SafetyGate.isFinanceName(found.label)) return fail(blockedMessage(te))
        val svc = ScreenReaderService.instance
        if (svc == null || !prefs.phoneControl) {
            val opened = openPackage(found.label, found.pkg, te)
            if (!opened.success) return opened
            return ActionResult(true, opened.verified, s(te,
                "Opened ${found.label}. To search inside it for you, I need Voice phone control and \"ULTRON screen reader\" (Settings → Phone control). For now, type \"$query\" in its search.",
                "${found.label} తెరిచాను. లోపల వెతకడానికి Settings → Phone control ఆన్ చేయాలి."))
        }
        val intent = ctx.packageManager.getLaunchIntentForPackage(found.pkg) ?: launcherIntentFor(found.pkg)
            ?: return fail(s(te, "${found.label} can't be opened directly.", "${found.label} తెరవలేను."))
        val v = launchChecked(intent, found.pkg) ?: return fail(s(te, "Android didn't let me open ${found.label}.", "${found.label} తెరవలేకపోయాను."))
        if (v != LaunchRules.Verdict.CONFIRMED) {
            // Wait a little more for the app to come to the front before touching anything.
            val inFront = (1..8).any { delay(250); frontPackage() == found.pkg }
            if (!inFront) return LaunchRules.message(if (v == LaunchRules.Verdict.LIKELY) LaunchRules.Verdict.UNKNOWN else v, found.label, te)
        }
        delay(900)   // let its first screen settle
        val step = withContext(Dispatchers.Main) { svc.searchFlow(query, found.pkg) }
        phoneLog("in-app search ${found.pkg}: ${step.name}")
        return when (step) {
            ScreenReaderService.SearchStep.SUBMITTED -> ok(s(te, "Searched ${found.label} for \"$query\".", "${found.label} లో \"$query\" వెతికాను."))
            ScreenReaderService.SearchStep.TYPED -> ok(s(te, "Typed \"$query\" into ${found.label}'s search. Press the search key on the keyboard.", "\"$query\" టైప్ చేశాను. కీబోర్డ్‌లో సెర్చ్ నొక్కు."), verified = false)
            ScreenReaderService.SearchStep.NO_SEARCH -> fail(s(te, "I opened ${found.label}, but I couldn't find a search box on its screen. Search there yourself, or say \"what can I do here\".", "${found.label} లో సెర్చ్ బాక్స్ కనిపించలేదు."))
            ScreenReaderService.SearchStep.WRONG_APP -> fail(s(te, "${found.label} isn't in front any more, so I stopped before typing.", "${found.label} ముందు లేదు, టైప్ చేయలేదు."))
            ScreenReaderService.SearchStep.NOT_TYPED -> fail(s(te, "I found ${found.label}'s search, but it didn't accept the text.", "సెర్చ్ టెక్స్ట్ తీసుకోలేదు."))
        }
    }

    /** Map search ("petrol station near me"): your maps app searches around you; ULTRON never reads your location. */
    private suspend fun placeSearch(query: String, te: Boolean): ActionResult {
        val v = launchChecked(Intent(Intent.ACTION_VIEW, ("geo:0,0?q=" + Uri.encode(query)).toUri()), null)
            ?: return fail(s(te, "I couldn't find a maps app.", "మ్యాప్స్ యాప్ కనిపించలేదు."))
        return checked(v, s(te, "Maps", "మ్యాప్స్"), te, s(te,
            "Showing \"$query\" on the map. Your maps app finds the nearest ones; say \"directions to …\" when you've picked one.",
            "మ్యాప్‌లో \"$query\" చూపిస్తున్నాను."))
    }

    // ---------- your app memory (nicknames, music app) ----------
    private suspend fun setMusicApp(app: String, te: Boolean): ActionResult {
        val pkg = musicPackage(app) ?: return fail(s(te, "$app isn't installed, so I didn't change your music app.", "$app ఈ ఫోన్‌లో లేదు."))
        prefs.musicApp = app.lowercase()
        phoneLog("music app set: $pkg")
        return ok(s(te, "Okay: \"play …\" and \"resume\" will use ${app.replaceFirstChar { it.uppercase() }} when you don't name an app.", "సరే, పాటలకు $app వాడతాను."))
    }

    private fun setAlias(alias: String, app: String, te: Boolean): ActionResult {
        val m = AliasRules.add(aliases(), alias, app) ?: return fail(blockedMessage(te))
        prefs.appAliases = AliasRules.encode(m)
        return if (AliasRules.decode(prefs.appAliases)[alias.lowercase()] == app.lowercase())
            ok(s(te, "Got it: \"$alias\" means $app. Say \"remove nickname $alias\" to undo.", "సరే: \"$alias\" అంటే $app."))
        else fail(s(te, "I couldn't save that nickname.", "సేవ్ చేయలేకపోయాను."))
    }

    private fun removeAlias(alias: String, te: Boolean): ActionResult {
        val m = LinkedHashMap(aliases())
        if (m.remove(alias.lowercase()) == null) return ok(s(te, "You don't have a nickname \"$alias\".", "\"$alias\" అనే పేరు లేదు."))
        prefs.appAliases = AliasRules.encode(m)
        return ok(s(te, "Removed the nickname \"$alias\".", "\"$alias\" తీసేశాను."))
    }

    private fun listAliases(te: Boolean): ActionResult {
        val m = aliases()
        val music = prefs.musicApp.ifBlank { null }?.let { s(te, " Music app: $it.", " మ్యూజిక్ యాప్: $it.") } ?: ""
        return ok(if (m.isEmpty()) s(te, "You have no app nicknames yet. Say \"when I say gram, open Instagram\".", "ఇంకా పేర్లు లేవు.") + music
        else s(te, "Your nicknames: ", "నీ పేర్లు: ") + m.entries.joinToString(", ") { "${it.key} → ${it.value}" } + "." + music)
    }

    // ---------- torch ----------
    private suspend fun torch(on: Boolean, te: Boolean): ActionResult {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: return fail(s(te, "This phone has no flashlight I can use.", "ఈ ఫోన్‌లో నేను వాడగలిగే ఫ్లాష్‌లైట్ లేదు."))
        val done = CompletableDeferred<Boolean>()
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == id && enabled == on) done.complete(true)
            }
            override fun onTorchModeUnavailable(cameraId: String) {
                if (cameraId == id) done.complete(false)
            }
        }
        cm.registerTorchCallback(cb, Handler(Looper.getMainLooper()))
        try {
            cm.setTorchMode(id, on)
            val verified = withTimeoutOrNull(1500) { done.await() }
            return when (verified) {
                true -> ok(s(te, if (on) "Flashlight is on." else "Flashlight is off.", if (on) "టార్చ్ ఆన్ అయింది." else "టార్చ్ ఆఫ్ అయింది."))
                false -> fail(s(te, "The flashlight is busy (maybe the camera is open).", "టార్చ్ ఇప్పుడు అందుబాటులో లేదు (కెమెరా వాడుతున్నారేమో)."))
                null -> ActionResult(true, false, s(te, "I switched the flashlight, but couldn't confirm it.", "టార్చ్ మార్చాను, కానీ నిర్ధారించలేకపోయాను."))
            }
        } finally {
            cm.unregisterTorchCallback(cb)
        }
    }

    // ---------- volume ----------
    private fun volume(c: Command.Volume, te: Boolean): ActionResult {
        val am = ctx.getSystemService(AudioManager::class.java)
        if (am.isVolumeFixed) return fail(s(te, "This phone doesn't let apps change the volume.", "ఈ ఫోన్‌లో యాప్‌లు వాల్యూమ్ మార్చలేవు."))
        val st = AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(st)
        val before = am.getStreamVolume(st)
        when (c.op) {
            VolumeOp.UP -> am.adjustStreamVolume(st, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            VolumeOp.DOWN -> am.adjustStreamVolume(st, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            VolumeOp.MUTE -> am.adjustStreamVolume(st, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            VolumeOp.UNMUTE -> am.adjustStreamVolume(st, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            VolumeOp.MAX -> am.setStreamVolume(st, max, AudioManager.FLAG_SHOW_UI)
            VolumeOp.SET -> am.setStreamVolume(st, ((c.percent ?: 50) * max / 100.0).roundToInt(), AudioManager.FLAG_SHOW_UI)
        }
        val after = am.getStreamVolume(st)
        val muted = am.isStreamMute(st)
        val pct = (after * 100.0 / max).roundToInt()
        return when {
            c.op == VolumeOp.MUTE -> if (muted || after == 0) ok(s(te, "Media is muted.", "మీడియా మ్యూట్ అయింది.")) else fail(s(te, "I couldn't mute it.", "మ్యూట్ చేయలేకపోయాను."))
            c.op == VolumeOp.UP && after == before && before == max -> ok(s(te, "Volume is already at maximum.", "వాల్యూమ్ ఇప్పటికే గరిష్టంగా ఉంది."))
            c.op == VolumeOp.DOWN && after == before && before == 0 -> ok(s(te, "Volume is already at zero.", "వాల్యూమ్ ఇప్పటికే సున్నా."))
            (c.op == VolumeOp.UP || c.op == VolumeOp.DOWN) && after == before ->
                fail(s(te, "The volume didn't change (Do Not Disturb or a system limit may block it).", "వాల్యూమ్ మారలేదు."))
            else -> ok(s(te, "Media volume is now $pct%.", "మీడియా వాల్యూమ్ ఇప్పుడు $pct%."))
        }
    }

    // ---------- alarm & timer ----------
    fun timeText(h: Int, m: Int): String {
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
    }

    private suspend fun alarm(c: Command.Alarm, te: Boolean): ActionResult {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, c.hour).putExtra(AlarmClock.EXTRA_MINUTES, c.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        c.label?.let { i.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        val time = timeText(c.hour, c.minute)
        if (!start(i)) return fail(s(te, "I couldn't find a Clock app that accepts alarms.", "అలారం పెట్టే క్లాక్ యాప్ కనిపించలేదు."))
        // Verify: Android reports the next alarm. If it matches, the alarm really exists.
        repeat(6) {
            delay(500)
            val next = ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime
            if (next != null) {
                val cal = Calendar.getInstance().apply { timeInMillis = next }
                if (cal.get(Calendar.HOUR_OF_DAY) == c.hour && cal.get(Calendar.MINUTE) == c.minute) {
                    return ok(s(te, "Alarm set for $time. I checked: it's saved in your Clock.", "$time కి అలారం పెట్టాను. క్లాక్‌లో ఉందని చూశాను."))
                }
            }
        }
        return ActionResult(true, false, s(te,
            "I asked the Clock app to set an alarm for $time, but I couldn't confirm it. Please check the Clock app.",
            "$time కి అలారం పెట్టమని క్లాక్ యాప్‌ని అడిగాను, కానీ నిర్ధారించలేకపోయాను. క్లాక్ యాప్‌లో చూడు."))
    }

    private fun timer(sec: Int, te: Boolean): ActionResult {
        val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, sec).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        val text = when {
            sec >= 3600 -> "${sec / 3600} h ${(sec % 3600) / 60} min"
            sec >= 60 -> "${sec / 60} min${if (sec % 60 > 0) " ${sec % 60} s" else ""}"
            else -> "$sec s"
        }
        return if (start(i)) ActionResult(true, false, s(te,
            "I asked the Clock app to start a $text timer. Android doesn't let me check timers, so glance at the Clock app.",
            "$text టైమర్ పెట్టమని క్లాక్ యాప్‌ని అడిగాను. టైమర్‌ని నేను చెక్ చేయలేను, క్లాక్ యాప్‌లో చూడు."))
        else fail(s(te, "I couldn't find a Clock app that accepts timers.", "టైమర్ పెట్టే క్లాక్ యాప్ కనిపించలేదు."))
    }

    // ---------- settings ----------
    private suspend fun settings(p: SettingsPage, te: Boolean): ActionResult {
        val action = when (p) {
            SettingsPage.WIFI -> if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            SettingsPage.MOBILE_DATA -> if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_DATA_ROAMING_SETTINGS
            SettingsPage.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsPage.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            SettingsPage.SOUND -> Settings.ACTION_SOUND_SETTINGS
            SettingsPage.BATTERY -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            SettingsPage.APPS -> Settings.ACTION_APPLICATION_SETTINGS
            SettingsPage.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            SettingsPage.NOTIFICATIONS -> Settings.ACTION_SETTINGS
            SettingsPage.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            SettingsPage.MAIN -> Settings.ACTION_SETTINGS
            SettingsPage.ULTRON -> Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        }
        if (p == SettingsPage.ULTRON) {
            return if (start(Intent(action, ("package:" + ctx.packageName).toUri()))) ok(s(te, "Opened ULTRON's app info. Permissions are under \"Permissions\".", "ULTRON యాప్ ఇన్ఫో తెరిచాను."))
            else fail(s(te, "I couldn't open ULTRON's app info.", "ULTRON యాప్ ఇన్ఫో తెరవలేకపోయాను."))
        }
        val v = launchChecked(Intent(action), null) ?: launchChecked(Intent(Settings.ACTION_SETTINGS), null)
            ?: return fail(s(te, "I couldn't open Settings.", "సెట్టింగ్స్ తెరవలేకపోయాను."))
        if (v == LaunchRules.Verdict.BLOCKED || v == LaunchRules.Verdict.UNKNOWN) return LaunchRules.message(v, s(te, "${p.label} settings", "${p.label} సెట్టింగ్స్"), te)
        val toggleNote = when (p) {
            SettingsPage.WIFI, SettingsPage.BLUETOOTH, SettingsPage.MOBILE_DATA, SettingsPage.AIRPLANE, SettingsPage.LOCATION ->
                s(te, " Android doesn't let apps switch this themselves, so tap the switch there.", " దీన్ని యాప్‌లు స్వయంగా మార్చలేవు, అక్కడ స్విచ్ నొక్కు.")
            else -> ""
        }
        return ok(s(te, "Opened ${p.label} settings.", "${p.label} సెట్టింగ్స్ తెరిచాను.") + toggleNote)
    }

    // ---------- device status ----------
    private fun status(k: StatusKind, te: Boolean): ActionResult {
        val fs = StatFs(Environment.getDataDirectory().path)
        val free = fs.availableBytes / 1_000_000_000.0
        val total = fs.totalBytes / 1_000_000_000.0
        val storage = s(te, "%.1f GB free of %.0f GB".format(free, total), "%.0f GBలో %.1f GB ఖాళీ".format(total, free))
        val android = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}"
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val battery = s(te, "battery ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (bm.isCharging) ", charging" else ""}",
            "బ్యాటరీ ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%")
        return ok(when (k) {
            StatusKind.STORAGE -> s(te, "Storage: $storage.", "స్టోరేజ్: $storage.")
            StatusKind.ANDROID -> s(te, "This is $android.", "ఇది $android.")
            StatusKind.BATTERY -> battery.replaceFirstChar { it.uppercase() } + "."
            StatusKind.ALL -> "$android. ${storage.replaceFirstChar { it.uppercase() }}, $battery."
        })
    }

    // ---------- search & calendar ----------
    private fun search(q: String, te: Boolean): ActionResult {
        val opened = start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)) ||
            start(Intent(Intent.ACTION_VIEW, ("https://www.google.com/search?q=" + Uri.encode(q)).toUri()))
        return if (opened) ok(s(te, "Searching for \"$q\". Your search app sends this query to the web.", "\"$q\" కోసం వెతుకుతున్నాను."))
        else fail(s(te, "I couldn't find a browser or search app.", "బ్రౌజర్ కనిపించలేదు."))
    }

    private fun calendarAdd(title: String, te: Boolean): ActionResult {
        val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
        if (title.isNotBlank()) i.putExtra(CalendarContract.Events.TITLE, title)
        return if (start(i)) ActionResult(true, false, s(te,
            "Opened your calendar with a new event${if (title.isNotBlank()) " \"$title\"" else ""}. Pick the time and tap Save. Nothing is saved until you do.",
            "క్యాలెండర్‌లో కొత్త ఈవెంట్ తెరిచాను. సమయం ఎంచుకుని Save నొక్కు."))
        else fail(s(te, "I couldn't find a calendar app.", "క్యాలెండర్ యాప్ కనిపించలేదు."))
    }

    private fun calendarOpen(te: Boolean): ActionResult {
        val uri = ("content://com.android.calendar/time/${System.currentTimeMillis()}").toUri()
        return if (start(Intent(Intent.ACTION_VIEW, uri))) ok(s(te, "Opened your calendar.", "క్యాలెండర్ తెరిచాను."))
        else fail(s(te, "I couldn't find a calendar app.", "క్యాలెండర్ యాప్ కనిపించలేదు."))
    }

    // ---------- clipboard & share ----------
    private fun copy(text: String?, te: Boolean): ActionResult {
        if (text.isNullOrBlank()) return fail(s(te, "There's no answer to copy yet.", "కాపీ చేయడానికి ఇంకా జవాబు లేదు."))
        val cb = ctx.getSystemService(ClipboardManager::class.java)
        cb.setPrimaryClip(ClipData.newPlainText("ULTRON", text))
        val back = cb.primaryClip?.getItemAt(0)?.text?.toString()
        return if (back == text) ok(s(te, "Copied my last answer.", "నా చివరి జవాబు కాపీ చేశాను."))
        else ActionResult(true, false, s(te, "I copied it, but couldn't read it back to check.", "కాపీ చేశాను, కానీ చెక్ చేయలేకపోయాను."))
    }

    private fun readClipboard(te: Boolean): ActionResult {
        val cb = ctx.getSystemService(ClipboardManager::class.java)
        val clip = cb.primaryClip ?: return ok(s(te, "Your clipboard is empty.", "క్లిప్‌బోర్డ్ ఖాళీగా ఉంది."))
        val sensitive = clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        val text = clip.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
        if (sensitive || SafetyGate.isSensitiveText(text)) {
            return ok(s(te, "Your clipboard has something private (like a code or password), so I won't read it out.",
                "క్లిప్‌బోర్డ్‌లో ప్రైవేట్ విషయం ఉంది, అందుకే చదవను."))
        }
        if (text.isBlank()) return ok(s(te, "Your clipboard has no text.", "క్లిప్‌బోర్డ్‌లో టెక్స్ట్ లేదు."))
        return ok(s(te, "Your clipboard says: ", "క్లిప్‌బోర్డ్‌లో ఉంది: ") + text.take(200))
    }

    private fun share(text: String?, te: Boolean): ActionResult {
        if (text.isNullOrBlank()) return fail(s(te, "There's no answer to share yet.", "షేర్ చేయడానికి ఇంకా జవాబు లేదు."))
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        return if (start(Intent.createChooser(send, "Share ULTRON's answer"))) {
            ActionResult(true, false, s(te, "Opened the share menu. You choose where it goes.", "షేర్ మెనూ తెరిచాను. ఎక్కడికి పంపాలో నువ్వే ఎంచుకో."))
        } else fail(s(te, "I couldn't open the share menu.", "షేర్ మెనూ తెరవలేకపోయాను."))
    }

    // ---------- screen awareness (M9) ----------
    private suspend fun readScreen(full: Boolean, te: Boolean): ActionResult {
        if (!ScreenReaderService.enabled.value) return fail(s(te,
            "Screen reading is off. In Settings → Screen awareness, open Accessibility and turn on \"ULTRON screen reader\". It reads only when you press its shortcut.",
            "స్క్రీన్ చదవడం ఆఫ్‌లో ఉంది. Settings → Screen awareness లో ఆన్ చేయి."))
        var snap = ScreenReaderService.snapshot.value
        // You asked by voice and Phone control is ON: read the app in front now (used in chains like "open X then read the screen").
        if (prefs.phoneControl) ScreenReaderService.instance?.let { svc -> withContext(Dispatchers.Main) { svc.readNow() } }?.let { snap = it }
        if (!ScreenRules.fresh(snap, System.currentTimeMillis())) return fail(s(te,
            "Open the app you want me to read, then press the accessibility shortcut. Or, with Phone control on, say \"open <app> then read the screen\". I only read when you ask.",
            "చదవాల్సిన యాప్ తెరిచి, యాక్సెసిబిలిటీ షార్ట్‌కట్ నొక్కు."))
        return ok(ScreenRules.describe(snap!!, te, full))   // never sent to Cloud AI (D7)
    }

    // ---------- memory (M6): verified by reading the file back ----------
    private fun remember(text: String, te: Boolean): ActionResult {
        val item = memory.add(text) ?: return fail(s(te, "I couldn't save that.", "అది సేవ్ చేయలేకపోయాను."))
        val said = MemoryRules.toYou(item.text)
        return ok(s(te, "Got it. I'll remember: $said. It stays on this phone.", "సరే, గుర్తుంచుకుంటాను: ${item.text}."))
    }

    private fun listMemories(te: Boolean): ActionResult {
        val all = memory.all()
        if (all.isEmpty()) return ok(s(te, "I don't have any memories yet. Say \"remember that…\" to add one.", "ఇంకా నాకు ఏమీ గుర్తు లేదు."))
        val last = all.takeLast(5).reversed().joinToString("; ") { MemoryRules.toYou(it.text) }
        return ok(s(te, "I remember ${all.size} thing${if (all.size == 1) "" else "s"}. Latest: $last. See them all in Settings → Memory.",
            "నాకు ${all.size} విషయాలు గుర్తున్నాయి: $last."))
    }

    private fun forget(about: String, te: Boolean): ActionResult {
        val hits = MemoryRules.search(about, memory.all())
        if (hits.isEmpty()) return ok(s(te, "I don't have any memory about \"$about\".", "\"$about\" గురించి నాకు ఏమీ గుర్తు లేదు."))
        val n = memory.delete(hits.map { it.id }.toSet())
        return if (n == hits.size) ok(s(te, "Deleted $n memor${if (n == 1) "y" else "ies"} about \"$about\".", "$n జ్ఞాపకాలు తొలగించాను."))
        else fail(s(te, "I could only delete $n of ${hits.size}.", "$n మాత్రమే తొలగించగలిగాను."))
    }

    private fun forgetAll(te: Boolean): ActionResult =
        if (memory.clear()) ok(s(te, "All my memories are deleted.", "నా జ్ఞాపకాలన్నీ తొలగించాను."))
        else fail(s(te, "I couldn't delete my memories.", "జ్ఞాపకాలు తొలగించలేకపోయాను."))

    // ---------- calls & messages (M8): you always press Call / Send yourself ----------
    fun hasContactsPermission() = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** A typed number, or up to 3 contact matches (different numbers). Needs Contacts permission for names. */
    suspend fun findContacts(who: String): List<Contact> = withContext(Dispatchers.IO) {
        val digits = who.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= 3) return@withContext listOf(Contact(digits, digits))
        if (!hasContactsPermission()) return@withContext emptyList()
        val names = (listOf(who) + (FAMILY[who.trim()] ?: emptyList())).distinct()
        for (n in names) {
            val found = mutableListOf<Contact>()
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$n%"), null,
            )?.use { cur -> while (cur.moveToNext() && found.size < 50) found += Contact(cur.getString(0) ?: "", cur.getString(1) ?: "") }
            val best = ContactRules.pick(n, found)
            if (best.isNotEmpty()) return@withContext best
        }
        emptyList()
    }

    /**
     * Places the call you confirmed (Android "phone calls" permission). Checked: the phone must switch to call audio
     * within a few seconds; otherwise ULTRON says it couldn't confirm. Without the permission: the dialer, you press Call.
     */
    private suspend fun call(c: Contact?, te: Boolean): ActionResult {
        c ?: return fail(s(te, "I couldn't find that contact.", "ఆ కాంటాక్ట్ కనిపించలేదు."))
        if (ctx.checkSelfPermission(android.Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return dial(c, te)
        val am = ctx.getSystemService(android.media.AudioManager::class.java)
        if (!start(Intent(Intent.ACTION_CALL, ("tel:" + Uri.encode(c.number)).toUri()))) {
            phoneLog("call: Android refused ACTION_CALL, dialer fallback")
            return dial(c, te)
        }
        val until = System.currentTimeMillis() + 6000
        while (System.currentTimeMillis() < until) {
            delay(300)
            if (am?.mode == android.media.AudioManager.MODE_IN_CALL || am?.mode == android.media.AudioManager.MODE_IN_COMMUNICATION) {
                phoneLog("call: in call")
                return ok(s(te, "Calling ${c.name} (${c.number}).", "${c.name} కి కాల్ చేస్తున్నాను."))
            }
        }
        phoneLog("call: no in-call state seen")
        return ActionResult(true, false, s(te, "I asked Android to call ${c.name} (${c.number}), but I couldn't confirm the call started. Check the screen.",
            "${c.name} కి కాల్ చేయమని Android ని అడిగాను, కానీ నిర్ధారించలేకపోయాను."))
    }

    private fun dial(c: Contact?, te: Boolean): ActionResult {
        c ?: return fail(s(te, "I couldn't find that contact.", "ఆ కాంటాక్ట్ కనిపించలేదు."))
        return if (start(Intent(Intent.ACTION_DIAL, ("tel:" + Uri.encode(c.number)).toUri()))) {
            ActionResult(true, false, s(te, "Opened the dialer with ${c.name}'s number (${c.number}). Press Call: ULTRON doesn't have Android's phone-call permission, so it can't place the call itself.",
                "${c.name} నంబర్‌తో డయలర్ తెరిచాను. కాల్ చేయడానికి కాల్ బటన్ నొక్కు."))
        } else fail(s(te, "I couldn't open the dialer.", "డయలర్ తెరవలేకపోయాను."))
    }

    private fun whatsapp(c: Contact?, text: String, te: Boolean): ActionResult {
        c ?: return fail(s(te, "I couldn't find that contact.", "ఆ కాంటాక్ట్ కనిపించలేదు."))
        if (SafetyGate.isSensitiveText(text)) return fail(blockedMessage(te))
        val uri = ("https://wa.me/" + ContactRules.whatsappNumber(c.number) + "?text=" + Uri.encode(text)).toUri()
        val opened = start(Intent(Intent.ACTION_VIEW, uri).setPackage("com.whatsapp")) ||
            start(Intent(Intent.ACTION_VIEW, uri).setPackage("com.whatsapp.w4b"))
        return if (opened) ActionResult(true, false, s(te, "Opened WhatsApp with the text ready for ${c.name}. Press Send to send it. I never send by myself.",
            "${c.name} కి వాట్సాప్ మెసేజ్ సిద్ధం చేశాను. పంపడానికి Send నొక్కు."))
        else fail(s(te, "WhatsApp isn't installed, so nothing was sent.", "వాట్సాప్ లేదు, ఏమీ పంపలేదు."))
    }

    private fun sms(c: Contact?, text: String, te: Boolean): ActionResult {
        c ?: return fail(s(te, "I couldn't find that contact.", "ఆ కాంటాక్ట్ కనిపించలేదు."))
        if (SafetyGate.isSensitiveText(text)) return fail(blockedMessage(te))
        val i = Intent(Intent.ACTION_SENDTO, ("smsto:" + Uri.encode(c.number)).toUri()).putExtra("sms_body", text)
        return if (start(i)) ActionResult(true, false, s(te, "Opened your messages with the text ready for ${c.name}. Press Send to send it. I never send by myself.",
            "${c.name} కి మెసేజ్ సిద్ధం చేశాను. పంపడానికి Send నొక్కు."))
        else fail(s(te, "I couldn't find a messaging app.", "మెసేజ్ యాప్ కనిపించలేదు."))
    }

    companion object {
        /** Apps ULTRON opened (verified), newest last: "switch back" uses it. In memory only. */
        private val HISTORY = ArrayDeque<Pair<String, String>>()

        /** Family words people say in Telugu/English → names often saved in contacts. */
        val FAMILY = mapOf(
            "అమ్మ" to listOf("amma", "mom", "mummy", "mother"), "amma" to listOf("mom", "mummy", "mother"),
            "నాన్న" to listOf("nanna", "dad", "daddy", "father"), "nanna" to listOf("dad", "daddy", "father"),
            "అన్న" to listOf("anna", "brother"), "అక్క" to listOf("akka", "sister"), "తమ్ముడు" to listOf("tammudu"), "చెల్లి" to listOf("chelli"),
            "mom" to listOf("amma", "mummy", "mother"), "dad" to listOf("nanna", "daddy", "father"),
        )
    }
}
