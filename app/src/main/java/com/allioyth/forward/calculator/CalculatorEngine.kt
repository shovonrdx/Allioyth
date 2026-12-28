package com.allioyth.forward.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

sealed class CalcEval {
    data class Value(val value: BigDecimal) : CalcEval()
    data class Error(val message: String) : CalcEval()
    object Empty : CalcEval()
}

/**
 * Pure-Kotlin calculator engine with standard operator precedence.
 * Used by the calculator-disguised launcher screen.
 */
object CalculatorEngine {

    private val MC = MathContext(14, RoundingMode.HALF_UP)
    private val SCI_HIGH = BigDecimal("1E+12")
    private val SCI_LOW = BigDecimal("1E-9")
    private const val MAX_DIGITS_PER_NUMBER = 15

    /** Normalizes display operators to ASCII ones the parser understands. */
    fun normalize(expression: String): String {
        val sb = StringBuilder(expression.length)
        for (ch in expression) {
            when (ch) {
                '×' -> sb.append('*')
                '÷' -> sb.append('/')
                '−', '–', '—' -> sb.append('-')
                '％' -> sb.append('%')
                ' ', ',', '\u00A0' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Evaluates a calculator expression. */
    fun evaluate(rawExpression: String): CalcEval {
        val expr = normalize(rawExpression)
        if (expr.isBlank()) return CalcEval.Empty
        return try {
            val parser = Parser(expr)
            val value = parser.parse()
            if (!parser.atEnd()) return CalcEval.Error("Error")
            CalcEval.Value(value)
        } catch (e: CalcFailure) {
            CalcEval.Error(e.message ?: "Error")
        } catch (e: Exception) {
            CalcEval.Error("Error")
        }
    }

    /** Formats a decimal for display, trimming noise digits and avoiding huge strings. */
    fun format(value: BigDecimal): String {
        if (value.compareTo(BigDecimal.ZERO) == 0) return "0"
        val rounded = value.round(MC).stripTrailingZeros()
        val abs = rounded.abs()
        return if (abs >= SCI_HIGH || abs < SCI_LOW) {
            rounded.toString().replace('E', 'e')
        } else {
            rounded.toPlainString()
        }
    }

    fun isOperandChar(ch: Char): Boolean = ch.isDigit() || ch == '.' || ch == ')' || ch == '%'

    private class CalcFailure(message: String) : RuntimeException(message)

    private class Parser(private val s: String) {
        private var pos = 0

        fun atEnd(): Boolean = pos >= s.length

        fun parse(): BigDecimal = parseExpression()

        private fun parseExpression(): BigDecimal {
            var left = parseTerm()
            while (pos < s.length) {
                val c = s[pos]
                if (c == '+' || c == '-') {
                    pos++
                    val right = parseTerm()
                    left = if (c == '+') left.add(right, MC) else left.subtract(right, MC)
                } else {
                    break
                }
            }
            return left
        }

        private fun parseTerm(): BigDecimal {
            var left = parseUnary()
            while (pos < s.length) {
                val c = s[pos]
                if (c == '*' || c == '/') {
                    pos++
                    val right = parseUnary()
                    left = if (c == '*') {
                        left.multiply(right, MC)
                    } else {
                        if (right.compareTo(BigDecimal.ZERO) == 0) {
                            throw CalcFailure("Can't divide by 0")
                        }
                        left.divide(right, MC)
                    }
                } else {
                    break
                }
            }
            return left
        }

        private fun parseUnary(): BigDecimal {
            if (pos < s.length) {
                val c = s[pos]
                if (c == '+') {
                    pos++
                    return parseUnary()
                }
                if (c == '-') {
                    pos++
                    return parseUnary().negate(MC)
                }
            }
            var value = parsePrimary()
            while (pos < s.length && s[pos] == '%') {
                pos++
                value = value.divide(BigDecimal(100), MC)
            }
            return value
        }

        private fun parsePrimary(): BigDecimal {
            if (pos >= s.length) throw CalcFailure("Error")
            val c = s[pos]
            if (c == '(') {
                pos++
                val value = parseExpression()
                if (pos >= s.length || s[pos] != ')') throw CalcFailure("Error")
                pos++
                return value
            }

            val start = pos
            var dotSeen = false
            var expSeen = false
            while (pos < s.length) {
                val ch = s[pos]
                if (ch.isDigit()) {
                    pos++
                } else if (ch == '.' && !dotSeen && !expSeen) {
                    dotSeen = true
                    pos++
                } else if ((ch == 'e' || ch == 'E') && !expSeen && pos > start) {
                    var j = pos + 1
                    if (j < s.length && (s[j] == '+' || s[j] == '-')) j++
                    if (j < s.length && s[j].isDigit()) {
                        expSeen = true
                        pos = j
                    } else {
                        break
                    }
                } else {
                    break
                }
            }
            if (pos == start) throw CalcFailure("Error")
            val text = s.substring(start, pos)
            if (text == "." || text == "-.") throw CalcFailure("Error")
            return try {
                BigDecimal(text)
            } catch (e: Exception) {
                throw CalcFailure("Error")
            }
        }
    }

    internal fun maxDigitsPerNumber(): Int = MAX_DIGITS_PER_NUMBER
}

/**
 * Input/display state machine for a normal calculator.
 * Keeps just enough state to support live previews, editing and chained equals.
 */
class CalculatorState {

    var expression: String = ""
        private set
    var lastExpression: String = ""
        private set
    var justEvaluated: Boolean = false
        private set
    var errorMessage: String? = null
        private set

    private val operators = "+−×÷"

    fun displayText(): String = when {
        errorMessage != null -> errorMessage!!
        expression.isEmpty() -> "0"
        else -> expression
    }

    fun historyText(): String =
        if (justEvaluated && lastExpression.isNotEmpty()) "$lastExpression =" else ""

    fun previewText(): String? {
        if (justEvaluated || errorMessage != null) return null
        if (!containsOperation(expression)) return null
        return when (val result = CalculatorEngine.evaluate(expression)) {
            is CalcEval.Value -> "= " + CalculatorEngine.format(result.value)
            else -> null
        }
    }

    /** Raw expression when the user is about to evaluate it (used for PIN detection). */
    fun rawExpressionForUnlock(): String? {
        if (justEvaluated || errorMessage != null) return null
        if (expression.isEmpty()) return null
        return expression
    }

    fun containsOperation(): Boolean = containsOperation(expression)

    private fun containsOperation(expr: String): Boolean =
        expr.any { it in operators || it == '%' || it == '(' || it == ')' }

    private fun currentNumberToken(): String {
        var i = expression.length
        while (i > 0) {
            val ch = expression[i - 1]
            if (ch.isDigit() || ch == '.') i-- else break
        }
        return expression.substring(i)
    }

    private fun clearErrorIfNeeded() {
        if (errorMessage != null) clearAll()
    }

    private fun startFresh() {
        expression = ""
        lastExpression = ""
        justEvaluated = false
        errorMessage = null
    }

    fun clearAll() {
        expression = ""
        lastExpression = ""
        justEvaluated = false
        errorMessage = null
    }

    fun pressDigit(digit: Char) {
        if (!digit.isDigit()) return
        if (justEvaluated) startFresh()
        clearErrorIfNeeded()
        if (expression.isEmpty()) {
            expression = digit.toString()
            return
        }
        val last = expression.last()
        if (last == ')' || last == '%') {
            expression += "×$digit"
            return
        }
        val token = currentNumberToken()
        if (token == "0") {
            expression = expression.dropLast(1) + digit
        } else if (token.length >= CalculatorEngine.maxDigitsPerNumber()) {
            return
        } else {
            expression += digit
        }
    }

    fun pressDot() {
        if (justEvaluated) startFresh()
        clearErrorIfNeeded()
        val last = expression.lastOrNull()
        if (last == null || last in operators || last == '(') {
            expression += "0."
            return
        }
        if (last == ')' || last == '%') {
            expression += "×0."
            return
        }
        val token = currentNumberToken()
        if (token.contains('.')) return
        expression += if (token.isEmpty()) "0." else "."
    }

    fun pressOperator(op: Char) {
        if (op !in operators) return
        if (justEvaluated) {
            val base = expression.ifEmpty { "0" }
            justEvaluated = false
            lastExpression = ""
            errorMessage = null
            expression = base + op
            return
        }
        clearErrorIfNeeded()
        if (expression.isEmpty()) {
            if (op == '−') expression = "−"
            return
        }
        val last = expression.last()
        if (last in operators) {
            expression = expression.dropLast(1) + op
            return
        }
        if (last == '(') {
            if (op == '−') expression += op
            return
        }
        if (last == '.') expression = expression.dropLast(1)
        expression += op
    }

    fun pressPercent() {
        if (justEvaluated) {
            val base = expression.ifEmpty { "0" }
            justEvaluated = false
            lastExpression = ""
            errorMessage = null
            expression = base + "%"
            return
        }
        clearErrorIfNeeded()
        val last = expression.lastOrNull() ?: return
        if (last == '%' || last == '(' || last == '.' || last in operators) return
        expression += "%"
    }

    fun pressParenthesis() {
        if (justEvaluated) startFresh()
        clearErrorIfNeeded()
        val last = expression.lastOrNull()
        val open = expression.count { it == '(' }
        val close = expression.count { it == ')' }
        if (last == null || last in operators || last == '(') {
            if (open - close >= 8) return
            expression += "("
        } else if (CalculatorEngine.isOperandChar(last)) {
            if (last == '.' || last == '%') return
            if (open > close) {
                expression += ")"
            } else {
                expression += "×("
            }
        }
    }

    fun pressBackspace() {
        if (errorMessage != null || justEvaluated) {
            clearAll()
            return
        }
        if (expression.isNotEmpty()) {
            expression = expression.dropLast(1)
        }
    }

    fun pressEquals(): CalcEval {
        if (errorMessage != null) {
            clearAll()
            return CalcEval.Empty
        }
        if (expression.isEmpty()) return CalcEval.Empty
        if (justEvaluated) {
            return when (val r = CalculatorEngine.evaluate(expression)) {
                is CalcEval.Value -> r
                else -> r
            }
        }
        val raw = expression
        return when (val result = CalculatorEngine.evaluate(raw)) {
            is CalcEval.Value -> {
                val formatted = CalculatorEngine.format(result.value)
                lastExpression = if (containsOperation(raw)) raw else ""
                expression = formatted
                justEvaluated = true
                errorMessage = null
                result
            }
            is CalcEval.Error -> {
                errorMessage = result.message
                result
            }
            CalcEval.Empty -> result
        }
    }

    fun restoreState(savedExpression: String, savedLastExpression: String, savedJustEvaluated: Boolean) {
        expression = savedExpression
        lastExpression = savedLastExpression
        justEvaluated = savedJustEvaluated
        errorMessage = null
    }
}
