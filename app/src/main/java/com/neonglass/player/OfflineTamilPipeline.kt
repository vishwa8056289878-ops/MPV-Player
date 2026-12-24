package com.neonglass.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume

class OfflineTamilPipeline(private val context: Context) {
    private var recognizer: OfflineRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var tamilVoiceInstalled = false

    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
    )

    fun initialize(onStatus: (String) -> Unit) {
        val whisperConfig = OfflineWhisperModelConfig(
            encoder = "models/tiny-encoder.int8.onnx",
            decoder = "models/tiny-decoder.int8.onnx",
            language = "en",
            task = "transcribe"
        )
        val modelConfig = OfflineModelConfig(
            whisper = whisperConfig,
            tokens = "models/tiny-tokens.txt",
            numThreads = 4,
            provider = "cpu"
        )
        recognizer = OfflineRecognizer(
            assetManager = context.assets,
            config = OfflineRecognizerConfig(modelConfig = modelConfig)
        )

        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("ta", "IN"))
                ttsReady = true
                tamilVoiceInstalled =
                    res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setSpeechRate(1.12f)
            }
        }

        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                val voiceNote = if (tamilVoiceInstalled) "Offline Tamil AI + Voice Ready"
                else "Offline Tamil AI Ready (Install Tamil TTS in Phone Settings for Voice)"
                onStatus(voiceNote)
            }
            .addOnFailureListener {
                onStatus("Whisper Ready (Connect Wi-Fi once for 30MB Tamil Pack)")
            }
    }

    /**
     * Extracts a 5-second audio chunk at [startUs], runs Whisper Tiny INT8 offline,
     * translates to Tamil, and optionally speaks it via Tamil TTS.
     */
    suspend fun processChunk(
        videoUri: Uri,
        startUs: Long,
        durationUs: Long = 5_000_000L,
        speakTamil: Boolean
    ): String? = withContext(Dispatchers.IO) {
        val samples = extractPcm16kMono(videoUri, startUs, durationUs)
        if (samples.isEmpty()) return@withContext null

        val stream = recognizer?.createStream() ?: return@withContext null
        stream.acceptWaveform(samples, 16000)
        recognizer?.decode(stream)
        val rawText = recognizer?.getResult(stream)?.text?.trim().orEmpty()
        stream.release()

        // Strip Whisper non-speech tags like [bell], (music), [BLANK_AUDIO]
        val cleanText = rawText
            .replace(Regex("\\[.*?\\]|\\(.*?\\)"), "")
            .trim()
        if (cleanText.length < 2) return@withContext null

        val tamilText = translateOffline(cleanText) ?: return@withContext null
        if (speakTamil && ttsReady) {
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            tts?.speak(tamilText, TextToSpeech.QUEUE_FLUSH, params, "ta_dub_${startUs}")
        }
        tamilText
    }

    fun stopSpeaking() {
        tts?.stop()
    }

    private suspend fun translateOffline(text: String): String? = suspendCancellableCoroutine { cont ->
        translator.translate(text)
            .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
            .addOnFailureListener { if (cont.isActive) cont.resume(null) }
    }

    private fun extractPcm16kMono(uri: Uri, startUs: Long, durationUs: Long): FloatArray {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    break
                }
            }
            if (audioTrack == -1) return FloatArray(0)

            extractor.selectTrack(audioTrack)
            extractor.seekTo(startUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val format = extractor.getTrackFormat(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val pcmOut = ArrayList<Float>(80_000)
            val info = MediaCodec.BufferInfo()
            val endUs = startUs + durationUs
            var inputDone = false

            while (true) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(buf, 0)
                        val pts = extractor.sampleTime
                        if (size < 0 || pts > endUs) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, pts, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.LITTLE_ENDIAN)
                    val step = maxOf(1, sampleRate / 16000) * channels
                    var idx = 0
                    while (outBuf.remaining() >= 2) {
                        val s = outBuf.short
                        if (idx % step == 0) pcmOut.add(s / 32768f)
                        idx++
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    break
                }
            }
            codec.stop()
            codec.release()
            pcmOut.toFloatArray()
        } catch (_: Exception) {
            FloatArray(0)
        } finally {
            extractor.release()
        }
    }

    fun release() {
        recognizer?.release()
        translator.close()
        tts?.shutdown()
    }
}
