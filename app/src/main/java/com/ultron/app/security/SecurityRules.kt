package com.ultron.app.security

import java.net.URI

/** Security guardian (Feature 19). Pure Kotlin, unit-tested. Offline: nothing is sent to check a link. */
object SecurityRules {
    enum class Risk { LOW, MEDIUM, HIGH }
    data class Verdict(val risk: Risk, val host: String, val reasons: List<String>)

    private val SHORTENERS = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "rb.gy", "ow.ly", "shorturl.at", "tiny.cc", "s.id", "rebrand.ly")
    private val RISKY_TLDS = setOf("xyz", "top", "tk", "ml", "ga", "cf", "gq", "zip", "mov", "click", "link", "work", "rest", "cam", "buzz", "icu", "sbs", "cfd", "lol")
    private val BRANDS = mapOf(
        "paytm" to "paytm.com", "phonepe" to "phonepe.com", "sbi" to "sbi.co.in|onlinesbi.sbi|sbi.bank.in", "onlinesbi" to "onlinesbi.sbi", "hdfc" to "hdfcbank.com",
        "icici" to "icicibank.com", "axis" to "axisbank.com", "amazon" to "amazon.in", "flipkart" to "flipkart.com", "google" to "google.com",
        "whatsapp" to "whatsapp.com", "facebook" to "facebook.com", "instagram" to "instagram.com", "irctc" to "irctc.co.in",
        "incometax" to "incometax.gov.in", "aadhaar" to "uidai.gov.in", "uidai" to "uidai.gov.in", "npci" to "npci.org.in", "gpay" to "pay.google.com",
    )
    private val BAIT = Regex("(?i)(kyc|verify|verification|update[-_]?account|login|signin|sign-in|suspend|blocked|reward|prize|lottery|free[-_]?gift|claim|refund|bonus|otp|password|wallet|unlock)")

    /** Extracts the first link from spoken or copied text ("check example dot com" → example.com). */
    fun findLink(text: String): String? {
        val t = text.trim().replace(Regex("\\s+dot\\s+", RegexOption.IGNORE_CASE), ".").replace(Regex("\\s+slash\\s+", RegexOption.IGNORE_CASE), "/")
        return Regex("(?i)\\b((?:https?://)?(?:[a-z0-9-]+\\.)+[a-z]{2,}(?::\\d+)?(?:/[^\\s]*)?|https?://\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d+)?(?:/[^\\s]*)?)").find(t)?.value
    }

    fun check(raw: String): Verdict {
        val url = if (raw.contains("://")) raw.trim() else "https://${raw.trim()}"
        val uri = try { URI(url.replace(" ", "%20")) } catch (_: Exception) { return Verdict(Risk.HIGH, raw, listOf("it isn't a valid web address")) }
        val host = (uri.host ?: uri.rawAuthority?.substringAfterLast('@') ?: "").lowercase().removePrefix("www.")
        if (host.isEmpty()) return Verdict(Risk.HIGH, raw, listOf("it has no proper website name"))
        var score = 0
        val why = mutableListOf<String>()
        fun add(points: Int, reason: String) { score += points; why += reason }
        if (uri.scheme.equals("http", true)) add(1, "it isn't encrypted (http, not https)")
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host)) add(3, "it uses a raw IP address instead of a name")
        if (host.split('.').any { it.startsWith("xn--") }) add(3, "it uses look-alike letters (punycode)")
        if (url.substringBefore('?').contains('@')) add(3, "it hides the real address after an '@'")
        if (host in SHORTENERS) add(2, "it's a short link that hides where it goes")
        val tld = host.substringAfterLast('.')
        if (tld in RISKY_TLDS) add(2, "it ends in .$tld, often used by scam sites")
        if (host.count { it == '.' } >= 4) add(1, "it has many sub-domains")
        if (host.count { it == '-' } >= 3) add(1, "its name has many hyphens")
        BRANDS.forEach { (brand, officials) ->
            val labels = host.replace('-', '.').split('.').dropLast(1)   // the ending (.com, .sbi) isn't a mention
            val mentions = labels.any { it == brand || it.startsWith(brand) && it.length <= brand.length + 6 }
            val ok = officials.split('|').any { host == it || host.endsWith(".$it") }
            if (mentions && !ok) add(3, "it mentions $brand but isn't ${officials.substringBefore('|')}")
        }
        if (BAIT.containsMatchIn(url)) add(1, "it uses words like KYC, verify, reward or login that scammers use")
        if (url.length > 160) add(1, "it's unusually long")
        val risk = when { score >= 3 -> Risk.HIGH; score >= 1 -> Risk.MEDIUM; else -> Risk.LOW }
        return Verdict(risk, host, why.distinct())
    }

    fun verdictText(v: Verdict, te: Boolean): String = when (v.risk) {
        Risk.HIGH -> (if (te) "⚠ ${v.host} ప్రమాదకరంగా కనిపిస్తోంది: " else "⚠ ${v.host} looks DANGEROUS: ") + v.reasons.joinToString("; ") +
            (if (te) ". తెరవకండి, OTP/పాస్‌వర్డ్ ఇవ్వకండి." else ". Don't open it and never enter OTPs, PINs or passwords there.")
        Risk.MEDIUM -> (if (te) "${v.host} జాగ్రత్త: " else "Be careful with ${v.host}: ") + v.reasons.joinToString("; ") +
            (if (te) "." else ". Open it only if you trust who sent it.")
        Risk.LOW -> if (te) "${v.host} లో స్పష్టమైన హెచ్చరికలు కనపడలేదు. అయినా OTP ఎవరికీ ఇవ్వకండి." else
            "${v.host}: no obvious warning signs. This is an offline check, not a guarantee — still never share OTPs."
    }

    /** Permission/access changes since the last check, e.g. "Contacts: turned ON". */
    fun changes(old: Map<String, Boolean>, now: Map<String, Boolean>, te: Boolean): List<String> =
        now.keys.sorted().mapNotNull { k ->
            val was = old[k] ?: return@mapNotNull null
            val is_ = now[k] ?: return@mapNotNull null
            if (was == is_) null else "$k: " + if (is_) (if (te) "ఆన్ అయింది" else "turned ON") else (if (te) "ఆఫ్ అయింది" else "turned OFF")
        }

    fun encode(m: Map<String, Boolean>) = m.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${if (it.value) 1 else 0}" }
    fun decode(s: String): Map<String, Boolean> = s.split(';').mapNotNull { p -> p.split('=').takeIf { it.size == 2 }?.let { it[0] to (it[1] == "1") } }.toMap()

    val TIPS = listOf(
        "Never share an OTP, UPI PIN or password — banks and ULTRON will never ask for them.",
        "To RECEIVE money you never need to enter your UPI PIN. A 'collect request' asking for your PIN is a scam.",
        "Install apps only from the Play Store, and keep Play Protect on.",
        "Be careful with links in SMS or WhatsApp about KYC, prizes, refunds or blocked accounts.",
        "Check ULTRON's access in Settings → Security; turn off anything you don't use.",
        "Use a screen lock, and keep Android updated.",
        "If something feels wrong, say \"emergency stop\": ULTRON stops listening and controlling the phone at once.",
    )
}
