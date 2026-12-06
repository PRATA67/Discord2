import 'dart:math';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:livekit_client/livekit_client.dart';
import 'package:flutter_webrtc/flutter_webrtc.dart' as webrtc;
import 'package:flutter_background/flutter_background.dart';
import 'package:dart_jsonwebtoken/dart_jsonwebtoken.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() => runApp(MaterialApp(
      debugShowCheckedModeBanner: false,
      theme: ThemeData.dark(useMaterial3: true),
      home: const Entrada(),
    ));

class Entrada extends StatefulWidget {
  const Entrada({super.key});
  @override
  State<Entrada> createState() => _EntradaState();
}

class _EntradaState extends State<Entrada> {
  final c = {
    'url': TextEditingController(),
    'key': TextEditingController(),
    'secret': TextEditingController(),
    'nome': TextEditingController(),
    'sala': TextEditingController(text: 'sala1'),
  };

  @override
  void initState() {
    super.initState();
    SharedPreferences.getInstance().then((p) {
      for (final k in c.keys) {
        final v = p.getString(k);
        if (v != null) c[k]!.text = v;
      }
      setState(() {});
    });
  }

  Future<void> entrar() async {
    final p = await SharedPreferences.getInstance();
    for (final k in c.keys) {
      await p.setString(k, c[k]!.text.trim());
    }
    if (!mounted) return;
    Navigator.push(
        context,
        MaterialPageRoute(
            builder: (_) => Sala(
                  url: c['url']!.text.trim(),
                  apiKey: c['key']!.text.trim(),
                  secret: c['secret']!.text.trim(),
                  nome: c['nome']!.text.trim(),
                  sala: c['sala']!.text.trim(),
                )));
  }

  Widget campo(String k, String label, {bool oculto = false}) => Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: TextField(
          controller: c[k],
          obscureText: oculto,
          decoration: InputDecoration(
              labelText: label, border: const OutlineInputBorder()),
        ),
      );

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('Meu App')),
        body: ListView(padding: const EdgeInsets.all(16), children: [
          campo('url', 'URL (wss://...)'),
          campo('key', 'API Key'),
          campo('secret', 'API Secret', oculto: true),
          campo('nome', 'Seu nome'),
          campo('sala', 'Nome da sala'),
          FilledButton(onPressed: entrar, child: const Text('Entrar na sala')),
        ]),
      );
}

class TelaCheia extends StatefulWidget {
  final VideoTrack track;
  const TelaCheia({super.key, required this.track});
  @override
  State<TelaCheia> createState() => _TelaCheiaState();
}

class _TelaCheiaState extends State<TelaCheia> {
  @override
  void initState() {
    super.initState();
    SystemChrome.setPreferredOrientations(
        [DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]);
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
  }

  @override
  void dispose() {
    SystemChrome.setPreferredOrientations([]);
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: Colors.black,
        body: Stack(children: [
          Positioned.fill(
              child: VideoTrackRenderer(widget.track, fit: VideoViewFit.contain)),
          Positioned(
              top: 12,
              left: 12,
              child: IconButton.filled(
                  onPressed: () => Navigator.pop(context),
                  icon: const Icon(Icons.close))),
        ]),
      );
}

class Sala extends StatefulWidget {
  final String url, apiKey, secret, nome, sala;
  const Sala(
      {super.key,
      required this.url,
      required this.apiKey,
      required this.secret,
      required this.nome,
      required this.sala});
  @override
  State<Sala> createState() => _SalaState();
}

class _SalaState extends State<Sala> {
  final room = Room(
      roomOptions: const RoomOptions(adaptiveStream: true, dynacast: true));
  bool mic = true, tela = false, conectado = false;
  String? erro;

  @override
  void initState() {
    super.initState();
    room.addListener(() {
      if (mounted) setState(() {});
    });
    conectar();
  }

  String token() {
    final id = '${widget.nome}-${Random().nextInt(9999)}';
    final jwt = JWT({
      'name': widget.nome,
      'video': {
        'room': widget.sala,
        'roomJoin': true,
        'canPublish': true,
        'canSubscribe': true
      }
    }, issuer: widget.apiKey, subject: id);
    return jwt.sign(SecretKey(widget.secret),
        algorithm: JWTAlgorithm.HS256, expiresIn: const Duration(hours: 6));
  }

  Future<void> conectar() async {
    try {
      await room.connect(widget.url, token());
      await room.localParticipant?.setMicrophoneEnabled(true);
      setState(() => conectado = true);
    } catch (e) {
      setState(() => erro = '$e');
    }
  }

