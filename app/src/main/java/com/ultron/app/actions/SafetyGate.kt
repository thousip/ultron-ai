package com.ultron.app.actions

/**
 * Sorts every action into SAFE (runs now), CONFIRM (you must say yes first) or BLOCKED (never runs).
 * Payments, banking, OTPs and passwords are always blocked (decision of 2026-12-04).
 */
object SafetyGate {
    enum class Level { SAFE, CONFIRM, BLOCKED }

    fun level(c: Command): Level = when (c) {
        is Command.Blocked -> Level.BLOCKED
        // Opening a banking/payment app you asked for is your choice (2026-12-05). SONU never reads, taps or types inside it.
        is Command.OpenApp -> if (!isAppOpenOnly(c.name)) Level.BLOCKED else Level.SAFE
        is Command.Alarm, is Command.Call, is Command.Message, is Command.Forget, Command.ForgetAll -> Level.CONFIRM
        is Command.Remember -> if (isSensitiveText(c.text) || isBlockedRequest(c.text)) Level.BLOCKED else Level.SAFE
        is Command.Search -> if (isSensitiveText(c.query)) Level.BLOCKED else Level.SAFE
        is Command.AppSearch -> if (isSensitiveText(c.query) || isFinanceName(c.app)) Level.BLOCKED else Level.SAFE
        is Command.PlaySearch -> if (isSensitiveText(c.query)) Level.BLOCKED else Level.SAFE
        is Command.PlaceSearch -> if (isSensitiveText(c.query)) Level.BLOCKED else Level.SAFE
        is Command.YouTubePlay -> if (isSensitiveText(c.query)) Level.BLOCKED else Level.SAFE
        // Replying sends a message: always your "yes" first. Clearing notifications can't be undone.
        is Command.NotifReply -> if (isSensitiveText(c.text) || isBlockedRequest(c.text)) Level.BLOCKED else Level.CONFIRM
        Command.ClearNotifications -> Level.CONFIRM
        is Command.Tap -> if (isBlockedRequest(c.label)) Level.BLOCKED else if (com.ultron.app.screen.AutomationRules.risky(c.label)) Level.CONFIRM else Level.SAFE
        is Command.TypeText -> if (isSensitiveText(c.text) || isBlockedRequest(c.text)) Level.BLOCKED else Level.CONFIRM
        is Command.RoutineSave -> if (isBlockedRequest(c.steps) || isSensitiveText(c.steps)) Level.BLOCKED else Level.SAFE
        is Command.RoutineDelete, is Command.ListClear, is Command.FileRename, Command.FilesOrganize -> Level.CONFIRM
        is Command.FileCreate -> if (isSensitiveText(c.text)) Level.BLOCKED else Level.SAFE
        is Command.ProjectItem -> if (isSensitiveText(c.text)) Level.BLOCKED else Level.SAFE
        is Command.DevAsk -> if (isSensitiveText(c.text) || com.ultron.app.diag.DiagLog.redact(c.text) != c.text) Level.BLOCKED else Level.SAFE
        is Command.DevTask -> if (isSensitiveText(c.text)) Level.BLOCKED else Level.SAFE
        // An objective for SONU Core must never carry passwords/OTPs/card numbers, nor ask for payments or banking.
        is Command.CoreRun -> if (isSensitiveText(c.objective) || isBlockedRequest(c.objective)) Level.BLOCKED else Level.SAFE
        is Command.Research -> if (isSensitiveText(c.topic)) Level.BLOCKED else Level.SAFE
        is Command.Compose -> if (isSensitiveText(c.topic)) Level.BLOCKED else Level.SAFE
        is Command.Translate -> if (isSensitiveText(c.text)) Level.BLOCKED else Level.SAFE
        is Command.ReminderAdd -> if (isSensitiveText(c.text)) Level.BLOCKED else Level.SAFE
        is Command.ListAdd -> if (isSensitiveText(c.item)) Level.BLOCKED else Level.SAFE
        is Command.ExpenseUndo, is Command.MemoryUpdate -> if (c is Command.MemoryUpdate && (isSensitiveText(c.text) || isBlockedRequest(c.text))) Level.BLOCKED else Level.CONFIRM
        is Command.CallNote -> if (isSensitiveText(c.text)) Level.BLOCKED else Level.SAFE
        // A chain is as strict as its strictest step.
        is Command.Chain -> c.steps.map { level(it) }.maxByOrNull { it.ordinal } ?: Level.SAFE
        else -> Level.SAFE
    }

