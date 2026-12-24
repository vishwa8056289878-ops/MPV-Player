package com.neonglass.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.coroutines.resume

class OfflineTamilPipeline(private val context: Context) {
    private var recognizer: OfflineRecognizer? = null
    private var tamilTts: OfflineTts? = null
    private var audioTrack: AudioTrack? = null

    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
    )

    fun initialize(onStatus: (String) -> Unit) {
        // 1. Offline Whisper Tiny INT8 (Speech-to-Text)
        val whisperConfig = OfflineWhisperModelConfig(
            encoder = "models/tiny-encoder.int8.onnx",
            decoder = "models/tiny-decoder.int8.onnx",
            language = "en",
            task = "transcribe"
        )
        recognizer = OfflineRecognizer(
            assetManager = context.assets,
            config = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    whisper = whisperConfig,
                    tokens = "models/tiny-tokens.txt",
                    numThreads = 4,
                    provider = "cpu"
                )
            )
        )

        // 2. Bundled Offline Tamil Voice (MMS-TTS Tamil inside APK)
        runCatching {
            val vitsConfig = OfflineTtsVitsModelConfig(
                model = "tts/model.onnx",
                tokens = "tts/tokens.txt"
            )
            tamilTts = OfflineTts(
                assetManager = context.assets,
                config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = vitsConfig,
                        numThreads = 2,
                        provider = "cpu"
                    )
                )
            )
        }

        // 3. Offline English -> Tamil Translator
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                val voiceState = if (tamilTts != null) "Built-in Tamil Voice + AI Ready" else "Tamil Subtitles Ready"
                onStatus(voiceState)
            }
            .addOnFailureListener {
                onStatus("Built-in Voice Ready (Connect Wi-Fi once for 30MB Tamil Pack)")
            }
    }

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

        val cleanText = rawText.replace(Regex("\\[.*?\\]|\\(.*?\\)"), "").trim()
        if (cleanText.length < 2) return@withContext null

        val tamilText = translateOffline(cleanText) ?: return@withContext null
        if (speakTamil) {
            speakBundledTamil(tamilText)
        }
        tamilText
    }

    private fun speakBundledTamil(tamilText: String) {
        val engine = tamilTts ?: return
        runCatching {
            val generated = engine.generate(text = tamilText, sid = 0, speed = 1.1f)
            val samples = generated.samples
            val sampleRate = generated.sampleRate
            if (samples.isEmpty() || sampleRate <= 0) return

            stopSpeaking()
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_FLOAT
            )
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, samples.size * 4))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            audioTrack = track
            track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
            track.play()
        }
    }

    fun stopSpeaking() {
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
            audioTrack = null
        }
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
            var audioTrackIdx = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    break
                }
            }
            if (audioTrackIdx == -1) return FloatArray(0)

            extractor.selectTrack(audioTrackIdx)
            extractor.seekTo(startUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val format = extractor.getTrackFormat(audioTrackIdx)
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
        stopSpeaking()
        recognizer?.release()
        tamilTts?.release()
        translator.close()
    }
}
