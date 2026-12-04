package com.ultron.app.agents

import com.ultron.app.actions.Command
import com.ultron.app.actions.DevWhat
import com.ultron.app.actions.SafetyGate

/**
 * Multi-agent orchestration (Feature 20). Pure Kotlin, unit-tested; the app drives it with a timer.
 *
 * Rules:
 * - Agents come from a FIXED catalogue of read-only commands. No shell, no AI-generated commands, no actions that change
 *   anything, call, message or pay ([allowed] checks every run).
 * - Each run has a retry limit with backoff; an agent that keeps failing is stopped.
 * - Everything is logged (last 60 entries, no private content beyond the spoken summary length).
 * - "stop all agents", "stop" and "emergency stop" cancel every agent at once.
 */
class AgentScheduler(private val maxLog: Int = 60) {
    enum class State { WAITING, RUNNING, DONE, FAILED, CANCELLED }

    data class Spec(val key: String, val name: String, val command: Command, val everyMs: Long, val maxRuns: Int, val maxRetries: Int = 2)

    data class Agent(
        val id: Int, val spec: Spec, val state: State = State.WAITING, val nextAt: Long, val runs: Int = 0, val failures: Int = 0,
        val lastResult: String? = null,
    )

    data class LogEntry(val time: Long, val agent: String, val text: String)

    private var seq = 0
    private val agents = linkedMapOf<Int, Agent>()
    private val log = ArrayDeque<LogEntry>()

    fun agents(): List<Agent> = agents.values.toList()
    fun active(): List<Agent> = agents.values.filter { it.state == State.WAITING || it.state == State.RUNNING }
    fun log(): List<LogEntry> = log.toList().asReversed()

    private fun note(now: Long, a: Spec, text: String) {
        log.addLast(LogEntry(now, a.name, text.take(160)))
        while (log.size > maxLog) log.removeFirst()
    }

    /** Starts an agent; refuses unsafe commands and duplicates. Returns the agent or an error text. */
    fun start(spec: Spec, now: Long): Pair<Agent?, String?> {
        if (!allowed(spec.command)) return null to "That agent isn't allowed (agents may only read and report)."
        if (spec.everyMs < MIN_INTERVAL_MS || spec.maxRuns !in 1..500 || spec.maxRetries !in 0..5) return null to "Invalid agent settings."
        if (active().any { it.spec.key == spec.key }) return null to "The ${spec.name} is already running."
        if (active().size >= MAX_ACTIVE) return null to "At most $MAX_ACTIVE agents can run at once."
        val a = Agent(++seq, spec, nextAt = now)
        agents[a.id] = a
        note(now, spec, "started (every ${spec.everyMs / 60_000} min, max ${spec.maxRuns} runs)")
        return a to null
    }

    /** Agents whose time has come; they are marked RUNNING (so a slow run isn't started twice). */
    fun due(now: Long): List<Agent> = active().filter { it.state == State.WAITING && it.nextAt <= now }.map { a ->
        a.copy(state = State.RUNNING).also { agents[a.id] = it }
    }

    /** Result of one run. */
    fun report(id: Int, success: Boolean, text: String, now: Long): Agent? {
        val a = agents[id] ?: return null
        if (a.state != State.RUNNING) return a   // cancelled while running: keep CANCELLED
        val updated = if (success) {
            val runs = a.runs + 1
            note(now, a.spec, "run $runs ok: $text")
            if (runs >= a.spec.maxRuns) a.copy(state = State.DONE, runs = runs, failures = 0, lastResult = text).also { note(now, a.spec, "finished") }
            else a.copy(state = State.WAITING, runs = runs, failures = 0, nextAt = now + a.spec.everyMs, lastResult = text)
        } else {
            val f = a.failures + 1
            if (f > a.spec.maxRetries) a.copy(state = State.FAILED, failures = f, lastResult = text).also { note(now, a.spec, "stopped after $f failures: $text") }
            else a.copy(state = State.WAITING, failures = f, nextAt = now + backoff(f), lastResult = text).also { note(now, a.spec, "failed ($text); retry ${f}/${a.spec.maxRetries} in ${backoff(f) / 1000} s") }
        }
        agents[id] = updated
        return updated
    }

    fun cancel(key: String, now: Long): Boolean {
        val hits = active().filter { it.spec.key == key }
        hits.forEach { agents[it.id] = it.copy(state = State.CANCELLED); note(now, it.spec, "cancelled") }
        return hits.isNotEmpty()
    }

    fun cancelAll(now: Long): Int {
        val hits = active()
        hits.forEach { agents[it.id] = it.copy(state = State.CANCELLED); note(now, it.spec, "cancelled (stop all)") }
        return hits.size
    }

    companion object {
        const val MIN_INTERVAL_MS = 60_000L
        const val MAX_ACTIVE = 5
        fun backoff(failures: Int): Long = minOf(30_000L shl (failures - 1).coerceIn(0, 5), 10 * 60_000L)

        /** Read-only commands only, and they must be SAFE in the safety gate. */
        fun allowed(c: Command): Boolean {
            val readOnly = c is Command.DevStatus || c is Command.FinanceSummary || c == Command.PlanDay || c is Command.ProjectReport ||
                c is Command.ReadNotifications || c == Command.MissedCalls || c == Command.SecurityCheck || c == Command.ReminderList
            return readOnly && SafetyGate.level(c) == SafetyGate.Level.SAFE
        }

        /** The fixed catalogue. */
        val CATALOGUE = listOf(
            Spec("build", "build watcher", Command.DevStatus(DevWhat.BUILD), everyMs = 5 * 60_000, maxRuns = 12),
            Spec("notifications", "notification watcher", Command.ReadNotifications(importantOnly = true), everyMs = 30 * 60_000, maxRuns = 16),
            Spec("briefing", "daily briefing", Command.PlanDay, everyMs = 24 * 60 * 60_000L, maxRuns = 30),
            Spec("security", "security watcher", Command.SecurityCheck, everyMs = 24 * 60 * 60_000L, maxRuns = 30),
            Spec("projects", "project reporter", Command.ProjectReport(null), everyMs = 24 * 60 * 60_000L, maxRuns = 30),
            Spec("money", "spending watcher", Command.FinanceSummary("month"), everyMs = 24 * 60 * 60_000L, maxRuns = 30),
        )

        fun find(said: String): Spec? {
            val q = said.lowercase().replace(Regex("\\b(agent|the|my|watcher|reporter)\\b"), " ").trim().replace(Regex("\\s+"), " ")
            if (q.isEmpty()) return null
            return CATALOGUE.firstOrNull { it.key == q || it.name.startsWith(q) || q.split(' ').any { w -> w.length > 3 && it.name.contains(w) } }
        }
    }
}
