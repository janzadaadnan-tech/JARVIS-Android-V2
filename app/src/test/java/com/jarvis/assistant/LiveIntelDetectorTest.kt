package com.jarvis.assistant

import com.jarvis.assistant.intelligence.LiveIntelDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveIntelDetectorTest {
    @Test
    fun `recognizes equivalent Roman Urdu and English dollar rate requests as live information`() {
        assertTrue(LiveIntelDetector.isLiveIntelQuery("Pakistan mein dollar ka rate kya hai?"))
        assertTrue(LiveIntelDetector.isLiveIntelQuery("Dollar rate batao"))
        assertTrue(LiveIntelDetector.isLiveIntelQuery("Aaj USD PKR kitna hai?"))
        assertTrue(LiveIntelDetector.isLiveIntelQuery("What is the USD to PKR exchange rate today?"))
    }

    @Test
    fun `recognizes Urdu script currency and current news requests`() {
        assertTrue(LiveIntelDetector.isLiveIntelQuery("آج ڈالر کا ریٹ کیا ہے؟"))
        assertTrue(LiveIntelDetector.isLiveIntelQuery("ڈالر کی قیمت پاکستانی روپے میں کتنی ہے؟"))
        assertTrue(LiveIntelDetector.isLiveIntelQuery("آج کی تازہ خبریں بتائیں"))
    }

    @Test
    fun `does not classify ordinary conversation as live search`() {
        assertFalse(LiveIntelDetector.isLiveIntelQuery("Mujhe ek funny story sunao"))
        assertFalse(LiveIntelDetector.isLiveIntelQuery("How are you today?"))
    }
}
