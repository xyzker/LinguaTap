package com.kienhoang.linguatap.speech

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Youdao reads a word or a sentence, but not an essay; longer text goes to the phone's voice. */
internal const val MAX_YOUDAO_SPEECH_CHARS = 300

/** A spoken word is a few dozen KiB; anything far larger is not speech. */
internal const val MAX_YOUDAO_SPEECH_BYTES = 512 * 1024

/** Youdao's US recording (`type=2`); its UK recording is `type=1`. */
internal fun youdaoVoiceUrl(text: String): HttpUrl =
    "https://dict.youdao.com/dictvoice"
        .toHttpUrl()
        .newBuilder()
        .addQueryParameter("audio", text.trim())
        .addQueryParameter("type", "2")
        .build()

/** An ID3 tag or an MPEG audio frame; an HTML error page is neither. */
internal fun looksLikeMp3(bytes: ByteArray): Boolean {
    if (bytes.size < 3) return false
    if (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) return true
    return bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0
}
