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
        else -> fail(s(te, "I can't do that yet.", "అది ఇంకా చేయలేను."))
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
