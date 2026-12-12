package com.kienhoang.linguatap.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import com.kienhoang.linguatap.util.isOnline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Pronunciation with Youdao's recorded US voice first — the voice dual-sub-replay plays for its
 * word card — and Android's TTS only as the offline fallback. The recording is cached on disk, so
 * a word is downloaded once.
 */
internal class Pronouncer(context: Context) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client =
        OkHttpClient
            .Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            // Only dict.youdao.com is written to; a redirect must not take the word elsewhere.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    private val cacheDir = File(appContext.cacheDir, "pronunciation")
    private var engine: TextToSpeech? = null

    @Volatile
    private var ready = false

    @Volatile
    private var failed = false

    @Volatile
    private var closed = false

    private var pending: String? = null
    private var utterance = 0
    private var speakJob: Job? = null
    private var player: MediaPlayer? = null

    init {
        engine =
            TextToSpeech(appContext) { status ->
                handler.post { onInitialized(status) }
            }
    }

    private fun onInitialized(status: Int) {
        if (closed) return
        val tts = engine
        if (status != TextToSpeech.SUCCESS || tts == null) {
            failed = true
            return
        }
        tts.setAudioAttributes(
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        val language = tts.setLanguage(Locale.US)
        if (language < TextToSpeech.LANG_AVAILABLE && tts.setLanguage(Locale.ENGLISH) < TextToSpeech.LANG_AVAILABLE) {
            failed = true
            return
        }
        tts.setSpeechRate(0.93f)
        tts.setPitch(1.0f)
        ready = true
        pending?.let { speakNow(it) }
        pending = null
    }

    /**
     * Speaks [text] as soon as possible. The return value says the request was accepted; the
     * recorded voice falls back to TTS asynchronously if the network or the recording fails.
     */
    fun speak(text: String): Boolean {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(MAX_YOUDAO_SPEECH_CHARS)
        if (clean.isEmpty() || closed) return false
        handler.post {
            if (closed) return@post
            stopPlayback()
            engine?.stop()
            pending = null
            speakJob?.cancel()
            speakJob =
                scope.launch {
                    if (isOnline(appContext)) {
                        val file = cachedOrDownloaded(clean)
                        if (file != null && play(file)) return@launch
                    }
                    speakWithTts(clean)
                }
        }
        return true
    }

    private suspend fun cachedOrDownloaded(text: String): File? {
        val file = cacheFile(text)
        if (file.isFile && file.length() > 0L) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }
        return download(text, file)
    }

    private suspend fun download(
        text: String,
        target: File,
    ): File? =
        withContext(Dispatchers.IO) {
            if (!isActive) return@withContext null
            try {
                val request =
                    Request
                        .Builder()
                        .url(youdaoVoiceUrl(text))
                        .header("Accept", "audio/mpeg")
                        .get()
                        .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val body = response.body ?: return@withContext null
                    if (body.contentLength() > MAX_YOUDAO_SPEECH_BYTES) return@withContext null
                    val bytes = body.byteStream().use { readLimited(it, MAX_YOUDAO_SPEECH_BYTES) } ?: return@withContext null
                    if (!looksLikeMp3(bytes)) return@withContext null
                    if (!isActive) return@withContext null
                    target.parentFile?.mkdirs()
                    pruneCache()
                    val temp = File(target.parentFile, target.name + ".part")
                    temp.writeBytes(bytes)
                    if (!temp.renameTo(target)) {
                        target.writeBytes(bytes)
                        temp.delete()
                    }
                    target.takeIf { it.length() > 0L }
                }
            } catch (_: Exception) {
                null
            }
        }

    private suspend fun play(file: File): Boolean =
        suspendCancellableCoroutine { continuation ->
            val media = MediaPlayer()
            var settled = false
            player = media

            fun release() {
                if (player === media) player = null
                runCatching { media.release() }
            }

            fun settle(result: Boolean) {
                if (settled) return
                settled = true
                if (continuation.isActive) continuation.resume(result)
            }

            try {
                media.setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                media.setDataSource(file.absolutePath)
                media.setOnPreparedListener {
                    if (!continuation.isActive) {
                        release()
                        return@setOnPreparedListener
                    }
                    it.start()
                    settle(true)
                }
                media.setOnCompletionListener {
                    if (player === it) player = null
                    runCatching { it.release() }
                }
                media.setOnErrorListener { failedMedia, _, _ ->
                    if (player === failedMedia) player = null
                    runCatching { failedMedia.release() }
                    // A truncated or stale cache file should be fetched again next time.
                    file.delete()
                    settle(false)
                    true
                }
                continuation.invokeOnCancellation { release() }
                media.prepareAsync()
            } catch (_: Exception) {
                release()
                file.delete()
                settle(false)
            }
        }

    private fun speakWithTts(text: String) {
        if (failed) return
        if (ready) {
            speakNow(text)
        } else {
            pending = text
        }
    }

    private fun speakNow(text: String) {
        val tts = engine ?: return
        handler.post {
            if (closed) return@post
            tts.stop()
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "linguatap-${++utterance}")
        }
    }

    private fun stopPlayback() {
        player?.let {
            runCatching { if (it.isPlaying) it.stop() }
            runCatching { it.release() }
        }
        player = null
    }

    private fun cacheFile(text: String): File {
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest(text.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$digest.mp3")
    }

    private fun pruneCache() {
        val files = cacheDir.listFiles() ?: return
        if (files.size < 400) return
        files
            .sortedBy { it.lastModified() }
            .take(100)
            .forEach { runCatching { it.delete() } }
    }

    fun stop() {
        handler.post {
            speakJob?.cancel()
            speakJob = null
            pending = null
            stopPlayback()
            engine?.stop()
        }
    }

    fun shutdown() {
        closed = true
        speakJob?.cancel()
        speakJob = null
        scope.cancel()
        pending = null
        stopPlayback()
        engine?.let {
            runCatching { it.stop() }
            runCatching { it.shutdown() }
        }
        engine = null
        ready = false
        failed = true
    }
}

private fun readLimited(
    input: InputStream,
    maxBytes: Int,
): ByteArray? {
    val output = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        if (total + read > maxBytes) return null
        output.write(buffer, 0, read)
        total += read
    }
    return output.toByteArray()
}
