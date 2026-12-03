package com.marco.app

import android.content.Context
import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.io.IOException

class MarcoListener(
    private val context: Context,
    private val assetModelPath: String = "model-en-us",
    private val sampleRate: Float = 16000.0f,
    private val onStatus: (String) -> Unit,
    private val onPartial: (String) -> Unit = {},
    private val onResult: (String) -> Unit
) : RecognitionListener {

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var isPausedByApp = false
    private var isModelReady = false

    fun initAndStart() {
        onStatus("Loading offline model...")
        StorageService.unpack(
            context,
            assetModelPath,
            "model",
            { unpackedModel ->
                model = unpackedModel
                isModelReady = true
                onStatus("Listening...")
                startListeningInternal()
            },
            { exception ->
                isModelReady = false
                Log.e("MarcoListener", "Model unpack failed", exception)
                onStatus("Model load error: ${exception.message}")
            }
        )
    }

    fun startListening() {
        isPausedByApp = false
        if (!isModelReady) {
            initAndStart()
            return
        }
        startListeningInternal()
    }

    fun pauseListening() {
        isPausedByApp = true
        speechService?.setPause(true)
        onStatus("Mic paused")
    }

    fun resumeListening() {
        isPausedByApp = false
        if (speechService != null) {
            speechService?.setPause(false)
            onStatus("Listening...")
        } else if (isModelReady) {
            startListeningInternal()
        }
    }

    private fun startListeningInternal() {
        if (isPausedByApp) return
        val loadedModel = model ?: return

        try {
            if (speechService == null) {
                val recognizer = Recognizer(loadedModel, sampleRate)
                speechService = SpeechService(recognizer, sampleRate)
                speechService?.startListening(this)
            } else {
                speechService?.setPause(false)
            }
            onStatus("Listening...")
        } catch (e: IOException) {
            Log.e("MarcoListener", "Failed to start SpeechService", e)
            onStatus("Mic start error: ${e.message}")
        }
    }

    override fun onPartialResult(hypothesis: String?) {
        if (isPausedByApp || hypothesis.isNullOrBlank()) return
        val partialText = extractJsonField(hypothesis, "partial")
        if (partialText.isNotBlank()) {
            onPartial(partialText)
        }
    }

    override fun onResult(hypothesis: String?) {
        if (isPausedByApp || hypothesis.isNullOrBlank()) return
        val finalText = extractJsonField(hypothesis, "text")
        if (finalText.isNotBlank()) {
            onResult(finalText)
        }
    }

    override fun onFinalResult(hypothesis: String?) {
        if (isPausedByApp || hypothesis.isNullOrBlank()) return
        val finalText = extractJsonField(hypothesis, "text")
        if (finalText.isNotBlank()) {
            onResult(finalText)
        }
    }

    override fun onError(exception: Exception?) {
        Log.e("MarcoListener", "Recognition error", exception)
        onStatus("Listen error: ${exception?.message ?: "unknown"}")
    }

    override fun onTimeout() {
        if (!isPausedByApp) {
            startListeningInternal()
        }
    }

    fun destroy() {
        isPausedByApp = true
        try {
            speechService?.stop()
            speechService?.shutdown()
        } catch (_: Exception) {
        }
        speechService = null
        model?.close()
        model = null
        isModelReady = false
    }

    private fun extractJsonField(jsonStr: String, key: String): String {
        return try {
            JSONObject(jsonStr).optString(key, "").trim()
        } catch (_: Exception) {
            ""
        }
    }
}
