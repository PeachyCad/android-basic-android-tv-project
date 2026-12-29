import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumositty/main_remote.dart';
import 'package:lumositty/remote/link.dart';
import 'package:lumositty/shared/settings.dart';
import 'package:web_socket_channel/web_socket_channel.dart';

class _Sink extends Fake implements WebSocketSink {
  final sent = <dynamic>[];
  @override
  void add(dynamic value) {
    if (closed) throw StateError('WebSocket closed');
    sent.add(jsonDecode(value as String));
  }

  bool closed = false;
  @override
  Future<void> close([int? closeCode, String? closeReason]) async {}
}

class _Socket extends Fake implements WebSocketChannel {
  final incoming = StreamController<String>();
  @override
  final _Sink sink = _Sink();
  @override
  int? closeCode;
  @override
  Stream<String> get stream => incoming.stream;
  @override
  Future<void> get ready => Future.value();
  void emit(dynamic data) => incoming.add(jsonEncode(data));
}

void main() {
  final samples = jsonDecode(
    File('../contract/examples.json').readAsStringSync(),
  );
  final url = Uri.parse('http://192.168.1.7:8787/#01234567');
  late RemoteLink link;
  late List<_Socket> connections;
  late List<Uri> opened;

  setUp(() {
    connections = [];
    opened = [];
    link = RemoteLink(
      url,
      open: (uri) {
        opened.add(uri);
        final channel = _Socket();
        connections.add(channel);
        return channel;
      },
    );
  });

  test('contract and simultaneous settings', () {
    expect(Settings.snapshot(samples['initial']).values['sensitivity'], 50);
    expect(jsonDecode(Settings.patch({'sensitivity': 72})), samples['patch']);
    expect(Settings.snapshot(samples['accepted']).values['sensitivity'], 72);
    final together = samples['simultaneous'];
    final values = {
      ...Settings.snapshot(samples['initial']).values,
      ...together['browser']['settings'],
      ...together['phone']['settings'],
    };
    expect(Settings.snapshot(together['accepted']).values, values);
    for (final raw in samples['invalidSnapshots']) {
      expect(() => Settings.snapshot(raw), throwsFormatException);
    }
    for (final pair in samples['invalid']) {
      final message = pair[0];
      if (message['type'] == 'patch' && message.length == 2) {
        expect(
          () => Settings.patch(message['settings']),
          throwsFormatException,
        );
      }
    }
  });

  testWidgets(
    'disconnect discards in-flight input and loads the new snapshot',
    (tester) async {
      final data = samples['reconnect'];
      await tester.pumpWidget(RemoteApp(link));
      final first = connections.single;
      first.emit(data['before']);
      await tester.pump();
      expect(find.text('77%'), findsOneWidget);
      link.set('sensitivity', 80);
      await first.incoming.close();
      await tester.pump();
      expect(find.text('Связь потеряна'), findsOneWidget);
      expect(find.text('77%'), findsOneWidget);
      expect(
        tester.widget<Slider>(find.byType(Slider).first).onChanged,
        isNull,
      );
      await tester.pump(const Duration(seconds: 1));
      expect(first.sink.sent, isEmpty);
      final target = Uri.parse('ws://192.168.1.7:8787/ws/01234567');
      expect(opened, [target, target]);
      expect(connections.length, 2);
      expect(link.state, LinkState.syncing);
      link.set('sensitivity', 90);
      connections.last.emit(data['after']);
      await tester.pump();
      expect(find.text('63%'), findsOneWidget);
      expect(find.text('Связь восстановлена · данные с ТВ'), findsOneWidget);
      expect(
        tester.widget<Slider>(find.byType(Slider).first).onChanged,
        isNotNull,
      );
      await tester.pump(const Duration(milliseconds: 50));
      expect(connections.last.sink.sent, isEmpty);
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  testWidgets('slider sends only changed field and reflects TV feedback', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(390, 780);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await tester.pumpWidget(RemoteApp(link));
    final socket = connections.single;
    socket.emit(samples['initial']);
    await tester.pump();
    expect(find.byType(Slider), findsNWidgets(4));
    expect(find.text('168°'), findsOneWidget);
    final rect = tester.getRect(find.byType(Slider).first);
    await tester.tapAt(
      Offset(rect.left + 6 + (rect.width - 12) * .72, rect.center.dy),
    );
    await tester.pump(const Duration(milliseconds: 50));
    expect(socket.sink.sent.single, samples['patch']);
    socket.emit(samples['accepted']);
    await tester.idle();
    await tester.pump();
    expect(find.text('72%'), findsOneWidget);
    socket.emit(samples['error']);
    await tester.idle();
    await tester.pump();
    expect(link.online, isTrue);
    expect(find.text('72%'), findsOneWidget);
    expect(find.text('ТВ отклонил изменение'), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('bad code stops retries until user changes address', (
    tester,
  ) async {
    await tester.pumpWidget(RemoteApp(link));
    final channel = connections.single;
    channel.closeCode = 1008;
    await channel.incoming.close();
    await tester.pump(const Duration(seconds: 12));
    final transition = tester.binding.handleAppLifecycleStateChanged;
    transition(AppLifecycleState.inactive);
    transition(AppLifecycleState.hidden);
    transition(AppLifecycleState.inactive);
    transition(AppLifecycleState.resumed);
    await tester.pump();
    expect(link.state, LinkState.rejected);
    expect(connections, hasLength(1));
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('watchdog blocks stale settings when TV stops responding', (
    tester,
  ) async {
    await tester.pumpWidget(RemoteApp(link));
    final first = connections.single;
    first.emit(samples['initial']);
    await tester.pump(const Duration(seconds: 4));
    expect(first.sink.sent.single, samples['ping']);
    first.emit(samples['pong']);
    await tester.pump(const Duration(seconds: 7));
    expect(link.online, isTrue);
    await tester.pump(const Duration(seconds: 3));
    expect(link.online, isFalse);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('small phone and large text keep the final slider reachable', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 560);
    tester.view.devicePixelRatio = 1;
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await tester.pumpWidget(RemoteApp(link));
    connections.single.emit(samples['initial']);
    await tester.idle();
    await tester.pump();
    await tester.scrollUntilVisible(find.text('Яркость'), 160);
    await tester.ensureVisible(find.byKey(const ValueKey('brightness')));
    await tester.pump();
    expect(find.text('85%'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  testWidgets('returning to the app waits for the current TV state', (
    tester,
  ) async {
    await tester.pumpWidget(RemoteApp(link));
    final first = connections.single;
    first.emit(samples['initial']);
    await tester.idle();
    await tester.pump();
    expect(link.online, isTrue);
    final setState = tester.binding.handleAppLifecycleStateChanged;
    setState(AppLifecycleState.inactive);
    setState(AppLifecycleState.hidden);
    setState(AppLifecycleState.paused);
    await tester.pump(const Duration(seconds: 12));
    expect(link.online, isFalse);
    expect(connections, hasLength(1));
    setState(AppLifecycleState.hidden);
    setState(AppLifecycleState.inactive);
    setState(AppLifecycleState.resumed);
    await tester.pump();
    expect(connections, hasLength(2));
    expect(link.online, isFalse);
    connections.last.emit(samples['accepted']);
    first.emit(samples['initial']);
    await tester.idle();
    await tester.pump();
    expect(find.text('72%'), findsOneWidget);
    await tester.pumpWidget(const SizedBox.shrink());
  });

  for (final ping in [true, false]) {
    testWidgets('socket closes while sending ${ping ? "heartbeat" : "patch"}', (
      tester,
    ) async {
      await tester.pumpWidget(RemoteApp(link));
      final socket = connections.single;
      socket.emit(samples['initial']);
      await tester.idle();
      await tester.pump();
      socket.sink.closed = true;
      if (!ping) link.set('sensitivity', 98);
      await tester.pump(
        ping ? const Duration(seconds: 4) : const Duration(milliseconds: 50),
      );
      expect(link.state, LinkState.offline);
      await tester.pump(const Duration(seconds: 1));
      expect(connections, hasLength(2));
      expect(link.online, isFalse);
      connections.last.emit(samples['accepted']);
      await tester.idle();
      await tester.pump();
      expect(find.text('72%'), findsOneWidget);
      expect(connections.last.sink.sent, isEmpty);
      await tester.pumpWidget(const SizedBox.shrink());
    });
  }
  testWidgets(
    'large landscape layout names controls and exposes current values',
    (tester) async {
      tester.view.physicalSize = const Size(1024, 768);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      await tester.pumpWidget(RemoteApp(link));
      connections.single.emit(samples['initial']);
      await tester.idle();
      await tester.pump();
      expect(find.byType(Slider), findsNWidgets(4));
      final control = tester.getSemantics(
        find.bySemanticsLabel('Чувствительность'),
      );
      expect(control.label, 'Чувствительность');
      expect(control.value, '50%');
      expect(
        tester.getSize(find.byType(Slider).first).width,
        lessThanOrEqualTo(500),
      );
      await tester.pumpWidget(const SizedBox.shrink());
    },
  );

  testWidgets('no socket for malformed pairing codes', (tester) async {
    for (final code in ['', '00123', '123456789', '1234567a']) {
      final invalid = RemoteLink(url.replace(fragment: code), open: link.open);
      invalid.connect();
      expect(invalid.state, LinkState.rejected);
      invalid.dispose();
    }
    expect(connections, isEmpty);
  });
}
