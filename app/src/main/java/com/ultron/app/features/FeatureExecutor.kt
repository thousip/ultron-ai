package com.ultron.app.features

import android.content.Context
import com.ultron.app.actions.ActionResult
import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import com.ultron.app.actions.NavOp
import com.ultron.app.core.Prefs
import com.ultron.app.screen.AutomationRules
import com.ultron.app.screen.ScreenReaderService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs the newer feature commands. Like [com.ultron.app.actions.ActionExecutor] it never claims more than it checked:
 * [ActionResult.verified] is true only when ULTRON read the result back.
 */
class FeatureExecutor(private val ctx: Context) {
    private val prefs = Prefs(ctx)
    val routines = RoutineStore(ctx)

    private fun s(te: Boolean, en: String, tel: String) = if (te) tel else en
    private fun ok(msg: String, verified: Boolean = true) = ActionResult(true, verified, msg)
    private fun fail(msg: String) = ActionResult(false, false, msg)

    suspend fun run(c: Command, te: Boolean): ActionResult = when (c) {
        is Command.Nav -> control(te) { svc -> nav(svc, c.op, te) }
        is Command.Tap -> control(te) { svc -> tap(svc, c.label, te) }
        is Command.TypeText -> control(te) { svc ->
            val err = withContext(Dispatchers.Main) { svc.type(c.text) }
            if (err == null) ok(s(te, "Typed it. Check it, then YOU press Send if you want.", "టైప్ చేశాను. చూసుకుని నువ్వే Send నొక్కు."))
            else fail(s(te, "I couldn't type: $err.", "టైప్ చేయలేకపోయాను: $err."))
        }
        Command.ScreenActions -> control(te) { svc ->
            val l = AutomationRules.actionList(withContext(Dispatchers.Main) { svc.items() })
            if (l.isEmpty()) fail(s(te, "I don't see any buttons I can name on this screen.", "ఈ స్క్రీన్‌పై బటన్లు కనిపించలేదు."))
            else ok(s(te, "You can tap: ${l.joinToString(", ")}. Say \"tap\" and the name.", "నొక్కగలిగేవి: ${l.joinToString(", ")}."))
        }
        is Command.RoutineSave -> {
            val parsed = CommandRouter.parse(c.steps)
            if (parsed == null) fail(s(te, "I didn't understand those steps, so I didn't save the routine. Use commands joined with \"then\".", "ఆ స్టెప్స్ అర్థం కాలేదు."))
            else if (routines.save(c.name, c.steps)) ok(s(te, "Saved routine \"${c.name}\". Say \"run ${c.name} routine\".", "\"${c.name}\" రొటీన్ సేవ్ చేశాను."))
            else fail(s(te, "Couldn't save the routine.", "రొటీన్ సేవ్ కాలేదు."))
        }
        Command.RoutineList -> routines.all().let { m ->
            if (m.isEmpty()) ok(s(te, "You have no routines yet. Example: \"save routine morning: open news then scroll down\".", "ఇంకా రొటీన్లు లేవు."))
            else ok(s(te, "Your routines: ${m.keys.joinToString(", ")}.", "నీ రొటీన్లు: ${m.keys.joinToString(", ")}."))
        }
        is Command.RoutineDelete ->
            if (routines.get(c.name) == null) fail(s(te, "There's no routine called \"${c.name}\".", "\"${c.name}\" అనే రొటీన్ లేదు."))
            else if (routines.delete(c.name)) ok(s(te, "Deleted the routine \"${c.name}\".", "రొటీన్ తొలగించాను."))
            else fail(s(te, "Couldn't delete it.", "తొలగించలేకపోయాను."))
        // ----- Features 04/13: notifications and messages (only those YOU allowed ULTRON to see) -----
        is Command.ReadNotifications -> notifs(te) { items ->
            ok(NotifRules.summary(items, System.currentTimeMillis(), c.importantOnly, te))
        }
        is Command.ReadMessages -> notifs(te) { items -> ok(NotifRules.messages(items, c.from, te)) }
        is Command.NotifFilter -> {
            val set = prefs.hiddenNotifApps.toMutableSet().apply { if (c.hide) add(c.app) else removeAll { it.equals(c.app, true) } }
            prefs.hiddenNotifApps = set
            ok(if (c.hide) s(te, "Okay, I'll leave out notifications from ${c.app} when I read them.", "${c.app} నోటిఫికేషన్లు చదవను.")
            else s(te, "Okay, I'll include ${c.app} again.", "${c.app} మళ్ళీ చదువుతాను."))
        }
        // ----- Feature 05: secretary -----
        is Command.ReminderAdd -> addReminder(c, te)
        Command.ReminderList -> {
            val now = System.currentTimeMillis()
            val l = secretary.reminders().filter { !it.done && it.at > now }.sortedBy { it.at }
            if (l.isEmpty()) ok(s(te, "You have no upcoming reminders.", "రాబోయే రిమైండర్లు లేవు."))
            else ok(s(te, "Upcoming reminders: ", "రిమైండర్లు: ") + l.take(6).joinToString(". ") { "${it.text}, ${SecretaryRules.whenText(ldt(it.at), ldt(now))}" } + ".")
        }
        is Command.ListAdd -> {
            val cur = secretary.list(c.list)
            if (cur.any { it.equals(c.item, true) }) ok(s(te, "\"${c.item}\" is already on your ${c.list} list.", "\"${c.item}\" ఇప్పటికే ఉంది."))
            else if (secretary.setList(c.list, cur + c.item)) ok(s(te, "Added \"${c.item}\" to your ${c.list} list (${cur.size + 1} items).", "\"${c.item}\" ${c.list} లిస్ట్‌లో చేర్చాను."))
            else fail(s(te, "Couldn't save the list.", "లిస్ట్ సేవ్ కాలేదు."))
        }
        is Command.ListShow -> {
            val l = secretary.list(c.list)
            if (l.isEmpty()) ok(s(te, "Your ${c.list} list is empty." + secretary.lists().takeIf { it.isNotEmpty() }?.let { " Your lists: ${it.joinToString(", ")}." }.orEmpty(), "${c.list} లిస్ట్ ఖాళీగా ఉంది."))
            else ok(s(te, "Your ${c.list} list: ${l.joinToString(", ")}.", "${c.list} లిస్ట్: ${l.joinToString(", ")}."))
        }
        is Command.ListRemove -> {
            val cur = secretary.list(c.list)
            val hit = cur.firstOrNull { it.equals(c.item, true) } ?: cur.firstOrNull { it.contains(c.item, true) }
            if (hit == null) fail(s(te, "I couldn't find \"${c.item}\" on your ${c.list} list.", "\"${c.item}\" లిస్ట్‌లో లేదు."))
            else if (secretary.setList(c.list, cur - hit)) ok(s(te, "Done: removed \"$hit\". ${cur.size - 1} left.", "\"$hit\" తీసేశాను."))
            else fail(s(te, "Couldn't update the list.", "లిస్ట్ మార్చలేకపోయాను."))
        }
        is Command.ListClear -> if (secretary.setList(c.list, emptyList())) ok(s(te, "Cleared your ${c.list} list.", "${c.list} లిస్ట్ ఖాళీ చేశాను."))
            else fail(s(te, "Couldn't clear it.", "ఖాళీ చేయలేకపోయాను."))
        Command.PlanDay -> {
            val now = System.currentTimeMillis()
            val rem = secretary.reminders().filter { !it.done }.map { it.text to ldt(it.at) }
            ok(SecretaryRules.plan(rem, secretary.list("to-do"), nextAlarm(), ldt(now), te))
        }
        else -> fail(s(te, "I can't do that yet.", "అది ఇంకా చేయలేను."))
    }

