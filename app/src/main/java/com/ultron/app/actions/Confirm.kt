package com.ultron.app.actions

/** Yes/no answers and the text of confirmation questions. Pure Kotlin, unit-tested. */
object Confirm {
    private val YES = listOf("yes", "yeah", "yep", "yup", "ok", "okay", "sure", "confirm", "do it", "go ahead", "అవును", "సరే", "ఓకే", "చేయి", "avunu", "sare")
    private val NO = listOf("no", "nope", "cancel", "stop", "don't", "dont", "never mind", "వద్దు", "కాదు", "ఆపు", "vaddu", "ledu")

    private fun norm(t: String) = t.lowercase().trim().replace(Regex("[!.?,]+"), "").trim()

    fun isYes(t: String): Boolean = norm(t).let { n -> YES.any { n == it || n.startsWith("$it ") } } && !isNo(t)
    fun isNo(t: String): Boolean = norm(t).let { n -> NO.any { n == it || n.startsWith("$it ") || n.endsWith(" $it") } }

    /** Title (asked aloud) and detail (shown in the dialog). */
    fun describe(c: Command, contact: Contact?, te: Boolean, timeText: (Int, Int) -> String): Pair<String, String> = when (c) {
        is Command.Alarm -> {
            val t = timeText(c.hour, c.minute)
            (if (te) "$t కి అలారం పెట్టనా" else "Set an alarm for $t") to
                ("Clock app alarm at $t" + (c.label?.let { " — \"$it\"" } ?: ""))
        }
        is Command.Call -> {
            val n = contact?.name ?: c.who
            (if (te) "$n కి కాల్ చేయనా" else "Call $n") to
                "Number: ${contact?.number ?: "?"}\nULTRON places this call only because you say yes. Android asks once for the \"phone calls\" permission; without it the dialer opens and you press Call."
        }
        is Command.NotifReply -> (if (te) "${c.who ?: "చివరి మెసేజ్"} కి \"${c.text}\" అని జవాబు పంపనా" else "Reply to ${c.who ?: "the latest message"}") to
            "Text: \"${c.text}\"\nSent through that app's own Reply box in the notification, only after you say yes."
        Command.ClearNotifications -> (if (te) "నోటిఫికేషన్లు క్లియర్ చేయనా" else "Clear your notifications") to
            "Removes the notifications Android lets apps clear (ongoing ones like music stay). This can't be undone."
        is Command.Message -> {
            val n = contact?.name ?: c.who
            val app = if (c.whatsapp) "WhatsApp" else "your SMS app"
            (if (te) "$n కి ${if (c.whatsapp) "వాట్సాప్ " else ""}మెసేజ్ సిద్ధం చేయనా" else "Prepare a ${if (c.whatsapp) "WhatsApp " else ""}message to $n") to
                "Number: ${contact?.number ?: "?"}\nText: \"${c.text}\"\n${app.replaceFirstChar { it.uppercase() }} opens with this text. YOU press Send. ULTRON never sends by itself."
        }
        is Command.Forget -> (if (te) "\"${c.about}\" గురించి జ్ఞాపకాలు తొలగించనా" else "Delete memories about \"${c.about}\"") to
            "Matching memories are deleted from this phone. This can't be undone."
        Command.ForgetAll -> (if (te) "నా జ్ఞాపకాలన్నీ తొలగించనా" else "Delete ALL my memories") to
            "Everything you asked ULTRON to remember is deleted from this phone. This can't be undone."
        is Command.Tap -> (if (te) "\"${c.label}\" నొక్కనా" else "Tap \"${c.label}\" on the screen") to
            "This button may do something that can't be undone (send, delete, buy, call…). ULTRON taps it only after you say yes."
        is Command.TypeText -> (if (te) "\"${c.text}\" టైప్ చేయనా" else "Type \"${c.text}\" into the open text field") to
            "ULTRON types it into the field that is selected right now. Password fields and banking apps are never typed into. Nothing is sent: YOU press Send."
        Command.ExpenseUndo -> (if (te) "చివరి ఖర్చు నమోదును తొలగించనా" else "Delete the last money entry") to
            "Only ULTRON's own record is deleted. Nothing in any bank or app changes."
        is Command.MemoryUpdate -> (if (te) "\"${c.about}\" జ్ఞాపకాన్ని మార్చనా" else "Change the memory about \"${c.about}\"") to
            "New text: \"${c.text}\". The old text is replaced on this phone."
        is Command.FileRename -> (if (te) "\"${c.from}\" పేరు \"${c.to}\" గా మార్చనా" else "Rename \"${c.from}\" to \"${c.to}\"") to
            "Only the name changes, inside your ULTRON folder. Nothing is deleted."
        Command.FilesOrganize -> (if (te) "నీ ULTRON ఫోల్డర్‌లోని ఫైళ్లను రకం ప్రకారం ఫోల్డర్లలోకి సర్దనా" else "Sort the files in your ULTRON folder into type folders") to
            "Files at the top of the folder you picked are MOVED into Images, Documents, Audio, Video and Other. Nothing is deleted or overwritten; a file whose name already exists there is skipped."
        is Command.RoutineDelete -> (if (te) "\"${c.name}\" రొటీన్ తొలగించనా" else "Delete the routine \"${c.name}\"") to "The saved steps are deleted from this phone."
        is Command.Chain -> (if (te) "ఈ ${c.steps.size} పనులు చేయనా" else "Do these ${c.steps.size} steps") to
            c.steps.mapIndexed { i, s -> "${i + 1}. ${working(s).removeSuffix("…")}" }.joinToString("\n")
        else -> (if (te) "ఇది చేయనా" else "Do this") to c.toString()
    }