  Future<void> alternarMic() async {
    mic = !mic;
    await room.localParticipant?.setMicrophoneEnabled(mic);
    setState(() {});
  }

  Future<void> alternarTela() async {
    final lp = room.localParticipant;
    if (lp == null) return;
    try {
      if (!tela) {
        final ok = await webrtc.Helper.requestCapturePermission();
        if (!ok) return;
        await FlutterBackground.initialize(
            androidConfig: const FlutterBackgroundAndroidConfig(
          notificationTitle: 'Compartilhando tela',
          notificationText: 'Sua tela está sendo transmitida',
          notificationIcon:
              AndroidResource(name: 'ic_launcher', defType: 'mipmap'),
        ));
        await FlutterBackground.enableBackgroundExecution();
        await lp.setScreenShareEnabled(true, captureScreenAudio: true);
      } else {
        await lp.setScreenShareEnabled(false);
        await FlutterBackground.disableBackgroundExecution();
      }
      setState(() => tela = !tela);
    } catch (e) {
      setState(() => erro = 'Tela: $e');
    }
  }

  @override
  void dispose() {
    room.disconnect();
    room.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final videos = <VideoTrack>[];
    bool somTela = false;
    for (final p in room.remoteParticipants.values) {
      for (final pub in p.videoTrackPublications) {
        if (pub.source == TrackSource.screenShareVideo &&
            pub.subscribed &&
            pub.track != null) {
          videos.add(pub.track as VideoTrack);
        }
      }
      for (final pub in p.audioTrackPublications) {
        if (pub.source == TrackSource.screenShareAudio && pub.subscribed) {
          somTela = true;
        }
      }
    }
    final nomes = [
      if (room.localParticipant != null) '${widget.nome} (você)',
      ...room.remoteParticipants.values
          .map((p) => p.name.isEmpty ? p.identity : p.name),
    ];
    return Scaffold(
      appBar: AppBar(title: Text('Sala: ${widget.sala}')),
      body: Column(children: [
        if (erro != null)
          Padding(
              padding: const EdgeInsets.all(8),
              child: Text(erro!,
                  style: const TextStyle(color: Colors.redAccent))),
        if (!conectado && erro == null)
          const Padding(
              padding: EdgeInsets.all(8), child: LinearProgressIndicator()),
        Expanded(
          child: videos.isEmpty
              ? const Center(child: Text('Ninguém está compartilhando a tela'))
              : ListView(children: [
                  ...videos.map((v) => GestureDetector(
                        onTap: () => Navigator.push(
                            context,
                            MaterialPageRoute(
                                builder: (_) => TelaCheia(track: v))),
                        child: AspectRatio(
                            aspectRatio: 16 / 9,
                            child: VideoTrackRenderer(v,
                                fit: VideoViewFit.contain)),
                      )),
                  Padding(
                      padding: const EdgeInsets.all(8),
                      child: Text(
                          somTela
                              ? 'Som da tela: recebendo'
                              : 'Som da tela: NÃO recebendo',
                          textAlign: TextAlign.center)),
                  const Padding(
                      padding: EdgeInsets.only(bottom: 8),
                      child: Text('Toque no vídeo para tela cheia',
                          textAlign: TextAlign.center,
                          style: TextStyle(color: Colors.grey))),
                ]),
        ),
        SizedBox(
          height: 70,
          child: ListView(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.all(8),
              children: nomes
                  .map((n) => Padding(
                      padding: const EdgeInsets.only(right: 8),
                      child: Chip(
                          avatar: const Icon(Icons.person, size: 18),
                          label: Text(n))))
                  .toList()),
        ),
        Padding(
          padding: const EdgeInsets.only(bottom: 24),
          child:
              Row(mainAxisAlignment: MainAxisAlignment.spaceEvenly, children: [
            IconButton.filled(
                onPressed: alternarMic,
                icon: Icon(mic ? Icons.mic : Icons.mic_off)),
            IconButton.filled(
                onPressed: alternarTela,
                icon: Icon(
                    tela ? Icons.stop_screen_share : Icons.screen_share)),
            IconButton.filled(
                style: IconButton.styleFrom(backgroundColor: Colors.red),
                onPressed: () => Navigator.pop(context),
                icon: const Icon(Icons.call_end)),
          ]),
        ),
      ]),
    );
  }
}
