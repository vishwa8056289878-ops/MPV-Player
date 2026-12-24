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
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.coroutines.resume

data class ChunkResult(
    val tamilText: String? = null,
    val status: String = ""
)

class OfflineTamilPipeline(private val context: Context) {
    private var recognizer: OfflineRecognizer? = null
    private var tamilTts: OfflineTts? = null
    private var translatorReady = false
    private var ttsError: String? = null
    private var asrError: String? = null

    private val audioLock = Any()
    private var activeTrack: AudioTrack? = null
    @Volatile private var stopRequested = false

    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
    )

    suspend fun initialize(onStatus: (String) -> Unit) = withContext(Dispatchers.IO) {
        onStatus("Preparing offline AI models...")

        // 1. Copy Whisper Tiny INT8 assets to filesDir and load via absolute path
        try {
            val asrDir = File(context.filesDir, "whisper_tiny").apply { mkdirs() }
            val enc = copyAssetIfNeeded("models/tiny-encoder.int8.onnx", File(asrDir, "tiny-encoder.int8.onnx"))
            val dec = copyAssetIfNeeded("models/tiny-decoder.int8.onnx", File(asrDir, "tiny-decoder.int8.onnx"))
            val tok = copyAssetIfNeeded("models/tiny-tokens.txt", File(asrDir, "tiny-tokens.txt"))

            recognizer = OfflineRecognizer(
                assetManager = null,
                config = OfflineRecognizerConfig(
                    modelConfig = OfflineModelConfig(
                        whisper = OfflineWhisperModelConfig(
                            encoder = enc.absolutePath,
                            decoder = dec.absolutePath,
                            language = "en",
                            task = "transcribe"
                        ),
                        tokens = tok.absolutePath,
                        numThreads = 4,
                        provider = "cpu"
                    )
                )
            )
            asrError = null
        } catch (t: Throwable) {
            asrError = "ASR err: ${t.message ?: t.javaClass.simpleName}"
            recognizer = null
        }

        // 2. Copy Bundled MMS-TTS Tamil assets to filesDir and load via absolute path
        try {
            val ttsDir = File(context.filesDir, "tamil_tts").apply { mkdirs() }
            val modelFile = copyAssetIfNeeded("tts/model.onnx", File(ttsDir, "model.onnx"))
            val tokensFile = copyAssetIfNeeded("tts/tokens.txt", File(ttsDir, "tokens.txt"))

            if (modelFile.length() < 1_000_000L) {
                throw IllegalStateException("Tamil model invalid (${modelFile.length()} bytes)")
            }

            tamilTts = OfflineTts(
                assetManager = null,
                config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = modelFile.absolutePath,
                            tokens = tokensFile.absolutePath
                        ),
                        numThreads = 2,
                        provider = "cpu"
                    )
                )
            )
            ttsError = null
        } catch (t: Throwable) {
            ttsError = "TTS err: ${t.message ?: t.javaClass.simpleName}"
            tamilTts = null
        }

        // 3. Check / download 30MB ML Kit English -> Tamil dictionary
        val downloaded = downloadTranslatorModel()
        translatorReady = downloaded

        val summary = buildString {
            append(if (asrError == null) "Whisper OK" else asrError)
            append(" | ")
            append(if (ttsError == null) "Tamil Voice OK" else ttsError)
            append(" | ")
            append(if (translatorReady) "EN→TA Ready" else "EN→TA needs Wi-Fi once")
        }
        onStatus(summary)
    }

    private fun copyAssetIfNeeded(assetPath: String, outFile: File): File {
        val assetLen = runCatching {
            context.assets.openFd(assetPath).use { it.length }
        }.getOrDefault(-1L)

        if (outFile.exists() && outFile.length() > 0L && (assetLen <= 0L || outFile.length() == assetLen)) {
            return outFile
        }
        context.assets.open(assetPath).use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return outFile
    }

    private suspend fun downloadTranslatorModel(): Boolean = suspendCancellableCoroutine { cont ->
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener { if (cont.isActive) cont.resume(true) }
            .addOnFailureListener { if (cont.isActive) cont.resume(false) }
    }

    /**
     * Quick self-test to verify the bundled MMS-TTS Tamil voice + AudioTrack
     * independently of any video file.
     */
    suspend fun testTamilVoice(onStatus: (String) -> Unit) = withContext(Dispatchers.IO) {
        if (tamilTts == null) {
            onStatus(ttsError ?: "Tamil TTS not initialized yet")
            return@withContext
        }
        val sampleLine = "வணக்கம், தமிழ் குரல் வேலை செய்கிறது."
        onStatus("Testing built-in Tamil voice...")
        val err = speakBundledTamilBlocking(sampleLine)
        onStatus(if (err == null) "Tamil voice test played OK" else err)
    }

    suspend fun processChunk(
        videoUri: Uri,
        startUs: Long,
        durationUs: Long = 5_000_000L,
        speakTamil: Boolean,
        preferredAudioTrackOrder: Int = 0
    ): ChunkResult = withContext(Dispatchers.IO) {
        val asr = recognizer ?: return@withContext ChunkResult(status = asrError ?: "Whisper not loaded")

        val extraction = extractPcm16kMono(videoUri, startUs, durationUs, preferredAudioTrackOrder)
        if (extraction.error != null) {
            return@withContext ChunkResult(status = extraction.error)
        }
        if (extraction.samples.isEmpty()) {
            return@withContext ChunkResult(status = "No PCM audio decoded at this timestamp")
        }

        val stream = asr.createStream()
        val rawText: String
        try {
            stream.acceptWaveform(extraction.samples, 16000)
            asr.decode(stream)
            val result = asr.getResult(stream)
            rawText = if (result.text.isNotBlank()) result.text else result.tokens.joinToString("")
        } finally {
            stream.release()
        }

        val englishClean = formatSpacedSubtitle(rawText)
        if (englishClean.length < 2) {
            return@withContext ChunkResult(status = "Listening (no speech detected)...")
        }

        if (!translatorReady) {
            translatorReady = downloadTranslatorModel()
            if (!translatorReady) {
                return@withContext ChunkResult(
                    tamilText = englishClean,
                    status = "Connect internet once to cache 30MB EN→TA pack"
                )
            }
        }

        val translated = translateOffline(englishClean)
        if (translated.isNullOrBlank()) {
            return@withContext ChunkResult(status = "Translation returned empty for: $englishClean")
        }

        val tamilClean = formatSpacedSubtitle(translated)
        var speakStatus = "Sub: $englishClean"
        if (speakTamil) {
            val err = speakBundledTamilBlocking(tamilClean)
            speakStatus = if (err == null) "Speaking Tamil (Built-in Voice)" else err
        }
        ChunkResult(tamilText = tamilClean, status = speakStatus)
    }

    /**
     * Fixes fused/joined words caused by stripped tags, zero-width spaces,
     * or missing spaces after punctuation.
     */
    private fun formatSpacedSubtitle(input: String): String {
        return input
            // Replace bracketed non-speech tags with a SPACE so surrounding words don't fuse
            .replace(Regex("\\[.*?\\]|\\(.*?\\)"), " ")
            // Convert non-breaking and zero-width spaces into regular spaces
            .replace(Regex("[\\u00A0\\u200B\\uFEFF]+"), " ")
            // Add space after punctuation when directly followed by a letter
            .replace(Regex("([.,!?;:])([^\\s\\d.,!?;:])"), "$1 $2")
            // Collapse repeated whitespace
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun sanitizeForTamilTts(input: String): String {
        val cleaned = input
            .replace(Regex("[^\\u0B80-\\u0BFF.,!?\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.any { it in '\u0B80'..'\u0BFF' }) cleaned else input
    }

    /**
     * Generates PCM with bundled MMS-TTS Tamil and plays it using
     * MODE_STREAM + ENCODING_PCM_16BIT for MediaTek / HyperOS compatibility.
     */
    private suspend fun speakBundledTamilBlocking(tamilText: String): String? {
        val engine = tamilTts ?: return (ttsError ?: "Tamil TTS model not loaded")
        val textForTts = sanitizeForTamilTts(tamilText)
        if (textForTts.isBlank()) return "Skipped non-Tamil line for TTS"

        return try {
            stopSpeaking()
            stopRequested = false

            val generated = engine.generate(text = textForTts, sid = 0, speed = 1.05f)
            val samples = generated.samples
            val sampleRate = generated.sampleRate
            if (samples.isEmpty() || sampleRate <= 0) {
                return "TTS generated 0 audio samples"
            }

            // Convert FloatArray [-1..1] to boosted PCM 16-bit ShortArray
            val pcm16 = ShortArray(samples.size) { i ->
                val boosted = (samples[i] * 1.25f).coerceIn(-1f, 1f)
                (boosted * 32767f).toInt().toShort()
            }

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return "AudioTrack init failed (sr=$sampleRate)"
            }

            synchronized(audioLock) {
                activeTrack = track
            }

            track.play()
            var offset = 0
            val chunkShorts = 2048
            while (offset < pcm16.size && !stopRequested) {
                val count = minOf(chunkShorts, pcm16.size - offset)
                val written = track.write(pcm16, offset, count, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    stopSpeaking()
                    return "AudioTrack write error: $written"
                }
                offset += written
            }

            // Let the buffered tail finish playing instead of cutting off the last word
            if (!stopRequested) {
                val tailMs = ((minBuf.toLong() / 2L) * 1000L / sampleRate).coerceIn(120L, 600L)
                delay(tailMs)
            }

            synchronized(audioLock) {
                if (activeTrack === track) {
                    runCatching { track.stop() }
                    runCatching { track.release() }
                    activeTrack = null
                }
            }
            null
        } catch (t: Throwable) {
            stopSpeaking()
            "TTS playback err: ${t.message ?: t.javaClass.simpleName}"
        }
    }

    fun stopSpeaking() {
        stopRequested = true
        synchronized(audioLock) {
            activeTrack?.let { tr ->
                runCatching { tr.pause() }
                runCatching { tr.flush() }
                runCatching { tr.stop() }
                runCatching { tr.release() }
            }
            activeTrack = null
        }
    }

    private suspend fun translateOffline(text: String): String? = suspendCancellableCoroutine { cont ->
        translator.translate(text)
            .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
            .addOnFailureListener { if (cont.isActive) cont.resume(null) }
    }

    private data class AudioExtractionResult(
        val samples: FloatArray = FloatArray(0),
        val error: String? = null
    )

    private fun extractPcm16kMono(
        uri: Uri,
        startUs: Long,
        durationUs: Long,
        preferredAudioTrackOrder: Int
    ): AudioExtractionResult {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(context, uri, null)

            val audioTracks = mutableListOf<Int>()
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) audioTracks.add(i)
            }
            if (audioTracks.isEmpty()) {
                return AudioExtractionResult(error = "No audio track found in file")
            }

            val chosenIdx = audioTracks.getOrElse(preferredAudioTrackOrder.coerceAtLeast(0)) { audioTracks.first() }
            extractor.selectTrack(chosenIdx)
            extractor.seekTo(startUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val format = extractor.getTrackFormat(chosenIdx)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return AudioExtractionResult(error = "Unknown audio MIME")

            codec = try {
                MediaCodec.createDecoderByType(mime)
            } catch (e: Exception) {
                return AudioExtractionResult(
                    error = "Audio codec $mime unsupported by Android MediaCodec (use AAC/MP3/Opus)"
                )
            }
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var isFloatPcm = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT

            val monoRaw = ArrayList<Float>(sampleRate * 5)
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
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            isFloatPcm = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.LITTLE_ENDIAN)
                        // Downmix ALL channels to mono so 5.1 Center dialogue is preserved
                        if (isFloatPcm) {
                            while (outBuf.remaining() >= channels * 4) {
                                var sum = 0f
                                var weightSum = 0f
                                for (c in 0 until channels) {
                                    val v = outBuf.float
                                    val w = if (channels >= 6 && c == 2) 1.4f else 1.0f // boost 5.1 Center dialogue
                                    sum += v * w
                                    weightSum += w
                                }
                                monoRaw.add((sum / weightSum).coerceIn(-1f, 1f))
                            }
                        } else {
                            while (outBuf.remaining() >= channels * 2) {
                                var sum = 0f
                                var weightSum = 0f
                                for (c in 0 until channels) {
                                    val v = outBuf.short / 32768f
                                    val w = if (channels >= 6 && c == 2) 1.4f else 1.0f
                                    sum += v * w
                                    weightSum += w
                                }
                                monoRaw.add((sum / weightSum).coerceIn(-1f, 1f))
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone -> break
                }
            }

            if (monoRaw.isEmpty()) {
                return AudioExtractionResult(error = "Decoded 0 samples ($mime)")
            }

            // Linear fractional resampling to exact 16,000 Hz (fixes 44.1 kHz speed distortion)
            val targetRate = 16000.0
            val ratio = sampleRate.toDouble() / targetRate
            val outLen = (monoRaw.size / ratio).toInt().coerceAtLeast(1)
            val resampled = FloatArray(outLen)
            for (i in 0 until outLen) {
                val srcPos = i * ratio
                val idx0 = srcPos.toInt().coerceIn(0, monoRaw.size - 1)
                val idx1 = (idx0 + 1).coerceIn(0, monoRaw.size - 1)
                val frac = (srcPos - idx0).toFloat()
                resampled[i] = monoRaw[idx0] * (1f - frac) + monoRaw[idx1] * frac
            }
            AudioExtractionResult(samples = resampled)
        } catch (t: Throwable) {
            AudioExtractionResult(error = "Audio extract err: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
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
