import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  MediaKit.ensureInitialized();
  runApp(const OmniVideoApp());
}

class OmniVideoApp extends StatelessWidget {
  const OmniVideoApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'OmniVideo Offline',
      debugShowCheckedModeBanner: false,
      theme: ThemeData.dark(useMaterial3: true),
      home: const HomeScreen(),
    );
  }
}

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  static const _methodChannel = MethodChannel('omni_video/converter');
  static const _progressChannel = EventChannel('omni_video/progress');

  late final Player _player = Player();
  late final VideoController _videoController = VideoController(_player);

  StreamSubscription? _androidProgressSub;
  Process? _desktopProcess;

  String? _inputPath;
  String? _outputPath;
  Duration _videoDuration = Duration.zero;

  // Settings
  String _container = 'mp4';
  String _codec = 'h264';
  bool _useHardware = true;
  double _crf = 23;
  double _bitrateMbps = 4.0;
  String _preset = 'medium';

  // State
  bool _isConverting = false;
  double _progress = 0.0;
  String _status = 'Pick any video to play or convert offline';
  String _ffmpegBin = 'ffmpeg';
  Set<String> _availableHwEncoders = {};

  @override
  void initState() {
    super.initState();
    _player.stream.duration.listen((d) {
      if (mounted && d > Duration.zero) {
        setState(() => _videoDuration = d);
      }
    });

    if (Platform.isAndroid) {
      _androidProgressSub = _progressChannel.receiveBroadcastStream().listen((event) {
        if (mounted && event is num) {
          setState(() => _progress = event.toDouble().clamp(0.0, 1.0));
        }
      });
      _availableHwEncoders = {'h264_mediacodec', 'hevc_mediacodec'};
    } else {
      _initDesktopFfmpeg();
    }
  }

  @override
  void dispose() {
    _androidProgressSub?.cancel();
    _desktopProcess?.kill();
    _player.dispose();
    super.dispose();
  }

  Future<void> _initDesktopFfmpeg() async {
    // Checks for bundled ffmpeg next to executable first (100% portable offline), then system PATH
    final exeDir = p.dirname(Platform.resolvedExecutable);
    final localName = Platform.isWindows ? 'ffmpeg.exe' : 'ffmpeg';
    final localPath = p.join(exeDir, localName);
    _ffmpegBin = File(localPath).existsSync() ? localPath : 'ffmpeg';

    try {
      final res = await Process.run(_ffmpegBin, ['-hide_banner', '-encoders']);
      final out = res.stdout.toString();
      const candidates = [
        'h264_nvenc', 'hevc_nvenc', 'av1_nvenc',
        'h264_qsv', 'hevc_qsv', 'av1_qsv',
        'h264_amf', 'hevc_amf',
        'h264_videotoolbox', 'hevc_videotoolbox',
      ];
      if (mounted) {
        setState(() {
          _availableHwEncoders = candidates.where(out.contains).toSet();
        });
      }
    } catch (_) {
      if (mounted) {
        setState(() => _status = 'Desktop tip: install ffmpeg or put $localName next to app');
      }
    }
  }

  Future<void> _pickVideo() async {
    final res = await FilePicker.platform.pickFiles(type: FileType.video);
    if (res == null || res.files.single.path == null) return;

    final path = res.files.single.path!;
    setState(() {
      _inputPath = path;
      _outputPath = null;
      _progress = 0;
      _status = 'Ready: ${p.basename(path)}';
    });
    await _player.open(Media(path), play: true);
  }

  String _resolveEncoder() {
    if (Platform.isAndroid) {
      return _codec == 'hevc' ? 'hevc_mediacodec' : 'h264_mediacodec';
    }
    if (_useHardware) {
      for (final hw in ['nvenc', 'qsv', 'amf', 'videotoolbox']) {
        final candidate = '${_codec}_$hw';
        if (_availableHwEncoders.contains(candidate)) return candidate;
      }
    }
    return switch (_codec) {
      'hevc' => 'libx265',
      'vp9' => 'libvpx-vp9',
      'av1' => 'libsvtav1',
      _ => 'libx264',
    };
  }

  Future<void> _convertVideo() async {
    if (_inputPath == null || _isConverting) return;

    final outDir = Platform.isAndroid
        ? await getApplicationDocumentsDirectory()
        : (await getDownloadsDirectory() ?? await getApplicationDocumentsDirectory());
    final baseName = p.basenameWithoutExtension(_inputPath!);
    final ext = Platform.isAndroid ? 'mp4' : _container;
    final outPath = p.join(outDir.path, '${baseName}_converted.$ext');

    setState(() {
      _isConverting = true;
      _progress = 0.0;
      _status = 'Converting with ${_resolveEncoder()}...';
    });

    if (Platform.isAndroid) {
      await _convertOnAndroid(_inputPath!, outPath);
    } else {
      await _convertOnDesktop(_inputPath!, outPath);
    }
  }

  Future<void> _convertOnAndroid(String inputPath, String outputPath) async {
    try {
      final resultPath = await _methodChannel.invokeMethod<String>('convert', {
        'inputPath': inputPath,
        'outputPath': outputPath,
        'codec': _codec == 'hevc' ? 'hevc' : 'h264',
        'bitrateBps': (_bitrateMbps * 1000000).round(),
      });
      if (!mounted) return;
      setState(() {
        _isConverting = false;
        _progress = 1.0;
        _outputPath = resultPath;
        _status = 'Done! Saved to Movies/OmniVideo';
      });
      if (resultPath != null) {
        await _player.open(Media(resultPath), play: true);
      }
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() {
        _isConverting = false;
        _status = 'Android error: ${e.message}';
      });
    }
  }

  Future<void> _convertOnDesktop(String inputPath, String outputPath) async {
    final encoder = _resolveEncoder();
    final isHw = !encoder.startsWith('lib');
    final bitrateK = '${(_bitrateMbps * 1000).round()}k';

    final args = <String>[
      '-y',
      '-i', inputPath,
      '-c:v', encoder,
      if (isHw) ...['-b:v', bitrateK] else ...[
        '-crf', _crf.round().toString(),
        if (encoder == 'libx264' || encoder == 'libx265') ...['-preset', _preset],
      ],
      '-pix_fmt', 'yuv420p',
      if (_container == 'webm') ...['-c:a', 'libopus', '-b:a', '128k']
      else ...['-c:a', 'aac', '-b:a', '160k'],
      if (_container == 'mp4') ...['-movflags', '+faststart'],
      '-progress', 'pipe:1',
      '-nostats',
      outputPath,
    ];

    try {
      final process = await Process.start(_ffmpegBin, args);
      _desktopProcess = process;
      final totalUs = _videoDuration.inMicroseconds;

      process.stdout
          .transform(utf8.decoder)
          .transform(const LineSplitter())
          .listen((line) {
        if (line.startsWith('out_time_us=') && totalUs > 0) {
          final us = int.tryParse(line.split('=').last.trim()) ?? 0;
          if (mounted) {
            setState(() => _progress = (us / totalUs).clamp(0.0, 1.0));
          }
        }
      });

      final errLog = StringBuffer();
      process.stderr.transform(utf8.decoder).listen(errLog.write);

      final code = await process.exitCode;
      _desktopProcess = null;
      if (!mounted) return;

      if (code == 0) {
        setState(() {
          _isConverting = false;
          _progress = 1.0;
          _outputPath = outputPath;
          _status = 'Done! Saved to $outputPath';
        });
        await _player.open(Media(outputPath), play: true);
      } else {
        setState(() {
          _isConverting = false;
          _status = 'FFmpeg error (code $code)';
        });
      }
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _isConverting = false;
        _status = 'Error: $e';
      });
    }
  }

  Future<void> _cancelConversion() async {
    if (Platform.isAndroid) {
      await _methodChannel.invokeMethod('cancel');
    } else {
      _desktopProcess?.kill();
    }
    if (mounted) {
      setState(() {
        _isConverting = false;
        _progress = 0;
        _status = 'Conversion cancelled';
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final encoder = _resolveEncoder();
    final isHw = !encoder.startsWith('lib');
    final isAndroid = Platform.isAndroid;

    return Scaffold(
      appBar: AppBar(title: const Text('OmniVideo Offline')),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          AspectRatio(
            aspectRatio: 16 / 9,
            child: ClipRRect(
              borderRadius: BorderRadius.circular(12),
              child: Video(controller: _videoController),
            ),
          ),
          const SizedBox(height: 12),

          Row(
            children: [
              Expanded(
                child: ElevatedButton.icon(
                  onPressed: _isConverting ? null : _pickVideo,
                  icon: const Icon(Icons.folder_open),
                  label: const Text('Pick Video'),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: _isConverting
                    ? FilledButton.tonalIcon(
                        onPressed: _cancelConversion,
                        icon: const Icon(Icons.stop),
                        label: const Text('Cancel'),
                      )
                    : FilledButton.icon(
                        onPressed: _inputPath != null ? _convertVideo : null,
                        icon: const Icon(Icons.bolt),
                        label: const Text('Convert'),
                      ),
              ),
            ],
          ),
          const SizedBox(height: 12),

          if (_isConverting || _progress > 0) ...[
            LinearProgressIndicator(value: _progress),
            const SizedBox(height: 4),
            Text('${(_progress * 100).toStringAsFixed(0)}%', textAlign: TextAlign.right),
          ],
          Text(_status, style: Theme.of(context).textTheme.bodySmall),
          const Divider(height: 24),

          if (!isAndroid)
            SwitchListTile(
              title: const Text('Hardware Acceleration (Fast)'),
              subtitle: Text('Encoder: $encoder'),
              value: _useHardware,
              onChanged: (v) => setState(() => _useHardware = v),
            )
          else
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('MediaTek Hardware Acceleration Active'),
              subtitle: Text('Encoder: $encoder (MP4)'),
              trailing: const Icon(Icons.memory),
            ),

          const SizedBox(height: 8),

          Row(
            children: [
              Expanded(
                child: DropdownButtonFormField<String>(
                  value: isAndroid ? 'mp4' : _container,
                  decoration: const InputDecoration(labelText: 'Format'),
                  items: (isAndroid ? ['mp4'] : ['mp4', 'mkv', 'webm', 'avi'])
                      .map((f) => DropdownMenuItem(value: f, child: Text(f.toUpperCase())))
                      .toList(),
                  onChanged: isAndroid ? null : (v) => setState(() => _container = v!),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: DropdownButtonFormField<String>(
                  value: (isAndroid && _codec != 'hevc') ? 'h264' : _codec,
                  decoration: const InputDecoration(labelText: 'Codec'),
                  items: (isAndroid ? ['h264', 'hevc'] : ['h264', 'hevc', 'vp9', 'av1'])
                      .map((c) => DropdownMenuItem(value: c, child: Text(c.toUpperCase())))
                      .toList(),
                  onChanged: (v) => setState(() => _codec = v!),
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),

          if (isHw) ...[
            Text('Target Bitrate: ${_bitrateMbps.toStringAsFixed(1)} Mbps'),
            Slider(
              min: 0.5,
              max: 25.0,
              divisions: 49,
              value: _bitrateMbps,
              onChanged: (v) => setState(() => _bitrateMbps = v),
            ),
          ] else ...[
            Text('CRF Quality: ${_crf.round()} (lower = higher quality)'),
            Slider(
              min: 14,
              max: 35,
              divisions: 21,
              value: _crf,
              onChanged: (v) => setState(() => _crf = v),
            ),
            DropdownButtonFormField<String>(
              value: _preset,
              decoration: const InputDecoration(labelText: 'Software Speed Preset'),
              items: ['ultrafast', 'fast', 'medium', 'slow']
                  .map((s) => DropdownMenuItem(value: s, child: Text(s)))
                  .toList(),
              onChanged: (v) => setState(() => _preset = v!),
            ),
          ],

          if (_outputPath != null) ...[
            const SizedBox(height: 12),
            OutlinedButton.icon(
              onPressed: () => _player.open(Media(_outputPath!), play: true),
              icon: const Icon(Icons.play_arrow),
              label: const Text('Replay Converted Video'),
            ),
          ],
        ],
      ),
    );
  }
}
