package com.ultron.app.apps

/**
 * The app library behind the category bar: automatic categories, favourites, your own category choices and folders,
 * search and sorting. Pure Kotlin, unit-tested. Apps are (label, package) pairs discovered from Android's launcher list.
 */
object AppLibraryRules {
    data class App(val label: String, val pkg: String)

    /** Built-in categories, in bar order. "All", "Recent" and "Favourites" are special. */
    val CATEGORIES = listOf(
        "All Apps", "Favourites", "Recent", "Social", "Communication", "Games", "Banking", "Shopping", "Entertainment", "Music", "Video",
        "Productivity", "Education", "Travel", "Food & Grocery", "Finance", "Tools", "Photography", "AI", "System",
    )
    const val ALL = "All Apps"
    const val FAVOURITES = "Favourites"
    const val RECENT = "Recent"

    /** Your choices, saved on the phone. [moved]: package → categories you picked (replaces the automatic ones). */
    data class State(
        val favourites: Set<String> = emptySet(),
        val moved: Map<String, Set<String>> = emptyMap(),
        val folders: Map<String, Set<String>> = emptyMap(),
        val recent: List<String> = emptyList(),
    )

    private class Rule(val cat: String, val pkg: Regex, val label: Regex)
    private fun r(cat: String, pkg: String, label: String) = Rule(cat, Regex(pkg, RegexOption.IGNORE_CASE), Regex(label, RegexOption.IGNORE_CASE))

    private val RULES = listOf(
        r("Social", "instagram|facebook|snapchat|twitter|com\\.x\\.|linkedin|clubhouse|zepeto|sharechat|moj|threads|reddit|pinterest|tumblr|discord", "\\b(instagram|facebook|snapchat|linkedin|threads|reddit|pinterest|social)\\b"),
        r("Communication", "whatsapp|telegram|messaging|\\.mms|dialer|contacts|tachyon|\\.gm$|truecaller|signal|skype|zoom|teams|orca|\\.meet|incallui", "\\b(whatsapp|wa business|messages|phone|contacts|gmail|mail|meet|duo|truecaller|telegram|signal|zoom|messenger)\\b"),
        r("Games", "game|games|\\.king\\.|candycrush|pubg|bgmi|garena|freefire|mahjong|juggle|bubble|tiletrip|citychase|mower|ludo|chess|puzzle|\\.ffi$", "\\b(game|games|candy|crush|pubg|free fire|ludo|chess|puzzle|mahjong|bubble|racing)\\b"),
        r("Banking", "bank|sbi|hdfc|icici|axis|kotak|yono|imobile|pnb|canara|baroda|idfc|indusind|federal", "\\b(bank|banking|sbi|hdfc|icici|axis|kotak|yono|811)\\b"),
        r("Finance", "phonepe|paytm|paisa|bhim|upi|wallet|mobikwik|cred|groww|zerodha|kite|upstox|money|loan|finshell|pokket|salaryse|snapmint|rupicard|citruspay|ltfs|navi|\\.pay", "\\b(pay|paytm|phonepe|wallet|money|loan|invest|stocks|mutual|credit|finance|upi|cash)\\b"),
        r("Shopping", "amazon|flipkart|meesho|myntra|ajio|nykaa|snapdeal|store|shopping|jiomart|bigbasket|tatacliq|cashify|reglobe", "\\b(shop|shopping|store|amazon|flipkart|meesho|myntra|mart|bazaar|market)\\b"),
        r("Food & Grocery", "zomato|swiggy|blinkit|grofers|zepto|bigbasket|dunzo|instamart|dominos|mcdonald|kfc", "\\b(zomato|swiggy|blinkit|zepto|food|grocery|bigbasket|pizza)\\b"),
        r("Music", "spotify|music|gaana|saavn|wynk|soundcloud|fmradio|audible|podcast", "\\b(spotify|music|gaana|saavn|wynk|radio|podcast|songs)\\b"),
        r("Video", "youtube(?!\\.music)|netflix|hotstar|primevideo|jiocinema|sonyliv|zee5|mxplayer|vlc|\\.video|videos|\\.vlog", "\\b(youtube|netflix|hotstar|prime video|jiocinema|video|videos|tv|movies)\\b"),
        r("Entertainment", "netflix|hotstar|primevideo|jiocinema|sonyliv|zee5|youtube|spotify|games|moj|josh|bookmyshow", "\\b(netflix|hotstar|youtube|tv|movies|entertainment|fun)\\b"),
        r("Productivity", "docs|drive|sheets|slides|office|notes|\\.note$|calendar|keep|todo|tasks|onenote|notion|evernote|outlook|github|termux|ide|editor", "\\b(docs|drive|notes|calendar|keep|office|tasks|to-?do|notion|github|termux|editor)\\b"),
        r("Education", "duolingo|byjus|unacademy|coursera|udemy|khan|vedantu|physicswallah|classroom|education|learn", "\\b(learn|education|classroom|duolingo|course|study|school)\\b"),
        r("Travel", "maps|uber|ola|rapido|redbus|irctc|makemytrip|goibibo|airbnb|booking|indigo|cleartrip|parivahan|porter|roaming", "\\b(maps|uber|ola|rapido|travel|trip|train|flight|bus|cab|taxi)\\b"),
        r("Photography", "camera|gallery|photos|lens|snapseed|picsart|lightroom|vsco|canva|magicstudio|over\\.editor|whisk", "\\b(camera|gallery|photos|lens|photo|editor|studio)\\b"),
        r("AI", "openai|chatgpt|anthropic|claude|bard|gemini|deepseek|kimi|perplexity|copilot|jarvis|aiassistant|fiesta\\.ai|sarvam|indus", "\\b(chatgpt|claude|gemini|deepseek|kimi|perplexity|copilot|ai|assistant)\\b"),
        r("Tools", "calculator|clock|alarm|compass|recorder|filemanager|\\.files|zarchiver|scan|authenticator|torch|flashlight|weather|backup|phonemanager|onekeylockscreen|fdroid|safetyhub|adm$|chromecast|\\.stk$|softonic", "\\b(calculator|clock|compass|recorder|files|file manager|scanner|weather|authenticator|backup|tools?|cleaner)\\b"),
        r("System", "^com\\.android\\.|^com\\.oplus\\.|^com\\.coloros\\.|^com\\.heytap\\.|settings|vending|googlequicksearchbox|^com\\.google\\.android\\.apps\\.subscriptions", "\\b(settings|play store|app market|google|system|themes?)\\b"),
    )