    /** Progress text while an action runs (Status panel). */
    fun working(c: Command): String = when (c) {
        is Command.YouTubePlay -> "Playing result ${c.n} for \"${c.query}\" on YouTube…"
        Command.ReadLastNotification, Command.RepeatNotification -> "Reading the message…"
        is Command.ReadAppNotifications -> "Reading ${c.app} notifications…"
        Command.ClearNotifications -> "Clearing notifications…"
        is Command.NotifReply -> "Replying…"
        is Command.ContactLookup -> "Looking up ${c.who}…"
        Command.CallLastMissed -> "Finding the last missed call…"
        Command.PreviousApp -> "Switching back…"
        is Command.AnnounceSetting -> "Changing announcements…"
        is Command.OpenApp -> "Opening ${c.name}…"
        is Command.Torch -> "Switching the flashlight…"
        is Command.Volume -> "Changing the volume…"
        is Command.Alarm -> "Setting the alarm and checking it…"
        is Command.Timer -> "Starting a timer…"
        is Command.OpenSettings -> "Opening ${c.page.label} settings…"
        is Command.Status -> "Reading phone status…"
        is Command.Search -> "Opening search…"
        is Command.CalendarAdd, Command.CalendarOpen -> "Opening the calendar…"
        Command.CopyLastReply -> "Copying…"
        Command.ReadClipboard -> "Reading the clipboard…"
        Command.ShareLastReply -> "Opening share…"
        is Command.Call -> "Opening the dialer…"
        is Command.Message -> "Preparing the message…"
        is Command.Remember -> "Saving to memory…"
        Command.ListMemories -> "Reading memory…"
        is Command.Forget, Command.ForgetAll -> "Deleting memories…"
        is Command.ReadScreen -> "Reading what you shared from the screen…"
        Command.ForgetScreen -> "Forgetting the screen…"
        is Command.Blocked -> "Blocked"
        Command.StopAll, Command.EmergencyStop -> "Stopping…"
        is Command.HandsFree -> "Switching hands-free mode…"
        is Command.Nav -> "${c.op.label}…"
        is Command.Media -> "${c.op.label}…"
        Command.MediaNowPlaying -> "Checking what's playing…"
        is Command.MediaResume -> "Resuming your music${c.app?.let { " in $it" } ?: ""} and checking it plays…"
        is Command.PlaySearch -> "Asking ${c.app ?: "your music app"} to play \"${c.query}\"…"
        is Command.AppSearch -> "Searching ${c.app} for \"${c.query}\"…"
        is Command.PlaceSearch -> "Searching the map for \"${c.query}\"…"
        is Command.Navigate -> "Opening directions to ${c.destination}…"
        is Command.Tap -> "Tapping \"${c.label}\"…"
        is Command.TypeText -> "Typing…"
        Command.ScreenActions -> "Looking at the screen…"
        is Command.Chain -> "Running ${c.steps.size} steps…"
        is Command.RoutineSave -> "Saving routine…"
        is Command.RoutineRun -> "Running routine ${c.name}…"
        Command.RoutineList -> "Reading routines…"
        is Command.RoutineDelete -> "Deleting routine…"
        Command.ScreenExplain -> "Thinking about the screen…"
        is Command.FileFind -> "Searching your folder…"
        is Command.FileCreate -> "Creating the file…"
        is Command.FileRead -> "Reading the file…"
        is Command.FileRename -> "Renaming…"
        Command.FilesOrganize -> "Sorting files…"
        Command.FileReport -> "Writing the report…"
        is Command.ProjectAdd, is Command.ProjectItem, is Command.ProjectTaskDone, is Command.ProjectDeadline -> "Updating the project…"
        Command.ProjectList, is Command.ProjectReport -> "Reading your projects…"
        is Command.DevStatus -> "Checking GitHub…"
        Command.DevWatchBuild -> "Watching the build…"
        is Command.DevAsk -> "Asking the coding helper…"
        is Command.DevTask -> "Preparing the task…"
        is Command.CoreRun -> "Sending it to SONU Core…"
        Command.CoreStatus, Command.CoreHistory -> "Asking SONU Core…"
        Command.CoreCancel -> "Cancelling the Core task…"
        Command.CoreCheck -> "Checking the SONU Core connection…"
        is Command.Research -> "Looking it up on Wikipedia…"
        is Command.CameraLook -> "Opening the camera…"
        is Command.Compose -> "Writing…"
        is Command.Translate -> "Translating…"
        is Command.ExpenseAdd, is Command.IncomeAdd, is Command.BudgetSet -> "Writing it in your money notebook…"
        is Command.FinanceSummary, is Command.EmiCalc -> "Calculating…"
        Command.ExpenseUndo -> "Deleting the last entry…"
        Command.MissedCalls -> "Checking missed calls…"
        is Command.CallNote, is Command.CallNotesRead -> "Call notes…"
        is Command.MemorySearch -> "Searching memory…"
        is Command.MemoryUpdate -> "Updating memory…"
        Command.SecurityCheck -> "Checking ULTRON's access…"
        is Command.LinkCheck -> "Checking the link…"
        Command.SecurityTips -> "Safety tips…"
        is Command.AgentStart, is Command.AgentStop, Command.AgentStopAll, Command.AgentStatus, Command.AgentLog -> "Agents…"
        else -> "Working…"
    }
}
