package com.ultron.app.sonucore

/**
 * A small, strict JSON reader/writer for SONU Core replies. Pure Kotlin (no org.json), so the bridge can be unit-tested on
 * the JVM and run against a real Core server. Objects become Map<String, Any?>, arrays List<Any?>, numbers Double.
 */
object MiniJson {
    class ParseError(msg: String) : Exception(msg)

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.ws()
        val v = p.value(0)
        p.ws()
        if (p.i != text.length) throw ParseError("trailing data at ${p.i}")
        return v
    }

    fun quote(s: String): String {
        val b = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> b.append("\\\"")
            c == '\\' -> b.append("\\\\")
            c == '\n' -> b.append("\\n")
            c == '\r' -> b.append("\\r")
            c == '\t' -> b.append("\\t")
            c < ' ' -> b.append("\\u%04x".format(c.code))
            else -> b.append(c)
        }
        return b.append('"').toString()
    }

    /** Writes maps, lists, strings, numbers, booleans and null. */
    fun write(v: Any?): String = when (v) {
        null -> "null"
        is String -> quote(v)
        is Boolean -> v.toString()
        is Int, is Long -> v.toString()
        is Number -> v.toDouble().let { if (it == Math.floor(it) && !it.isInfinite() && Math.abs(it) < 1e15) it.toLong().toString() else it.toString() }
        is Map<*, *> -> v.entries.joinToString(",", "{", "}") { quote(it.key.toString()) + ":" + write(it.value) }
        is List<*> -> v.joinToString(",", "[", "]") { write(it) }
        else -> quote(v.toString())
    }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }
        fun value(depth: Int): Any? {
            if (depth > 64) throw ParseError("too deep")
            if (i >= s.length) throw ParseError("unexpected end")
            return when (s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> num()
            }
        }
        fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) throw ParseError("bad literal at $i"); i += w.length; return v }
        fun num(): Double {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(st, i).toDoubleOrNull() ?: throw ParseError("bad number at $st")
        }
        fun str(): String {
            i++ // opening quote
            val b = StringBuilder()
            while (true) {
                if (i >= s.length) throw ParseError("unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return b.toString()
                    '\\' -> {
                        if (i >= s.length) throw ParseError("bad escape")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> b.append(e)
                            'n' -> b.append('\n')
                            'r' -> b.append('\r')
                            't' -> b.append('\t')
                            'b' -> b.append('\b')
                            'f' -> b.append('\u000c')
                            'u' -> { if (i + 4 > s.length) throw ParseError("bad \\u"); b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> throw ParseError("bad escape \\$e")
                        }
                    }
                    else -> b.append(c)
                }
            }
        }
        fun obj(depth: Int): Map<String, Any?> {
            i++
            val m = LinkedHashMap<String, Any?>()
            ws()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') throw ParseError("expected key at $i")
                val k = str()
                ws(); if (i >= s.length || s[i] != ':') throw ParseError("expected : at $i"); i++
                ws(); m[k] = value(depth + 1); ws()
                if (i >= s.length) throw ParseError("unterminated object")
                if (s[i] == ',') { i++; continue }
                if (s[i] == '}') { i++; return m }
                throw ParseError("expected , or } at $i")
            }
        }
        fun arr(depth: Int): List<Any?> {
            i++
            val l = ArrayList<Any?>()
            ws()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                ws(); l.add(value(depth + 1)); ws()
                if (i >= s.length) throw ParseError("unterminated array")
                if (s[i] == ',') { i++; continue }
                if (s[i] == ']') { i++; return l }
                throw ParseError("expected , or ] at $i")
            }
        }
    }
}

internal fun Map<*, *>.str(k: String): String? = this[k] as? String
internal fun Map<*, *>.int(k: String): Int = (this[k] as? Number)?.toInt() ?: 0
internal fun Map<*, *>.obj(k: String): Map<*, *>? = this[k] as? Map<*, *>
internal fun Map<*, *>.list(k: String): List<*> = this[k] as? List<*> ?: emptyList<Any?>()
