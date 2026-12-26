package com.dheena.julie.brain

object ArithmeticEvaluator {

    private val exprRegex = Regex(
        "(?i)(?:calculate|calc|solve|what\\s+is|whats|what's|evlo)?\\s*([-+0-9.*/()%\\s]{3,60})\\s*\\??"
    )

    fun tryEvaluate(input: String?): Double? {
        if (input == null) return null
        val match = exprRegex.matchEntire(input.trim()) ?: return null
        val expr = match.groupValues[1].replace(Regex("\\s+"), "")
        if (!expr.contains(Regex("[+*/%-]")) || !expr.contains(Regex("\\d"))) return null
        if (expr.matches(Regex("^-?\\d+(?:\\.\\d+)?$"))) return null
        return try {
            val parser = Parser(expr)
            val result = parser.parseExpression()
            if (parser.pos != expr.length || result.isNaN() || result.isInfinite()) null else result
        } catch (_: Exception) {
            null
        }
    }

    fun formatResult(value: Double): String {
        return if (kotlin.math.abs(value - kotlin.math.round(value)) < 1e-9) {
            kotlin.math.round(value).toLong().toString()
        } else {
            String.format(java.util.Locale.ENGLISH, "%.4f", value).trimEnd('0').trimEnd('.')
        }
    }

    private class Parser(private val s: String) {
        var pos = 0

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                val op = s[pos]
                if (op == '+' || op == '-') {
                    pos++
                    val rhs = parseTerm()
                    x = if (op == '+') x + rhs else x - rhs
                } else {
                    break
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < s.length) {
                val op = s[pos]
                if (op == '*' || op == '/' || op == '%') {
                    pos++
                    val rhs = parseFactor()
                    x = when (op) {
                        '*' -> x * rhs
                        '/' -> {
                            require(rhs != 0.0)
                            x / rhs
                        }
                        else -> {
                            require(rhs != 0.0)
                            x % rhs
                        }
                    }
                } else {
                    break
                }
            }
            return x
        }

        private fun parseFactor(): Double {
            if (pos < s.length && s[pos] == '+') {
                pos++
                return parseFactor()
            }
            if (pos < s.length && s[pos] == '-') {
                pos++
                return -parseFactor()
            }
            if (pos < s.length && s[pos] == '(') {
                pos++
                val x = parseExpression()
                require(pos < s.length && s[pos] == ')')
                pos++
                return x
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                pos++
            }
            require(start < pos)
            return s.substring(start, pos).toDouble()
        }
    }
}
