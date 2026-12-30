package com.jarvis.assistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExactMathEngineTest {
    @Test fun exactLargeIntegerRegression() {
        val result = ExactMathEngine.analyzeInteger("98765432123456789")
        assertNotNull(result)
        assertEquals("9754610582533150213077274750190521", result!!.square)
        assertEquals(89, result.digitSum)
        assertEquals(17, result.digitCount)
    }

    @Test fun squareAndDigitCommandsAreDeterministic() {
        assertEquals("9754610582533150213077274750190521", ExactMathEngine.evaluate("square of 98765432123456789"))
        assertEquals("89", ExactMathEngine.evaluate("digit sum of 98765432123456789"))
        assertEquals("17", ExactMathEngine.evaluate("digit count of 98765432123456789"))
    }

    @Test fun exactArithmeticPercentFractionsAndDecimals() {
        assertEquals("100000000000000000000000000000", ExactMathEngine.evaluate("10000000000000000000 * 10000000000"))
        assertEquals("25", ExactMathEngine.evaluate("12.5% of 200"))
        assertEquals("0.5", ExactMathEngine.evaluate("1/2"))
        assertEquals("2.5", ExactMathEngine.evaluate("5 ÷ 2"))
        assertEquals("14", ExactMathEngine.evaluate("2 + 3 * 4"))
        assertEquals("512", ExactMathEngine.evaluate("2^9"))
        assertEquals(java.math.BigInteger("99").pow(100).toString(), ExactMathEngine.evaluate("99^100"))
    }

    @Test fun solvesSupportedLinearEquations() {
        assertEquals("x = 2", ExactMathEngine.evaluate("2x + 3 = 7"))
        assertEquals("x = 4", ExactMathEngine.evaluate("x - 2 = 2"))
    }

    @Test fun rejectsInvalidOrUnsafeExpressions() {
        assertNull(ExactMathEngine.evaluate("10 / 0"))
        assertNull(ExactMathEngine.evaluate("2 ++ 3"))
        assertNull(ExactMathEngine.evaluate("1; Runtime.getRuntime()"))
        assertNull(ExactMathEngine.evaluate("2^1000"))
    }
}