    private val FINANCE_WORDS = listOf(
        "pay", "payment", "upi", "bank", "banking", "wallet", "paytm", "phonepe", "gpay", "google pay", "bhim", "netbanking",
        "credit card", "debit card", "cvv", "loan", "money transfer", "send money", "transfer money", "yono", "imobile",
        "పేమెంట్", "బ్యాంక్", "డబ్బు పంపు", "యూపీఐ",
    )
    private val SECRET_WORDS = listOf(
        "otp", "one time password", "password", "passcode", "pin", "cvv", "verification code", "security code", "2fa",
        "పాస్‌వర్డ్", "పాస్వర్డ్", "ఓటీపీ", "పిన్",
    )

    /** Known payment / banking app packages. Opening these is blocked. */
    val FINANCE_PACKAGES = setOf(
        "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp",
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.snapwork.hdfc", "com.csam.icici.bank.imobile",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.amazon.mShop.android.shopping.pay", "com.mobikwik_new",
        "com.freecharge.android", "com.whatsapp.payments", "com.cred.club", "com.dreamplug.androidapp",
    )

    private fun hasWord(text: String, words: List<String>): Boolean {
        val t = text.lowercase()
        return words.any { w ->
            if (w.all { it.code < 128 }) Regex("(^|[^a-z])" + Regex.escape(w) + "([^a-z]|$)").containsMatchIn(t) else t.contains(w)
        }
    }

    fun isFinanceName(name: String) = hasWord(name, FINANCE_WORDS)

    /**
     * True when [name] is just an app name to open, not a money action or a secret: "phonepe", "google pay", "kotak" are fine;
     * "pay 500 to ravi", "my upi pin", "bank balance" are not.
     */
    fun isAppOpenOnly(name: String): Boolean {
        val n = name.lowercase().trim()
        if (n.isEmpty() || n.length > 40 || Regex("\\d").containsMatchIn(n)) return !hasWord(n, FINANCE_WORDS + SECRET_WORDS)
        if (hasWord(n, SECRET_WORDS) || MONEY_MOVE.containsMatchIn(n)) return false
        return !Regex("\\b(?:send|transfer|balance|statement|account number|money to|pay to|pay my|pay the|pay bill|recharge|check balance)\\b").containsMatchIn(n)
    }

    fun isFinancePackage(pkg: String) = pkg in FINANCE_PACKAGES ||
        Regex("(bank|upi|wallet|\\.pay(ments?)?$|paisa|netbanking)").containsMatchIn(pkg.lowercase())

    /** True if a request is about payments, banking, OTPs or passwords. */
    /** "send 500 to Ravi", "transfer ₹2,000 to my account": moving money, even without a banking word. */
    private val MONEY_MOVE = Regex("(?i)\\b(?:send|transfer|pay|wire)\\s+(?:₹|rs\\.? ?|inr )?\\d[\\d,.]*\\s*(?:k|lakhs?|thousand|rupees?|rs|bucks)?\\s*(?:rupees?\\s+)?to\\b")

    fun isBlockedRequest(text: String) = hasWord(text, FINANCE_WORDS) || hasWord(text, SECRET_WORDS) || MONEY_MOVE.containsMatchIn(text)

    /** True if text looks like an OTP, password or card number, so ULTRON won't read it aloud or send it anywhere. */
    fun isSensitiveText(text: String): Boolean =
        hasWord(text, SECRET_WORDS) ||
            Regex("(^|\\D)\\d{4,8}(\\D|$)").containsMatchIn(text) && hasWord(text, listOf("code", "otp", "verify", "verification", "కోడ్")) ||
            Regex("\\b(?:\\d[ -]?){13,19}\\b").containsMatchIn(text)
}