    /** Automatic categories for one app (may be several; "Tools" if nothing else fits). */
    fun autoCategories(a: App): Set<String> {
        val out = RULES.filter { it.pkg.containsMatchIn(a.pkg) || it.label.containsMatchIn(a.label) }.map { it.cat }.toMutableSet()
        // Banking apps are also finance; a system app with another clear role is shown there (Camera → Photography too).
        if ("Banking" in out) out += "Finance"
        if (out.isEmpty()) out += "Tools"
        return out
    }

    fun categoriesOf(a: App, s: State): Set<String> = s.moved[a.pkg] ?: autoCategories(a)

    private fun sorted(l: List<App>) = l.sortedWith(compareBy({ it.label.lowercase() }, { it.pkg }))

    /** The apps shown for a category or one of your folders. Sorted A–Z; "Recent" newest first. */
    fun appsIn(category: String, apps: List<App>, s: State): List<App> {
        val byPkg = apps.associateBy { it.pkg }
        return when (category) {
            ALL -> sorted(apps)
            FAVOURITES -> sorted(apps.filter { it.pkg in s.favourites })
            RECENT -> s.recent.mapNotNull { byPkg[it] }
            in s.folders -> sorted(s.folders[category].orEmpty().mapNotNull { byPkg[it] })
            else -> sorted(apps.filter { category in categoriesOf(it, s) })
        }
    }

