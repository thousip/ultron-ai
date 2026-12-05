package com.ultron.app.actions

/** The visible task plan for multi-step requests. Pure Kotlin, unit-tested. */
object PlanRules {
    enum class Mark(val sign: String) { DONE("✓"), NOW("▶"), WAIT("·"), FAILED("✗") }

    /** One line per step: "✓ Open YouTube", "▶ Scroll down", "· Tap battery". [failedAt] = index that failed. */
    fun lines(steps: List<Command>, current: Int, failedAt: Int? = null): List<String> = steps.mapIndexed { i, c ->
        val mark = when {
            failedAt != null && i == failedAt -> Mark.FAILED
            failedAt != null && i > failedAt -> Mark.WAIT
            i < current -> Mark.DONE
            i == current -> Mark.NOW
            else -> Mark.WAIT
        }
        "${mark.sign} ${Confirm.working(c).removeSuffix("…")}"
    }
}
