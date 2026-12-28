package com.allioyth.forward

import com.allioyth.forward.calculator.CalcEval
import com.allioyth.forward.calculator.CalculatorEngine
import com.allioyth.forward.calculator.CalculatorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {

    private fun eval(expr: String): String {
        val result = CalculatorEngine.evaluate(expr)
        assertTrue("Expected value for $expr but got $result", result is CalcEval.Value)
        return CalculatorEngine.format((result as CalcEval.Value).value)
    }

    @Test
    fun precedenceIsStandard() {
        assertEquals("14", eval("2+3×4"))
        assertEquals("20", eval("(2+3)×4"))
        assertEquals("10", eval("20÷2"))
        assertEquals("1", eval("5−4"))
    }

    @Test
    fun decimalsArePrecise() {
        assertEquals("0.3", eval("0.1+0.2"))
        assertEquals("0.75", eval("1.5×0.5"))
        assertEquals("0.5", eval(".5"))
        assertEquals("12.75", eval("12.5+0.25"))
    }

    @Test
    fun divisionRoundsCleanly() {
        assertEquals("0.33333333333333", eval("1÷3"))
        assertEquals("0.66666666666667", eval("2÷3"))
    }

    @Test
    fun divisionByZeroShowsError() {
        val result = CalculatorEngine.evaluate("5÷0")
        assertTrue(result is CalcEval.Error)
        assertEquals("Can't divide by 0", (result as CalcEval.Error).message)
    }

    @Test
    fun percentIsPostfixHundredth() {
        assertEquals("0.5", eval("50%"))
        assertEquals("20", eval("200×10%"))
        assertEquals("0.0025", eval("25%%"))
    }

    @Test
    fun unaryMinusAndNestedParenthesesWork() {
        assertEquals("-3", eval("−5+2"))
        assertEquals("7", eval("2×(3+0.5)"))
        assertEquals("5", eval("10÷(3−1)"))
    }

    @Test
    fun malformedExpressionsReturnError() {
        assertTrue(CalculatorEngine.evaluate("5+") is CalcEval.Error)
        assertTrue(CalculatorEngine.evaluate("(1+2") is CalcEval.Error)
        assertTrue(CalculatorEngine.evaluate("1+2)") is CalcEval.Error)
        assertTrue(CalculatorEngine.evaluate("") is CalcEval.Empty)
    }

    @Test
    fun largeAndSmallNumbersUseScientificNotationAndRoundTrip() {
        assertEquals("1e+12", eval("1000000000000"))
        assertEquals("2e+12", eval("1e+12+1e+12"))
        assertEquals("1e-10", eval("0.0000000001"))
    }

    @Test
    fun stateBuildsAndEvaluatesExpression() {
        val state = CalculatorState()
        assertEquals("0", state.displayText())

        state.pressDigit('1')
        state.pressDigit('2')
        assertEquals("12", state.displayText())

        state.pressOperator('+')
        state.pressDigit('3')
        assertEquals("12+3", state.displayText())
        assertEquals("= 15", state.previewText())

        state.pressEquals()
        assertEquals("15", state.displayText())
        assertEquals("12+3 =", state.historyText())
        assertTrue(state.justEvaluated)
        assertNull(state.previewText())
    }

    @Test
    fun leadingZeroAndDotRulesBehaveLikeNormalCalculator() {
        val state = CalculatorState()
        state.pressDigit('0')
        state.pressDigit('0')
        state.pressDigit('5')
        assertEquals("5", state.displayText())

        state.pressDot()
        state.pressDigit('2')
        state.pressDot()
        state.pressDigit('5')
        assertEquals("5.25", state.displayText())

        state.clearAll()
        state.pressDot()
        assertEquals("0.", state.displayText())
        state.pressDigit('4')
        assertEquals("0.4", state.displayText())
    }

    @Test
    fun operatorReplacementAndBackspaceWork() {
        val state = CalculatorState()
        state.pressDigit('8')
        state.pressOperator('+')
        state.pressOperator('×')
        assertEquals("8×", state.displayText())

        state.pressDigit('2')
        assertEquals("8×2", state.displayText())
        state.pressBackspace()
        assertEquals("8×", state.displayText())
        state.pressDigit('4')
        state.pressEquals()
        assertEquals("32", state.displayText())
    }

    @Test
    fun digitsAfterEqualsStartFreshButOperatorContinuesResult() {
        val state = CalculatorState()
        state.pressDigit('2')
        state.pressOperator('+')
        state.pressDigit('2')
        state.pressEquals()
        assertEquals("4", state.displayText())

        state.pressOperator('×')
        assertEquals("4×", state.displayText())
        state.pressDigit('3')
        state.pressEquals()
        assertEquals("12", state.displayText())

        state.pressDigit('9')
        assertEquals("9", state.displayText())
        assertFalse(state.justEvaluated)
    }

    @Test
    fun errorResetsOnNextInput() {
        val state = CalculatorState()
        state.pressDigit('5')
        state.pressOperator('÷')
        state.pressDigit('0')
        state.pressEquals()
        assertEquals("Can't divide by 0", state.displayText())

        state.pressDigit('7')
        assertEquals("7", state.displayText())
        assertNull(state.errorMessage)
    }

    @Test
    fun pureDigitsExposeUnlockCandidateOnlyWhileEditing() {
        val state = CalculatorState()
        for (ch in "1234") state.pressDigit(ch)
        assertEquals("1234", state.rawExpressionForUnlock())

        state.pressEquals()
        assertEquals("1234", state.displayText())
        assertTrue(state.justEvaluated)
        assertNull(state.rawExpressionForUnlock())
    }

    @Test
    fun expressionWithOperatorIsNotAnUnlockCandidate() {
        val state = CalculatorState()
        for (ch in "12") state.pressDigit(ch)
        state.pressOperator('+')
        for (ch in "34") state.pressDigit(ch)
        assertNotNull(state.rawExpressionForUnlock())
        assertTrue(state.containsOperation())
        assertEquals("12+34", state.rawExpressionForUnlock())
    }

    @Test
    fun parenthesesButtonSmartlyBalances() {
        val state = CalculatorState()
        state.pressParenthesis()
        state.pressDigit('2')
        state.pressOperator('+')
        state.pressDigit('3')
        state.pressParenthesis()
        assertEquals("(2+3)", state.displayText())
        state.pressEquals()
        assertEquals("5", state.displayText())

        state.clearAll()
        state.pressDigit('2')
        state.pressParenthesis()
        assertEquals("2×(", state.displayText())
    }
}