    /** Search by label (and package words), best matches first. */
    fun search(query: String, apps: List<App>): List<App> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return sorted(apps)
        return apps.mapNotNull { a ->
            val l = a.label.lowercase()
            val score = when {
                l == q -> 0
                l.startsWith(q) -> 1
                l.split(' ').any { it.startsWith(q) } -> 2
                l.contains(q) -> 3
                q.length >= 3 && a.pkg.lowercase().contains(q) -> 4
                else -> -1
            }
            if (score < 0) null else a to score
        }.sortedWith(compareBy({ it.second }, { it.first.label.lowercase() })).map { it.first }
    }

    /** Category chips with counts: built-ins that have apps (All/Favourites/Recent always), then your folders. */
    fun bar(apps: List<App>, s: State): List<Pair<String, Int>> =
        CATEGORIES.map { it to appsIn(it, apps, s).size }.filter { it.second > 0 || it.first in setOf(ALL, FAVOURITES, RECENT) } +
            s.folders.keys.sorted().map { it to appsIn(it, apps, s).size }

    // ---------- your changes ----------
    fun toggleFavourite(s: State, pkg: String) = s.copy(favourites = if (pkg in s.favourites) s.favourites - pkg else s.favourites + pkg)

    /** Puts an app in exactly [category] (your choice wins over the automatic one). */
    fun moveTo(s: State, pkg: String, category: String) = s.copy(moved = s.moved + (pkg to setOf(category)))
    fun resetCategory(s: State, pkg: String) = s.copy(moved = s.moved - pkg)

    fun validFolderName(name: String): String? = name.trim().replace(Regex("\\s+"), " ").take(24)
        .takeIf { it.isNotEmpty() && it !in CATEGORIES && !it.contains('|') && !it.contains('\n') && !it.contains('=') }

    fun createFolder(s: State, name: String): State? = validFolderName(name)?.let { n -> if (n in s.folders || s.folders.size >= 20) null else s.copy(folders = s.folders + (n to emptySet())) }
    fun deleteFolder(s: State, name: String) = s.copy(folders = s.folders - name)
    fun addToFolder(s: State, folder: String, pkg: String) = if (folder !in s.folders) s else s.copy(folders = s.folders + (folder to (s.folders[folder].orEmpty() + pkg)))
    fun removeFromFolder(s: State, folder: String, pkg: String) = if (folder !in s.folders) s else s.copy(folders = s.folders + (folder to (s.folders[folder].orEmpty() - pkg)))

    /** You opened [pkg]: newest first, at most 12, no duplicates. */
    fun opened(s: State, pkg: String) = s.copy(recent = (listOf(pkg) + s.recent.filter { it != pkg }).take(12))

    /** Drops packages that are no longer installed. */
    fun prune(s: State, installed: Set<String>) = State(
        s.favourites.filter { it in installed }.toSet(), s.moved.filterKeys { it in installed },
        s.folders.mapValues { (_, v) -> v.filter { it in installed }.toSet() }, s.recent.filter { it in installed },
    )

    // ---------- saving (one text value; package names never contain | = or newlines) ----------
    fun encode(s: State): String = buildString {
        append("fav=").append(s.favourites.sorted().joinToString("|")).append('\n')
        append("recent=").append(s.recent.joinToString("|")).append('\n')
        s.moved.toSortedMap().forEach { (k, v) -> append("move=").append(k).append('|').append(v.sorted().joinToString("|")).append('\n') }
        s.folders.toSortedMap().forEach { (k, v) -> append("folder=").append(k).append('|').append(v.sorted().joinToString("|")).append('\n') }
    }

    fun decode(text: String?): State {
        if (text.isNullOrBlank()) return State()
        var fav = emptySet<String>(); var recent = emptyList<String>()
        val moved = mutableMapOf<String, Set<String>>(); val folders = mutableMapOf<String, Set<String>>()
        text.lineSequence().forEach { line ->
            val (k, v) = line.split("=", limit = 2).let { if (it.size == 2) it[0] to it[1] else return@forEach }
            val parts = v.split('|').filter { it.isNotEmpty() }
            when (k) {
                "fav" -> fav = parts.toSet()
                "recent" -> recent = parts
                "move" -> if (parts.size >= 2) moved[parts[0]] = parts.drop(1).toSet()
                "folder" -> if (parts.isNotEmpty()) folders[parts[0]] = parts.drop(1).toSet()
            }
        }
        return State(fav, moved, folders, recent)
    }
}
