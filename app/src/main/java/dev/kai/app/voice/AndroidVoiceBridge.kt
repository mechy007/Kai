package dev.kai.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.kai.app.avatar.DefaultAvatarController
import java.util.Locale
import kotlin.math.sqrt

/**
 * Pure PCM 16-bit little-endian amplitude calculator driving lip-sync from real output audio.
 */
object PcmEnvelopeCalculator {
    fun rmsMouthAperture(pcm16LeBytes: ByteArray): Float {
        if (pcm16LeBytes.size < 2) return 0f
        var sumSquares = 0.0
        var sampleCount = 0
        var i = 0
        while (i + 1 < pcm16LeBytes.size) {
            val low = pcm16LeBytes[i].toInt() and 0xFF
            val high = pcm16LeBytes[i + 1].toInt()
            val sample = ((high shl 8) or low).toShort().toDouble() / 32768.0
            sumSquares += sample * sample
            sampleCount++
            i += 2
        }
        if (sampleCount == 0) return 0f
        val rms = sqrt(sumSquares / sampleCount).toFloat()
        return (rms * 3.2f).coerceIn(0f, 1f)
    }
}

/**
 * Main-thread Android [SpeechRecognizer] + [TextToSpeech] adapter for [VoiceSessionController].
 * Never starts capture automatically and discards late callbacks from superseded turns.
 */
class AndroidVoiceBridge(
    context: Context,
    private val voiceController: VoiceSessionController,
    private val avatarController: DefaultAvatarController
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var activeAsrTurnId: Long = -1L
    private var activeTtsTurnId: Long = -1L

    init {
        textToSpeech = TextToSpeech(appContext) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
            if (ttsReady) {
                textToSpeech?.language = Locale.getDefault()
                textToSpeech?.setOnUtteranceProgressListener(utteranceListener)
            }
        }
    }

    fun isRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(micPermissionGranted: Boolean): Boolean {
        val turnId = voiceController.onMicTap(micPermissionGranted) ?: return false
        if (!isRecognitionAvailable()) {
            voiceController.onVoiceError(turnId, "No Android SpeechRecognizer service available")
            return false
        }
        mainHandler.post {
            if (voiceController.snapshot.value.turnId != turnId) return@post
            activeAsrTurnId = turnId
            runCatching {
                speechRecognizer?.destroy()
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer.setRecognitionListener(createRecognitionListener(turnId))
                speechRecognizer = recognizer
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                recognizer.startListening(intent)
            }.onFailure { err ->
                voiceController.onVoiceError(turnId, err.message ?: "Failed to start SpeechRecognizer")
            }
        }
        return true
    }

    fun speak(turnId: Long, text: String): Boolean {
        val tts = textToSpeech
        if (!ttsReady || tts == null) {
            voiceController.onVoiceError(turnId, "Android TextToSpeech engine unavailable")
            return false
        }
        activeTtsTurnId = turnId
        val utteranceId = "kai-utt-$turnId"
        val res = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (res != TextToSpeech.SUCCESS) {
            voiceController.onVoiceError(turnId, "TextToSpeech speak failed ($res)")
            return false
        }
        return true
    }

    fun stopAll(reason: String = "user_stop") {
        activeAsrTurnId = -1L
        activeTtsTurnId = -1L
        voiceController.stop(reason)
        mainHandler.post {
            runCatching { speechRecognizer?.cancel() }
            runCatching { textToSpeech?.stop() }
        }
    }

    fun release() {
        stopAll("bridge_released")
        mainHandler.post {
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            runCatching { textToSpeech?.shutdown() }
            textToSpeech = null
        }
    }

    private fun createRecognitionListener(capturedTurnId: Long): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (capturedTurnId == activeAsrTurnId) {
                    voiceController.onEngineReady(capturedTurnId)
                }
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (capturedTurnId == activeAsrTurnId) {
                    voiceController.onAudioCaptured(capturedTurnId)
                }
            }

            override fun onError(error: Int) {
                if (capturedTurnId == activeAsrTurnId) {
                    voiceController.onVoiceError(capturedTurnId, "SpeechRecognizer error code $error")
                }
            }

            override fun onResults(results: Bundle?) {
                if (capturedTurnId != activeAsrTurnId) return
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isBlank()) {
                    voiceController.onVoiceError(capturedTurnId, "Empty speech transcript")
                } else {
                    voiceController.onTranscriptReady(capturedTurnId, text)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (capturedTurnId != activeAsrTurnId) return
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    voiceController.updateDraftTranscript(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }

    private val utteranceListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val turnId = parseTurnId(utteranceId) ?: return
            if (turnId == activeTtsTurnId) {
                mainHandler.post { voiceController.onSpeakingStarted(turnId, 0.2f) }
            }
        }

        override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
            val turnId = parseTurnId(utteranceId) ?: return
            if (turnId == activeTtsTurnId && audio != null) {
                val aperture = PcmEnvelopeCalculator.rmsMouthAperture(audio)
                mainHandler.post {
                    if (turnId == activeTtsTurnId) {
                        avatarController.setMouthOpen(aperture)
                    }
                }
            }
        }

        override fun onDone(utteranceId: String?) {
            val turnId = parseTurnId(utteranceId) ?: return
            if (turnId == activeTtsTurnId) {
                mainHandler.post { voiceController.onSpeakingCompleted(turnId) }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            val turnId = parseTurnId(utteranceId) ?: return
            if (turnId == activeTtsTurnId) {
                mainHandler.post { voiceController.onVoiceError(turnId, "TextToSpeech playback error") }
            }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            val turnId = parseTurnId(utteranceId) ?: return
            if (turnId == activeTtsTurnId) {
                mainHandler.post { voiceController.onVoiceError(turnId, "TextToSpeech error $errorCode") }
            }
        }

        private fun parseTurnId(utteranceId: String?): Long? =
            utteranceId?.removePrefix("kai-utt-")?.toLongOrNull()
    }
}
