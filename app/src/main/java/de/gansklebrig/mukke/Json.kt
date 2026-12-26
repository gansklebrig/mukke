package de.gansklebrig.mukke

/** Kleiner JSON-Leser (ohne Android, damit testbar): Map, List, String, Double, Boolean, null. */
object Json {
    fun lesen(text: String): Any? { val p = Leser(text); val v = p.wert(); p.leer(); if (p.i != text.length) throw IllegalArgumentException("Rest nach JSON"); return v }

    fun text(s: String): String = buildString {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    private class Leser(val s: String) {
        var i = 0; private var tiefe = 0
        fun leer() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun wert(): Any? {
            leer()
            if (i >= s.length) throw IllegalArgumentException("JSON zu Ende")
            return when (val c = s[i]) {
                '{', '[' -> { if (++tiefe > 200) throw IllegalArgumentException("zu tief verschachtelt"); (if (c == '{') objekt() else liste()).also { tiefe-- } }; '"' -> zeichen()
                't' -> wort("true", true); 'f' -> wort("false", false); 'n' -> wort("null", null)
                else -> if (c == '-' || c.isDigit()) zahl() else throw IllegalArgumentException("unerwartet: $c")
            }
        }
        fun wort(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) throw IllegalArgumentException("erwartet $w"); i += w.length; return v }
        fun zahl(): Double { val a = i; i++; while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++; return s.substring(a, i).toDouble() }
        fun zeichen(): String {
            val b = StringBuilder(); i++
            while (true) {
                if (i >= s.length) throw IllegalArgumentException("Text ohne Ende")
                val c = s[i++]
                when (c) {
                    '"' -> return b.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                        'u' -> { b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> b.append(e)
                    }
                    else -> b.append(c)
                }
            }
        }
        fun liste(): List<Any?> {
            val l = ArrayList<Any?>(); i++; leer()
            if (s[i] == ']') { i++; return l }
            while (true) { l += wert(); leer(); val c = s[i++]; if (c == ']') return l; if (c != ',') throw IllegalArgumentException("erwartet ,") }
        }
        fun objekt(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>(); i++; leer()
            if (s[i] == '}') { i++; return m }
            while (true) {
                leer(); val k = zeichen(); leer(); if (s[i++] != ':') throw IllegalArgumentException("erwartet :")
                m[k] = wert(); leer(); val c = s[i++]; if (c == '}') return m; if (c != ',') throw IllegalArgumentException("erwartet ,")
            }
        }
    }
}
