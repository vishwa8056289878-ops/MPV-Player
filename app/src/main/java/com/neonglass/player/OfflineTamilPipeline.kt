package com.neonglass.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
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
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import java.util.Locale

class OfflineTamilPipeline(private val context: Context) {
    private var recognizer: OfflineRecognizer? = null
    private var tts: TextToSpeech? = null
    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
    )

    fun initialize(onStatus: (String) -> Unit) {
        // 1. Initialize Offline Whisper Tiny INT8 from APK assets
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

        // 2. Prepare offline Tamil translation pack (cached on device after first load)
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener { onStatus("Offline Tamil AI Ready") }
            .addOnFailureListener { onStatus("Whisper Ready (Enable Wi-Fi once to cache 30MB Tamil pack)") }

        // 3. Offline Tamil Voice Dubbing (Android System TTS)
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ta", "IN")
            }
        }
    }

    /**
     * Decodes a short audio window from the video URI into 16kHz float samples,
     * transcribes offline with Whisper, translates to Tamil, and returns Tamil text.
     */
    suspend fun translateVideoChunkToTamil(
        videoUri: Uri,
        startUs: Long,
        durationUs: Long = 5_000_000L,
        speakTamil: Boolean = false,
        onTamilReady: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val samples = extractPcm16kMono(videoUri, startUs, durationUs)
        if (samples.isEmpty()) return@withContext

        val stream = recognizer?.createStream() ?: return@withContext
        stream.acceptWaveform(samples, 16000)
        recognizer?.decode(stream)
        val englishText = recognizer?.getResult(stream)?.text?.trim().orEmpty()
        stream.release()

        if (englishText.isNotEmpty()) {
            translator.translate(englishText).addOnSuccessListener { tamilText ->
                onTamilReady(tamilText)
                if (speakTamil) {
                    tts?.speak(tamilText, TextToSpeech.QUEUE_FLUSH, null, "ta_dub")
                }
            }
        }
    }

    private fun extractPcm16kMono(uri: Uri, startUs: Long, durationUs: Long): FloatArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var audioTrack = -1
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrack = i
                break
            }
        }
        if (audioTrack == -1) {
            extractor.release()
            return FloatArray(0)
        }

        extractor.selectTrack(audioTrack)
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val format = extractor.getTrackFormat(audioTrack)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcmOut = ArrayList<Float>()
        val info = MediaCodec.BufferInfo()
        val endUs = startUs + durationUs
        var done = false

        while (!done) {
            val inIdx = codec.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                val buf = codec.getInputBuffer(inIdx)!!
                val size = extractor.readSampleData(buf, 0)
                val pts = extractor.sampleTime
                if (size < 0 || pts > endUs) {
                    codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    done = true
                } else {
                    codec.queueInputBuffer(inIdx, 0, size, pts, 0)
                    extractor.advance()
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
            }
        }
        codec.stop()
        codec.release()
        extractor.release()
        return pcmOut.toFloatArray()
    }

    fun release() {
        recognizer?.release()
        translator.close()
        tts?.shutdown()
    }
}
