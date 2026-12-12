package com.kienhoang.linguatap.lookup

import com.kienhoang.linguatap.speech.looksLikeMp3
import com.kienhoang.linguatap.speech.youdaoVoiceUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YoudaoVoiceTest {
    @Test
    fun voiceUrlUsesUsRecording() {
        val url = youdaoVoiceUrl("give up")
        assertTrue(url.toString().startsWith("https://dict.youdao.com/dictvoice"))
        assertEquals("give up", url.queryParameter("audio"))
        assertEquals("2", url.queryParameter("type"))
    }

    @Test
    fun onlyAudioLooksLikeAudio() {
        assertTrue(looksLikeMp3(byteArrayOf(0x49, 0x44, 0x33, 0x04)))
        assertTrue(looksLikeMp3(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte())))
        assertFalse(looksLikeMp3("<html>".toByteArray()))
        assertFalse(looksLikeMp3(byteArrayOf()))
    }
}
