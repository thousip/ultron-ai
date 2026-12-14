package com.ultron.app.actions

/**
 * Phrases for the SONU Core bridge, English and Telugu. Text arrives normalised (lowercase, trailing punctuation removed;
 * the wake word "Sonu" is already stripped, so "Sonu, core task …" arrives as "core task …").
 * The specific phrases (status / cancel / history / check) are matched before "core task <objective>".
 */
object CoreRouter {
    private const val CORE = "(?:sonu )?(?:core|కోర్)"

    fun parse(t: String): Command? {
        if (Regex("^(?:check|test|diagnose) (?:the )?$CORE(?: connection)?$|^$CORE (?:check|diagnostics|connection)$|^is (?:the )?$CORE running$|^$CORE (?:తనిఖీ|కనెక్షన్ చూడు)$").matches(t))
            return Command.CoreCheck
        if (Regex("^(?:cancel|stop|abort) (?:the )?$CORE (?:task|job)$|^$CORE (?:cancel|stop)$|^$CORE (?:పని|టాస్క్) (?:ఆపు|రద్దు చేయి|రద్దు చెయ్యి)$").matches(t))
            return Command.CoreCancel
        if (Regex("^$CORE (?:history|tasks)$|^(?:list|show) (?:my |the )?$CORE tasks$|^$CORE (?:పనులు|చరిత్ర)$").matches(t))
            return Command.CoreHistory
        if (Regex("^$CORE (?:task )?status$|^(?:what(?:'s| is) the |how(?:'s| is) the )?$CORE task(?: doing| going)?$|^is the $CORE task (?:done|finished|ready)$|^$CORE (?:పని|టాస్క్) (?:ఎలా ఉంది|ఏమైంది|అయిందా)$|^$CORE స్థితి$").matches(t))
            return Command.CoreStatus
        // Telugu forms first: otherwise the generic form would keep "పని" as part of the objective.
        Regex("^$CORE (?:పని|టాస్క్)[:,]? (.+)$|^$CORE కి[:,]? (.+)$|^(?:ask|tell) $CORE (?:to )?(.+)$|^$CORE(?: task| job)?[:,]? (.+)$").find(t)?.let { m ->
            val obj = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (obj.length >= 3) return Command.CoreRun(obj)
        }
        return null
    }
}
