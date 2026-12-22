package com.example.omni_video // <-- Keep your project's package name if different

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel
import java.io.File

class MainActivity : FlutterActivity() {
    private val methodChannelName = "omni_video/converter"
    private val eventChannelName = "omni_video/progress"

    private var progressSink: EventChannel.EventSink? = null
    private var activeTransformer: Transformer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @OptIn(UnstableApi::class)
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        EventChannel(flutterEngine.dartExecutor.binaryMessenger, eventChannelName)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                    progressSink = events
                }

                override fun onCancel(arguments: Any?) {
                    progressSink = null
                }
            })

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, methodChannelName)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "convert" -> {
                        val inputPath = call.argument<String>("inputPath")
                        val outputPath = call.argument<String>("outputPath")
                        val codec = call.argument<String>("codec") ?: "h264"
                        val bitrateBps = call.argument<Int>("bitrateBps") ?: 4_000_000

                        if (inputPath == null || outputPath == null) {
                            result.error("INVALID_ARGS", "Missing input or output path", null)
                            return@setMethodCallHandler
                        }
                        startConversion(inputPath, outputPath, codec, bitrateBps, result)
                    }

                    "cancel" -> {
                        mainHandler.removeCallbacksAndMessages(null)
                        activeTransformer?.cancel()
                        activeTransformer = null
                        result.success(null)
                    }

                    else -> result.notImplemented()
                }
            }
    }

    @OptIn(UnstableApi::class)
    private fun startConversion(
        inputPath: String,
        outputPath: String,
        codec: String,
        bitrateBps: Int,
        result: MethodChannel.Result
    ) {
        val outFile = File(outputPath)
        if (outFile.exists()) outFile.delete()

        val videoMime = if (codec == "hevc") MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
        var replySent = false

        val encoderFactory = DefaultEncoderFactory.Builder(this)
            .setEnableFallback(true)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(bitrateBps)
                    .build()
            )
            .build()

        val transformer = Transformer.Builder(this)
            .setVideoMimeType(videoMime)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    mainHandler.removeCallbacksAndMessages(null)
                    activeTransformer = null
                    progressSink?.success(1.0)
                    saveToMoviesGallery(outFile)
                    if (!replySent) {
                        replySent = true
                        result.success(outputPath)
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    mainHandler.removeCallbacksAndMessages(null)
                    activeTransformer = null
                    if (!replySent) {
                        replySent = true
                        result.error(
                            "CONVERT_FAILED",
                            exportException.localizedMessage ?: "Conversion failed",
                            null
                        )
                    }
                }
            })
            .build()

        activeTransformer = transformer

        val inputUri = if (inputPath.startsWith("content://")) {
            Uri.parse(inputPath)
        } else {
            Uri.fromFile(File(inputPath))
        }

        val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(inputUri)).build()
        transformer.start(editedMediaItem, outputPath)

        val progressHolder = ProgressHolder()
        val pollRunnable = object : Runnable {
            override fun run() {
                val t = activeTransformer ?: return
                val state = t.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    progressSink?.success(progressHolder.progress / 100.0)
                }
                mainHandler.postDelayed(this, 250)
            }
        }
        mainHandler.post(pollRunnable)
    }

    private fun saveToMoviesGallery(sourceFile: File) {
        if (!sourceFile.exists() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/OmniVideo"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return
            contentResolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        } catch (_: Exception) {
            // File is still saved in app storage and playable even if Gallery copy fails
        }
    }
}
