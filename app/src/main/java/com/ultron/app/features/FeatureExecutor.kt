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
        is Command.ReadMessages -> notifs(te) { items ->
            if (c.from == null) ok(NotifRules.messages(items, null, te))
            else NotifRules.latestMessage(items, c.from)?.let { m -> lastRead = m; ok(com.ultron.app.notify.AnnounceRules.readOut(m, te)) }
                ?: ok(s(te, "There's no message from ${c.from} in your notifications. Apps don't share their chat history; open the chat and say \"read the screen\".",
                    "${c.from} నుండి నోటిఫికేషన్లలో మెసేజ్ లేదు."), verified = true)
        }
        // ----- SONU: follow-ups to an announcement -----
        Command.ReadLastNotification -> notifs(te) { items ->
            val a = com.ultron.app.notify.Announcer.last
            // The notification may have been updated since ("2 new messages"): read its newest text.
            val n = a?.let { x -> items.firstOrNull { it.key == x.key } ?: x } ?: NotifRules.latestMessage(items, null) ?: items.maxByOrNull { it.time }
            lastRead = n
            ok(com.ultron.app.notify.AnnounceRules.readOut(n, te))
        }
        Command.RepeatNotification -> (lastRead ?: com.ultron.app.notify.Announcer.last).let { n ->
            if (n == null) ok(s(te, "I haven't read a message yet.", "ఇంకా ఏ మెసేజ్ చదవలేదు.")) else ok(com.ultron.app.notify.AnnounceRules.readOut(n, te))
        }
        is Command.ReadAppNotifications -> notifs(te) { items ->
            val key = c.app.replace(" ", "")
            val l = items.filter { it.app.replace(" ", "").contains(key, true) || it.pkg.contains(key, true) }.sortedByDescending { it.time }
            if (l.isEmpty()) ok(s(te, "No ${c.app} notifications right now.", "${c.app} నోటిఫికేషన్లు లేవు."))
            else { lastRead = l.first(); ok(l.take(3).joinToString(" ") { com.ultron.app.notify.AnnounceRules.readOut(it, te) } + (if (l.size > 3) s(te, " And ${l.size - 3} more.", " ఇంకా ${l.size - 3}.") else "")) }
        }
        Command.ClearNotifications -> clearNotifs(te)
        is Command.NotifReply -> notifs(te) { items ->
            val m = NotifRules.latestMessage(items, c.who)
            val svc = com.ultron.app.panels.NotifListener.instance
            when {
                m == null -> fail(s(te, "There's no message${c.who?.let { " from $it" } ?: ""} in your notifications to reply to.", "జవాబు ఇవ్వడానికి మెసేజ్ లేదు."))
                m.text == com.ultron.app.panels.PanelRules.HIDDEN -> fail(blockedText(te))
                svc == null || !com.ultron.app.panels.NotifListener.canReply(m.key) -> fail(s(te,
                    "That ${m.app} notification has no Reply box I can use. Say \"message ${m.title} on WhatsApp saying ${c.text}\" to prepare it in the app.",
                    "ఆ నోటిఫికేషన్‌లో Reply బాక్స్ లేదు."))
                svc.reply(m.key, c.text) -> ActionResult(true, false, s(te,
                    "Sent your reply \"${c.text}\" to ${m.title} through ${m.app}'s notification Reply box. ${m.app} doesn't tell me whether it was delivered.",
                    "${m.title} కి \"${c.text}\" జవాబు పంపాను (${m.app} Reply ద్వారా)."))
                else -> fail(s(te, "${m.app} didn't accept the reply, so nothing was sent.", "జవాబు పంపలేకపోయాను."))
            }
        }
        is Command.AnnounceSetting -> {
            when (c.what) {
                "on" -> prefs.announceOn = c.on
                "preview" -> prefs.announcePreview = c.on
                "quiet" -> prefs.quietHours = c.on
                "important" -> prefs.announceImportantOnly = c.on
            }
            if (c.what == "on" && !c.on) com.ultron.app.notify.Announcer.stop()
            val what = mapOf("on" to "Notification announcements", "preview" to "Reading message previews", "quiet" to "Quiet hours (${prefs.quietFrom}:00–${prefs.quietTo}:00)", "important" to "Announcing only important notifications")[c.what] ?: c.what
            ok(s(te, "$what: ${if (c.on) "on" else "off"}." + (if (c.on && c.what == "on" && !com.ultron.app.panels.NotifListener.connected.value) " Allow Notification access too, or I can't hear them." else ""),
                "$what ${if (c.on) "ఆన్" else "ఆఫ్"}."))
        }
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
        // ----- Feature 06 -----
        Command.ScreenExplain -> {
            val snap = ScreenReaderService.snapshot.value
            if (!com.ultron.app.screen.ScreenRules.fresh(snap, System.currentTimeMillis())) fail(s(te,
                "Open the app you need help with and press the accessibility shortcut; then ask me again.",
                "సహాయం కావాల్సిన యాప్ తెరిచి యాక్సెసిబిలిటీ షార్ట్‌కట్ నొక్కి మళ్ళీ అడుగు."))
            else ok(com.ultron.app.screen.ScreenRules.explain(snap!!, te))
        }
        // ----- Feature 10: files -----
        is Command.FileFind -> files(te) { fm ->
            val hits = fm.find(c.query)
            if (hits.isEmpty()) ok(s(te, "No file matching \"${c.query}\" in your ULTRON folder.", "\"${c.query}\" ఫైల్ దొరకలేదు."))
            else ok(s(te, "Found ${hits.size}: ${hits.take(5).joinToString(", ") { it.name }}.", "${hits.size} దొరికాయి: ${hits.take(5).joinToString(", ") { it.name }}."))
        }
        is Command.FileCreate -> files(te) { fm ->
            val name = fm.create(c.name, c.text + "\n")
            if (name != null) ok(s(te, "Created \"$name\" in your ULTRON folder and checked it.", "\"$name\" సృష్టించాను."))
            else fail(s(te, "I couldn't create that file.", "ఫైల్ సృష్టించలేకపోయాను."))
        }
        is Command.FileRead -> files(te) { fm ->
            val e = fm.find(c.name).firstOrNull()
            when {
                e == null -> fail(s(te, "No file matching \"${c.name}\".", "\"${c.name}\" ఫైల్ లేదు."))
                !FileRules.readable(e.name, e.mime) -> fail(s(te, "\"${e.name}\" isn't a plain-text file, so I can't read it yet.", "అది టెక్స్ట్ ఫైల్ కాదు."))
                else -> {
                    val text = fm.read(e).orEmpty()
                    if (text.isBlank()) ok(s(te, "\"${e.name}\" is empty.", "ఆ ఫైల్ ఖాళీ."))
                    else if (com.ultron.app.actions.SafetyGate.isSensitiveText(text.take(4000))) fail(s(te,
                        "\"${e.name}\" seems to contain a password, OTP or card number, so I won't read it aloud.", "అందులో రహస్య సమాచారం ఉన్నట్టుంది."))
                    else if (c.summarize) ok(s(te, "Summary of ${e.name}: ", "${e.name} సారాంశం: ") + FileRules.summarize(text))
                    else ok("${e.name}: " + text.trim().take(600) + if (text.length > 600) "…" else "")
                }
            }
        }
        is Command.FileRename -> files(te) { fm ->
            val e = fm.find(c.from).firstOrNull()
            if (e == null) fail(s(te, "No file matching \"${c.from}\".", "\"${c.from}\" ఫైల్ లేదు."))
            else fm.rename(e, c.to)?.let { ok(s(te, "Renamed \"${e.name}\" to \"$it\".", "\"$it\" గా మార్చాను.")) }
                ?: fail(s(te, "Android didn't allow renaming that file.", "పేరు మార్చలేకపోయాను."))
        }
        Command.FilesOrganize -> files(te) { fm ->
            val r = fm.organize()
            ok(s(te, "Sorted: ${r.moved} moved into type folders, ${r.skipped} skipped (name already there), ${r.failed} couldn't move. Nothing was deleted.",
                "${r.moved} ఫైళ్లు సర్దాను, ${r.skipped} వదిలేశాను, ${r.failed} కుదరలేదు."), verified = r.failed == 0)
        }
        Command.FileReport -> files(te) { fm ->
            val now = java.time.LocalDateTime.now()
            val rem = secretary.reminders().filter { !it.done }.map { it.text to ldt(it.at) }
            val plan = SecretaryRules.plan(rem, secretary.list("to-do"), nextAlarm(), now, false)
            val text = FileRules.report(now.toLocalDate().toString(), plan, secretary.lists().associateWith { secretary.list(it) }, projectsSummary())
            val name = fm.create("ULTRON report ${now.toLocalDate()}", text)
            if (name != null) ok(s(te, "Wrote \"$name\" with your plan and lists.", "\"$name\" రిపోర్ట్ రాశాను.")) else fail(s(te, "Couldn't write the report.", "రిపోర్ట్ రాయలేకపోయాను."))
        }
        // ----- Feature 08: projects -----
        is Command.ProjectAdd -> {
            val name = c.name.trim().replaceFirstChar { it.uppercase() }.take(40)
            if (ProjectRules.find(name, projects.all())?.let { ProjectRules.squash(it.name) == ProjectRules.squash(name) } == true)
                ok(s(te, "The project $name already exists.", "$name ప్రాజెక్ట్ ఇప్పటికే ఉంది."))
            else if (projects.put(ProjectRules.Project(name))) ok(s(te, "Created the project $name.", "$name ప్రాజెక్ట్ సృష్టించాను."))
            else fail(s(te, "Couldn't save the project.", "ప్రాజెక్ట్ సేవ్ కాలేదు."))
        }
        Command.ProjectList -> ok(s(te, "Your projects: ", "నీ ప్రాజెక్టులు: ") + projects.all().joinToString(", ") { p ->
            "${p.name} (${p.tasks.count { it.done }}/${p.tasks.size} tasks)" } + ".")
        is Command.ProjectItem -> project(c.project, te) { p ->
            val item = ProjectRules.Item(c.text, time = System.currentTimeMillis())
            val np = when (c.kind) { "task" -> p.copy(tasks = p.tasks + item); "milestone" -> p.copy(milestones = p.milestones + item); else -> p.copy(notes = p.notes + item) }
            if (projects.put(np)) ok(s(te, "Added the ${c.kind} to ${p.name}.", "${p.name}కి ${c.kind} చేర్చాను.")) else fail(s(te, "Couldn't save it.", "సేవ్ కాలేదు."))
        }
        is Command.ProjectTaskDone -> project(c.project, te) { p ->
            val hit = p.tasks.firstOrNull { !it.done && it.text.equals(c.task, true) } ?: p.tasks.firstOrNull { !it.done && it.text.contains(c.task, true) }
            if (hit == null) fail(s(te, "I couldn't find an open task \"${c.task}\" in ${p.name}.", "${p.name}లో ఆ టాస్క్ లేదు."))
            else if (projects.put(p.copy(tasks = p.tasks.map { if (it === hit) it.copy(done = true) else it })))
                ok(s(te, "Marked \"${hit.text}\" done. ", "\"${hit.text}\" పూర్తయింది. ") + ProjectRules.report(projects.all().first { it.name == p.name }, java.time.LocalDate.now(), te))
            else fail(s(te, "Couldn't save it.", "సేవ్ కాలేదు."))
        }
        is Command.ProjectDeadline -> project(c.project, te) { p ->
            val d = ProjectRules.parseDate(c.date, java.time.LocalDate.now())
            if (d == null) fail(s(te, "I didn't understand the date \"${c.date}\". Say it like \"20 December\".", "తేదీ అర్థం కాలేదు."))
            else if (projects.put(p.copy(deadline = d.toString()))) ok(s(te, "${p.name} deadline set to $d.", "${p.name} గడువు $d."))
            else fail(s(te, "Couldn't save it.", "సేవ్ కాలేదు."))
        }
        is Command.ProjectReport -> {
            val all = projects.all()
            if (c.project == null) ok(all.joinToString(" ") { ProjectRules.report(it, java.time.LocalDate.now(), te) })
            else project(c.project, te) { p -> ok(ProjectRules.report(p, java.time.LocalDate.now(), te)) }
        }
        // ----- Feature 09: Wikipedia (only with your switch; only the topic is sent) -----
        is Command.Research -> if (!prefs.onlineResearch) fail(s(te,
            "Online research is off. Turn it on in Settings → Research; only the topic you say is sent to Wikipedia.",
            "Settings → Research లో ఆన్ చేయి."))
        else withContext(Dispatchers.IO) { research(c.topic, te) }
        // ----- Feature 14: money notebook (records only; never pays) -----
        is Command.ExpenseAdd -> {
            val now = System.currentTimeMillis()
            if (finance.add(FinanceRules.Entry(now, c.amount, c.category, c.note, false, now))) {
                val month = FinanceRules.since("month", java.time.LocalDate.now())
                val spent = finance.entries().filter { !it.income && !java.time.Instant.ofEpochMilli(it.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate().isBefore(month) }
                val warn = FinanceRules.budgetNotes(spent, finance.budgets(), te)
                ok(s(te, "Noted ${FinanceRules.rupees(c.amount)} for ${c.category}.", "${c.category}కి ${FinanceRules.rupees(c.amount)} నమోదు చేశాను.") + if (warn.isNotEmpty()) " $warn." else "")
            } else fail(s(te, "Couldn't save it.", "సేవ్ కాలేదు."))
        }
        is Command.IncomeAdd -> {
            val now = System.currentTimeMillis()
            if (finance.add(FinanceRules.Entry(now, c.amount, c.source, c.source, true, now)))
                ok(s(te, "Noted income of ${FinanceRules.rupees(c.amount)} from ${c.source}.", "${c.source} నుండి ${FinanceRules.rupees(c.amount)} ఆదాయం నమోదు."))
            else fail(s(te, "Couldn't save it.", "సేవ్ కాలేదు."))
        }
        is Command.BudgetSet -> if (finance.setBudget(c.category ?: "", c.amount))
            ok(s(te, "${c.category?.let { "$it budget" } ?: "Monthly budget"} set to ${FinanceRules.rupees(c.amount)}.", "బడ్జెట్ ${FinanceRules.rupees(c.amount)}."))
        else fail(s(te, "Couldn't save it.", "సేవ్ కాలేదు."))
        is Command.FinanceSummary -> ok(FinanceRules.summary(finance.entries(), c.period, java.time.LocalDate.now(), java.time.ZoneId.systemDefault(), finance.budgets(), te))
        is Command.EmiCalc -> {
            val (emi, interest) = FinanceRules.emi(c.principal, c.ratePct, c.months)
            ok(s(te, "EMI ≈ ${FinanceRules.rupees(emi)} a month for ${c.months} months. Total interest ≈ ${FinanceRules.rupees(interest)}. " +
                "This is an estimate; your lender's figure may differ.", "నెలకు EMI ≈ ${FinanceRules.rupees(emi)}, మొత్తం వడ్డీ ≈ ${FinanceRules.rupees(interest)}."))
        }
        Command.ExpenseUndo -> finance.removeLast()?.let {
            ok(s(te, "Deleted the last entry: ${FinanceRules.rupees(it.amount)} ${it.category}.", "చివరి నమోదు తొలగించాను."))
        } ?: fail(s(te, "There's nothing to delete.", "తొలగించడానికి ఏమీ లేదు."))
        // ----- Feature 12: call assistant -----
        Command.MissedCalls -> notifs(te) { ok(NotifRules.missedCalls(it, System.currentTimeMillis(), te)) }
        is Command.CallNote -> {
            val day = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.US))
            val who = c.who.replaceFirstChar { it.uppercase() }
            if (secretary.setList("call notes", secretary.list("call notes") + "$who — ${c.text} ($day)"))
                ok(s(te, "Saved a call note for $who.", "$who కోసం కాల్ నోట్ సేవ్ చేశాను."))
            else fail(s(te, "Couldn't save it.", "సేవ్ కాలేదు."))
        }
        is Command.CallNotesRead -> {
            val notes = secretary.list("call notes").filter { it.startsWith(c.who, true) }
            if (notes.isEmpty()) ok(s(te, "No call notes for ${c.who}.", "${c.who} కోసం కాల్ నోట్స్ లేవు."))
            else ok(notes.takeLast(5).joinToString(". ") { it.substringAfter(" — ") })
        }
        // ----- Feature 18: memory search / update -----
        is Command.MemorySearch -> {
            val hits = com.ultron.app.memory.MemoryRules.search(c.query, memory.all())
            if (hits.isEmpty()) ok(s(te, "I don't remember anything about \"${c.query}\".", "\"${c.query}\" గురించి నాకు గుర్తు లేదు."))
            else ok(s(te, "I remember: ", "నాకు గుర్తున్నది: ") + hits.take(3).joinToString(". ") { com.ultron.app.memory.MemoryRules.toYou(it.text) } + ".")
        }
        is Command.MemoryUpdate -> {
            val hit = com.ultron.app.memory.MemoryRules.search(c.about, memory.all()).firstOrNull()
            if (hit == null) fail(s(te, "I don't have a memory about \"${c.about}\". Say \"remember …\" to add one.", "ఆ జ్ఞాపకం లేదు."))
            else memory.update(hit.id, c.text)?.let { ok(s(te, "Updated. I now remember: ${com.ultron.app.memory.MemoryRules.toYou(it.text)}.", "మార్చాను.")) }
                ?: fail(s(te, "Couldn't update it.", "మార్చలేకపోయాను."))
        }
        // ----- Feature 19: security guardian -----
        Command.SecurityCheck -> {
            val now = accessMap()
            val old = com.ultron.app.security.SecurityRules.decode(prefs.securitySnapshot)
            val changed = com.ultron.app.security.SecurityRules.changes(old, now, te)
            prefs.securitySnapshot = com.ultron.app.security.SecurityRules.encode(now)
            val on = now.filterValues { it }.keys; val off = now.filterValues { !it }.keys
            ok(s(te, "ULTRON can use: ${on.joinToString(", ").ifEmpty { "nothing special" }}. Off: ${off.joinToString(", ")}. ",
                "ULTRON వాడగలిగేవి: ${on.joinToString(", ")}. ఆఫ్: ${off.joinToString(", ")}. ") +
                when {
                    old.isEmpty() -> s(te, "I'll tell you next time if anything changes.", "తర్వాత మార్పులు చెబుతాను.")
                    changed.isEmpty() -> s(te, "Nothing changed since the last check.", "గత చెక్ నుండి మార్పు లేదు.")
                    else -> s(te, "Changed since the last check: ", "మార్పులు: ") + changed.joinToString("; ") + "."
                } + s(te, " Turn things off in Settings or Android → Apps → ULTRON.", ""))
        }
        is Command.LinkCheck -> {
            val link = c.url ?: run {
                val clip = ctx.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                com.ultron.app.security.SecurityRules.findLink(text)
            }
            if (link == null) fail(s(te, "I didn't find a link. Copy the link first, or say \"is this link safe\" followed by it.", "లింక్ కనపడలేదు. ముందు కాపీ చేయి."))
            else ok(com.ultron.app.security.SecurityRules.verdictText(com.ultron.app.security.SecurityRules.check(link), te))
        }
        Command.SecurityTips -> ok(com.ultron.app.security.SecurityRules.TIPS.shuffled().take(3).joinToString(" "))
        // ----- Feature 07: public GitHub info -----
        is Command.DevStatus -> {
            val repo = prefs.devRepo
            ok(withContext(Dispatchers.IO) { DevClient().status(repo, c.what) }, verified = false)
        }
        else -> fail(s(te, "I can't do that yet.", "అది ఇంకా చేయలేను."))
    }

    private fun research(topic: String, teWiki: Boolean): ActionResult {
        val http = com.ultron.app.cloud.CloudClient.UrlHttp()
        val h = mapOf("User-Agent" to "ULTRON-Android (personal assistant)", "Accept" to "application/json")
        fun get(u: String) = http.request("GET", u, h, null, com.ultron.app.cloud.CloudPolicy.CONNECT_MS, com.ultron.app.cloud.CloudPolicy.READ_MS)
        val sr = get(StudioRules.searchUrl(topic, teWiki))
        com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.CLOUD, "Wikipedia search: ${if (sr.code > 0) "HTTP ${sr.code}" else "no connection"}")
        if (sr.code != 200) return fail(s(teWiki, if (sr.code == com.ultron.app.cloud.CloudPolicy.NO_INTERNET) "No internet connection." else "Wikipedia didn't answer (HTTP ${sr.code}).", "వికీపీడియా స్పందించలేదు."))
        val title = StudioRules.firstTitle(sr.body) ?: return ok(s(teWiki, "Wikipedia has nothing on \"$topic\".", "\"$topic\" గురించి వికీపీడియాలో లేదు."))
        val sum = get(StudioRules.summaryUrl(title, teWiki))
        val ex = if (sum.code == 200) StudioRules.extract(sum.body) else null
        val src = StudioRules.pageUrl(title, teWiki)
        return if (ex == null) ok(s(teWiki, "Wikipedia's page \"$title\" has several meanings; say the topic more exactly. Source: $src", "మరింత స్పష్టంగా చెప్పు. $src"))
        else ok(StudioRules.shorten(ex) + "\n" + s(teWiki, "Source: Wikipedia — $src", "మూలం: వికీపీడియా — $src"))
    }

    /** What ULTRON can currently use (Feature 19 dashboard). Read from Android, not assumed. */
    fun accessMap(): Map<String, Boolean> {
        fun perm(p: String) = androidx.core.content.ContextCompat.checkSelfPermission(ctx, p) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val panels = com.ultron.app.panels.PanelSource(ctx)
        return linkedMapOf(
            "Microphone" to perm(android.Manifest.permission.RECORD_AUDIO),
            "Contacts" to perm(android.Manifest.permission.READ_CONTACTS),
            "Showing notifications" to (ctx.getSystemService(android.app.NotificationManager::class.java)?.areNotificationsEnabled() == true),
            "Reading notifications" to panels.notificationAccess(),
            "Usage access" to panels.usageAccess(),
            "Accessibility (screen)" to ScreenReaderService.enabled.value,
            "Phone control" to prefs.phoneControl,
            "Wake word" to prefs.wakeEnabled,
            "Cloud AI" to prefs.cloudAi,
            "Online speech" to prefs.onlineSpeech,
            "Wikipedia research" to prefs.onlineResearch,
            "Files folder" to prefs.filesFolder.isNotBlank(),
        )
    }

    val projects = ProjectStore(ctx)
    private val finance = FinanceStore(ctx)
    private val memory = com.ultron.app.memory.MemoryStore(ctx)
    private fun projectsSummary(): List<String> = projects.all().map { ProjectRules.line(it, java.time.LocalDate.now()) }

    private fun project(name: String, te: Boolean, block: (ProjectRules.Project) -> ActionResult): ActionResult {
        val p = ProjectRules.find(name, projects.all()) ?: return fail(s(te,
            "I don't have a project called \"$name\". Your projects: ${projects.all().joinToString(", ") { it.name }}. Say \"create project $name\" to add it.",
            "\"$name\" ప్రాజెక్ట్ లేదు."))
        return block(p)
    }

    private suspend fun files(te: Boolean, block: (FileManager) -> ActionResult): ActionResult {
        val fm = FileManager.open(ctx, prefs.filesFolder) ?: return fail(s(te,
            "First pick a folder for ULTRON: Settings → Files → Choose folder. I only work inside that folder.",
            "ముందు Settings → Files లో ఫోల్డర్ ఎంచుకో."))
        return withContext(Dispatchers.IO) { try { block(fm) } catch (e: Exception) { fail(s(te, "File error: ${e.javaClass.simpleName}.", "ఫైల్ లోపం.")) } }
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

    /** The message read last ("repeat that message"). In memory only. */
    private var lastRead: com.ultron.app.panels.NotifItem? = null

    private fun blockedText(te: Boolean) = s(te, "That one is private (a code or bank notification), so I won't use it.", "అది ప్రైవేట్, ఉపయోగించను.")

    private suspend fun clearNotifs(te: Boolean): ActionResult {
        val svc = com.ultron.app.panels.NotifListener.instance
            ?: return fail(s(te, "Notification access isn't connected. Allow it in the Alerts panel.", "నోటిఫికేషన్ యాక్సెస్ కనెక్ట్ కాలేదు."))
        val before = com.ultron.app.panels.NotifListener.items.value.size
        try { svc.cancelAllNotifications() } catch (_: Exception) { return fail(s(te, "Android didn't let me clear them.", "క్లియర్ చేయలేకపోయాను.")) }
        kotlinx.coroutines.delay(700)
        val left = com.ultron.app.panels.NotifListener.items.value.size
        return ok(s(te, "Cleared ${(before - left).coerceAtLeast(0)} notifications." + (if (left > 0) " $left stay: Android doesn't let apps clear those." else ""),
            "నోటిఫికేషన్లు క్లియర్ చేశాను."))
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
        val svc = ScreenReaderService.instance ?: return if (accessibilityListed()) {
            com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.PHONE, "accessibility: switched on but not connected")
            fail(s(te, "\"ULTRON screen reader\" is switched on, but Android hasn't started it (a battery manager may have stopped it). " +
                "Turn it off and on again in Accessibility (Settings → Phone control), then ask again.",
                "\"ULTRON screen reader\" ఆన్‌లో ఉంది కానీ Android దాన్ని ప్రారంభించలేదు. Accessibility లో ఆఫ్ చేసి మళ్ళీ ఆన్ చేయి."))
        } else {
            com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.PHONE, "accessibility: off")
            fail(s(te, "Phone control needs \"ULTRON screen reader\" turned on in Android Accessibility (Settings → Phone control).",
                "Accessibility లో \"ULTRON screen reader\" ఆన్ చేయాలి."))
        }
        val (pkg, label) = withContext(Dispatchers.Main) { svc.foreground() }
        if (AutomationRules.blockedApp(pkg, label)) return fail(s(te,
            "That's a banking or payment app. I never control those.", "అది బ్యాంకింగ్/పేమెంట్ యాప్. వాటిని నేను కంట్రోల్ చేయను."))
        return block(svc)
    }

    /** True if "ULTRON screen reader" is switched on in Android's Accessibility settings (connected or not). */
    fun accessibilityListed(): Boolean = try {
        com.ultron.app.screen.AccessStatus.listed(
            android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            ctx.packageName, ScreenReaderService::class.java.name)
    } catch (_: Exception) { false }

    private suspend fun nav(svc: ScreenReaderService, op: NavOp, te: Boolean): ActionResult {
        val done = withContext(Dispatchers.Main) { svc.global(op) }
        com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.PHONE, "${op.name}: ${if (done) "Android accepted" else "refused / nothing to do"}")
        return if (done) ok(s(te, "${op.label}: done.", "${op.label}: చేశాను."), verified = false)
        else fail(when (op) {
            NavOp.SCROLL_DOWN, NavOp.SCROLL_UP -> s(te, "There's nothing to scroll on this screen.", "ఈ స్క్రీన్‌లో స్క్రోల్ చేయడానికి ఏమీ లేదు.")
            else -> s(te, "Android didn't allow \"${op.label}\" right now.", "\"${op.label}\" ఇప్పుడు కుదరలేదు.")
        })
    }

    private suspend fun tap(svc: ScreenReaderService, said: String, te: Boolean): ActionResult {
        val r = withContext(Dispatchers.Main) { svc.tap(said) }
        com.ultron.app.diag.DiagLog.add(com.ultron.app.diag.DiagLog.Cat.PHONE,
            "tap: " + when { r.tapped != null -> "tapped"; r.choices.isNotEmpty() -> "${r.count} matches, asked"; r.risky != null -> "risky match, asked"; r.notClickable != null -> "match not tappable"; else -> "no match" })
        return when {
            r.tapped != null -> ok(s(te, "Tapped \"${r.tapped}\".", "\"${r.tapped}\" నొక్కాను."), verified = false)
            r.choices.isNotEmpty() -> fail(s(te,
                if (r.choices.size == 1) "I see ${r.count} buttons called \"${r.choices[0]}\", so I didn't tap any. Tap the right one yourself."
                else "I see several matches: ${r.choices.joinToString(", ")}. Say \"tap\" and the exact name.",
                "చాలా బటన్లు ఉన్నాయి: ${r.choices.joinToString(", ")}. సరైన పేరు చెప్పు."))
            r.risky != null -> fail(s(te,
                "The matching button is \"${r.risky}\", which may not be undoable, so I didn't tap it. If you really want it, say \"tap ${r.risky}\" and confirm.",
                "సరిపోయే బటన్ \"${r.risky}\". అది నొక్కలేదు. కావాలంటే \"tap ${r.risky}\" అని చెప్పి నిర్ధారించు."))
            r.notClickable != null -> fail(s(te, "I found \"${r.notClickable}\", but Android says it can't be tapped.", "\"${r.notClickable}\" కనిపించింది కానీ నొక్కలేను."))
            else -> fail(s(te, "I couldn't find \"$said\" to tap on this screen. Say \"what can I do here\" to hear the options.",
                "\"$said\" ఈ స్క్రీన్‌పై కనిపించలేదు."))
        }
    }
}
