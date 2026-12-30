package com.jarvis.assistant.domain

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.util.Locale

/** Deterministic, bounded arithmetic. No user text is ever evaluated as code. */
object ExactMathEngine {
    private val context = MathContext.DECIMAL128
    private val linearEquation = Regex(
        """^([+-]?(?:\d+(?:\.\d+)?)?)\s*\*?\s*x\s*([+-]\s*\d+(?:\.\d+)?)?\s*=\s*([+-]?\d+(?:\.\d+)?)$""",
        RegexOption.IGNORE_CASE
    )

    data class IntegerAnalysis(
        val number: String,
        val square: String,
        val digitSum: Int,
        val digitCount: Int
    )

    fun analyzeInteger(rawInput: String): IntegerAnalysis? {
        val value = rawInput.trim().replace(",", "").replace("_", "")
        if (!value.matches(Regex("""[+-]?\d{1,100}"""))) return null
        val integer = value.toBigIntegerOrNull() ?: return null
        val digits = integer.abs().toString()
        return IntegerAnalysis(
            number = integer.toString(),
            square = integer.multiply(integer).toString(),
            digitSum = digits.sumOf { it.digitToInt() },
            digitCount = digits.length
        )
    }

    fun evaluate(rawInput: String): String? {
        val raw = rawInput.trim().lowercase(Locale.ROOT).replace(",", "")
        if (raw.isEmpty() || raw.length > 256) return null

        val integer = extractSingleInteger(raw)
        val asksSquare = Regex("""\b(square|squared|murabba)\b""").containsMatchIn(raw) ||
            raw.contains("ka square") || raw.contains("ka murabba")
        val asksDigitSum = Regex("""digit\s*sum|sum\s+of\s+digits|digits?\s+ka\s+sum|adad.*majmooa""").containsMatchIn(raw)
        val asksDigitCount = Regex("""digit\s*count|count\s+digits|number\s+of\s+digits|kitne\s+digits|digits?\s+count""").containsMatchIn(raw)

        if (asksSquare || asksDigitSum || asksDigitCount) {
            val result = analyzeInteger(integer ?: return null) ?: return null
            return when {
                asksSquare && asksDigitSum && asksDigitCount ->
                    "Square: ${result.square}\nDigit sum: ${result.digitSum}\nDigit count: ${result.digitCount}"
                asksSquare -> result.square
                asksDigitSum -> result.digitSum.toString()
                else -> result.digitCount.toString()
            }
        }

        val percent = Regex("""^\s*([+-]?\d+(?:\.\d+)?)\s*(?:%|percent)\s*(?:of|ka|ki)?\s*([+-]?\d+(?:\.\d+)?)\s*[?]?\s*$""")
            .matchEntire(raw)
        if (percent != null) {
            val rate = percent.groupValues[1].toBigDecimalOrNull() ?: return null
            val base = percent.groupValues[2].toBigDecimalOrNull() ?: return null
            return format(rate.multiply(base).divide(BigDecimal("100"), context))
        }

        return evaluateExpressionOrEquation(raw)
    }

    private fun extractSingleInteger(raw: String): String? {
        val matches = Regex("""[+-]?\d{1,100}""").findAll(raw).toList()
        return matches.singleOrNull()?.value
    }

    private fun evaluateExpressionOrEquation(raw: String): String? {
        val equation = linearEquation.matchEntire(raw.replace(" ", ""))
        if (equation != null) {
            val coefficientText = equation.groupValues[1]
            val coefficient = when (coefficientText) {
                "", "+" -> BigDecimal.ONE
                "-" -> BigDecimal.ONE.negate()
                else -> coefficientText.toBigDecimalOrNull() ?: return null
            }
            if (coefficient.compareTo(BigDecimal.ZERO) == 0) return null
            val constant = equation.groupValues[2].replace(" ", "").ifEmpty { "0" }.toBigDecimalOrNull() ?: return null
            val rhs = equation.groupValues[3].toBigDecimalOrNull() ?: return null
            return "x = ${format(rhs.subtract(constant).divide(coefficient, context))}"
        }

        val expression = raw
            .replace(Regex("""^(?:what\s+is|whats|calculate|calc|solve|compute|hisab)\s+"""), "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace(Regex("""(?<=\d)\s*x\s*(?=\d)"""), "*")
            .replace(Regex("""\s+"""), "")
            .trimEnd('=', '?')

        if (expression.length !in 1..256) return null
        if (!expression.any { it in "+-*/%^" }) return null
        if (!expression.all { it in "0123456789+-*/%^()." }) return null
        if (Regex("""(?:\+\+|--|[+\-*/%^][+*/%^])""").containsMatchIn(expression)) return null
        if (expression.startsWith("+") && expression.count { it == '+' } == 1 &&
            !expression.any { it in "-*/%^(" }) return null

        val result = SafeDecimalParser(expression).parse() ?: return null
        return format(result)
    }

    private fun format(value: BigDecimal): String {
        val normalized = value.stripTrailingZeros()
        return if (normalized.compareTo(BigDecimal.ZERO) == 0) "0" else normalized.toPlainString()
    }

    private class SafeDecimalParser(private val input: String) {
        private var position = 0

        fun parse(): BigDecimal? {
            return try {
                val result = parseExpression() ?: return null
                if (position == input.length) result else null
            } catch (_: ArithmeticException) {
                null
            } catch (_: NumberFormatException) {
                null
            }
        }

        private fun parseExpression(): BigDecimal? {
            var left = parseTerm() ?: return null
            while (position < input.length && (input[position] == '+' || input[position] == '-')) {
                val operator = input[position++]
                val right = parseTerm() ?: return null
                left = if (operator == '+') left.add(right) else left.subtract(right)
            }
            return left
        }

        private fun parseTerm(): BigDecimal? {
            var left = parsePower() ?: return null
            while (position < input.length && input[position] in "*/%") {
                val operator = input[position++]
                val right = parsePower() ?: return null
                if (right.compareTo(BigDecimal.ZERO) == 0) return null
                left = when (operator) {
                    '*' -> left.multiply(right)
                    '/' -> left.divide(right, ExactMathEngine.context)
                    else -> left.remainder(right)
                }
            }
            return left
        }

        private fun parsePower(): BigDecimal? {
            val base = parseFactor() ?: return null
            if (position >= input.length || input[position] != '^') return base
            position++
            val exponent = parseFactor()?.toBigIntegerExact()?.intValueExact() ?: return null
            if (exponent !in -100..100) return null
            return if (exponent >= 0) {
                base.pow(exponent, ExactMathEngine.context)
            } else {
                if (base.compareTo(BigDecimal.ZERO) == 0) null
                else BigDecimal.ONE.divide(base.pow(-exponent, ExactMathEngine.context), ExactMathEngine.context)
            }
        }

        private fun parseFactor(): BigDecimal? {
            if (position >= input.length) return null
            return when (input[position]) {
                '+' -> {
                    position++
                    parseFactor()
                }
                '-' -> {
                    position++
                    parseFactor()?.negate()
                }
                '(' -> {
                    position++
                    val inner = parseExpression() ?: return null
                    if (position >= input.length || input[position] != ')') return null
                    position++
                    inner
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): BigDecimal? {
            val start = position
            var decimalSeen = false
            while (position < input.length) {
                val character = input[position]
                when {
                    character in '0'..'9' -> position++
                    character == '.' && !decimalSeen -> {
                        decimalSeen = true
                        position++
                    }
                    else -> break
                }
            }
            if (position == start || input.substring(start, position) == ".") return null
            return input.substring(start, position).toBigDecimalOrNull()
        }
    }
}