    val secretary = SecretaryStore(ctx)

    private fun ldt(ms: Long): java.time.LocalDateTime = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), java.time.ZoneId.systemDefault())

    private fun nextAlarm(): String? = ctx.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.triggerTime?.let {
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it))
    }

    private fun addReminder(c: Command.ReminderAdd, te: Boolean): ActionResult {
        val now = java.time.LocalDateTime.now()
        val at = SecretaryRules.resolve(c.inMinutes, c.hour, c.minute, c.dayOffset, now)
            ?: return fail(s(te, "I didn't get a valid time for that reminder.", "రిమైండర్ సమయం అర్థం కాలేదు."))
        val ms = at.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val r = SecretaryRules.Reminder(System.currentTimeMillis(), c.text, ms)
        if (!secretary.addReminder(r)) return fail(s(te, "Couldn't save the reminder.", "రిమైండర్ సేవ్ కాలేదు."))
        val scheduled = Reminders.schedule(ctx, r)
        val w = SecretaryRules.whenText(at, now)
        val canShow = ctx.getSystemService(android.app.NotificationManager::class.java)?.areNotificationsEnabled() == true
        if (scheduled && !canShow) return fail(s(te,
            "I saved the reminder for $w, but notifications for ULTRON are turned off, so you wouldn't see it. Allow them in App info → Notifications.",
            "రిమైండర్ సేవ్ చేశాను కానీ ULTRON నోటిఫికేషన్లు ఆఫ్‌లో ఉన్నాయి."))
        return if (scheduled) ok(s(te, "Okay, I'll remind you to ${c.text} $w. (Android may deliver it a few minutes late in battery saver.)",
            "సరే, $w ${c.text} అని గుర్తు చేస్తాను."))
        else fail(s(te, "I saved it but Android didn't accept the reminder alarm.", "సేవ్ చేశాను కానీ Android అలారం అంగీకరించలేదు."))
    }

    private fun notifs(te: Boolean, block: (List<com.ultron.app.panels.NotifItem>) -> ActionResult): ActionResult {
        if (!com.ultron.app.panels.NotifListener.connected.value) return fail(s(te,
            "I can't see notifications yet. Allow \"Notification access\" for ULTRON (Alerts panel → Allow).",
            "నోటిఫికేషన్ యాక్సెస్ ఇవ్వాలి."))
        return block(NotifRules.visible(com.ultron.app.panels.NotifListener.items.value, prefs.hiddenNotifApps))
    }

    /** Phone control needs: your "Voice phone control" switch ON + the Accessibility service enabled + not a banking app. */
    private suspend fun control(te: Boolean, block: suspend (ScreenReaderService) -> ActionResult): ActionResult {
        if (!prefs.phoneControl) return fail(s(te,
            "Voice phone control is off. Turn it on in Settings → Phone control.", "వాయిస్ ఫోన్ కంట్రోల్ ఆఫ్‌లో ఉంది. Settings → Phone control లో ఆన్ చేయి."))
        val svc = ScreenReaderService.instance ?: return fail(s(te,
            "Phone control needs \"ULTRON screen reader\" turned on in Android Accessibility (Settings → Phone control).",
            "Accessibility లో \"ULTRON screen reader\" ఆన్ చేయాలి."))
        val (pkg, label) = withContext(Dispatchers.Main) { svc.foreground() }
        if (AutomationRules.blockedApp(pkg, label)) return fail(s(te,
            "That's a banking or payment app. I never control those.", "అది బ్యాంకింగ్/పేమెంట్ యాప్. వాటిని నేను కంట్రోల్ చేయను."))
        return block(svc)
    }

    private suspend fun nav(svc: ScreenReaderService, op: NavOp, te: Boolean): ActionResult {
        val done = withContext(Dispatchers.Main) { svc.global(op) }
        return if (done) ok(s(te, "${op.label}: done.", "${op.label}: చేశాను."), verified = false)
        else fail(when (op) {
            NavOp.SCROLL_DOWN, NavOp.SCROLL_UP -> s(te, "There's nothing to scroll on this screen.", "ఈ స్క్రీన్‌లో స్క్రోల్ చేయడానికి ఏమీ లేదు.")
            else -> s(te, "Android didn't allow \"${op.label}\" right now.", "\"${op.label}\" ఇప్పుడు కుదరలేదు.")
        })
    }

    private suspend fun tap(svc: ScreenReaderService, said: String, te: Boolean): ActionResult {
        val hit = withContext(Dispatchers.Main) { svc.tap(said) }
        return if (hit != null) ok(s(te, "Tapped \"$hit\".", "\"$hit\" నొక్కాను."), verified = false)
        else fail(s(te, "I couldn't find \"$said\" to tap on this screen. Say \"what can I do here\" to hear the options.",
            "\"$said\" ఈ స్క్రీన్‌పై కనిపించలేదు."))
    }
}
