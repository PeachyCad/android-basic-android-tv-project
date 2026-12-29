import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:flutter/semantics.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lumositty/main_shell.dart';
import 'package:lumositty/shared/style.dart';
import 'package:qr_flutter/qr_flutter.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('lumositty/tv');
  const url = 'http://192.168.100.123:8787/#01234567';
  const ready = {'url': url, 'source': 'system'};
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  Future<void> show(
    WidgetTester tester,
    Future<dynamic> Function(MethodCall call) native,
  ) async {
    messenger.setMockMethodCallHandler(channel, native);
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(MaterialApp(theme: theme, home: const Shell()));
    await tester.pump();
  }

  Future<void> press(WidgetTester tester, LogicalKeyboardKey key) async {
    await tester.sendKeyEvent(key);
    await tester.pump();
  }

  SemanticsProperties control(WidgetTester tester, int i) =>
      tester.widget<Semantics>(find.byKey(ValueKey('control-$i'))).properties;

  Future<void> audio(WidgetTester tester, String? message) async {
    await messenger.handlePlatformMessage(
      channel.name,
      channel.codec.encodeMethodCall(MethodCall('audio', message)),
      (_) {},
    );
    await tester.pump();
  }

  testWidgets(
    'Сервер сначала открывает порт и только затем показывает QR и URL',
    (tester) async {
      final pending = Completer<Map<String, String>>();
      await show(tester, (_) => pending.future);
      expect(find.text('Запускаем пульт…'), findsOneWidget);
      expect(find.byType(QrImageView), findsNothing);
      pending.complete(ready);
      await tester.pumpAndSettle();
      expect(find.byType(QrImageView), findsOneWidget);
      expect(find.text(url), findsOneWidget);
      expect(control(tester, 3).focused, isTrue);
    },
  );

  testWidgets('Занятый порт оставляет доступ к запуску и даёт повторить', (
    tester,
  ) async {
    var attempts = 0;
    await show(
      tester,
      (_) async => ++attempts == 1
          ? {'issue': 'Порт 8787 занят', 'source': 'demo'}
          : ready,
    );
    expect(find.text('Порт 8787 занят'), findsOneWidget);
    expect(find.text(url), findsNothing);
    expect(control(tester, 4).focused, isTrue);
    expect(control(tester, 2).checked, isTrue);
    await press(tester, LogicalKeyboardKey.arrowLeft);
    expect(control(tester, 3).focused, isTrue);
    await press(tester, LogicalKeyboardKey.arrowRight);
    await press(tester, LogicalKeyboardKey.enter);
    expect(find.text(url), findsOneWidget);
    expect(control(tester, 3).focused, isTrue);
    expect(attempts, 2);
  });

  testWidgets(
    'D-pad отделяет выбор от фокуса, возврат восстанавливает запуск',
    (tester) async {
      final calls = <MethodCall>[];
      await show(tester, (call) async {
        if (call.method == 'start') return ready;
        calls.add(call);
        return null;
      });
      await press(tester, LogicalKeyboardKey.arrowUp);
      expect(control(tester, 0).checked, isTrue);
      expect(control(tester, 2).focused, isTrue);
      await press(tester, LogicalKeyboardKey.select);
      expect(control(tester, 2).checked, isTrue);
      expect(control(tester, 3).focused, isTrue);
      await press(tester, LogicalKeyboardKey.enter);
      expect(calls.map((c) => c.method), ['source', 'open']);
      expect(calls.map((c) => c.arguments), ['demo', 'demo']);
      await press(tester, LogicalKeyboardKey.arrowUp);
      await audio(tester, null);
      expect(control(tester, 3).focused, isTrue);
      await tester.pump(const Duration(seconds: 5));
      expect(control(tester, 2).checked, isTrue);
    },
  );

  testWidgets('Отказ и отзыв захвата предлагают альтернативу без автозапуска', (
    tester,
  ) async {
    var requests = 0;
    await show(tester, (call) async {
      if (call.method == 'start') return ready;
      if (call.method == 'open') {
        requests++;
        return 'Нет доступа к звуку';
      }
      return null;
    });
    await press(tester, LogicalKeyboardKey.enter);
    expect(find.text('Нет доступа к звуку'), findsOneWidget);
    expect(control(tester, 1).focused, isTrue);
    expect(control(tester, 0).checked, isTrue);
    await press(tester, LogicalKeyboardKey.enter);
    expect(control(tester, 1).checked, isTrue);
    expect(find.text('Нет доступа к звуку'), findsNothing);
    await audio(tester, 'Доступ к захвату отозван');
    expect(find.text('Доступ к захвату отозван'), findsOneWidget);
    expect(control(tester, 2).focused, isTrue);
    expect(requests, 1);
  });

  testWidgets('После смены сети старый QR скрывается, затем заменяется', (
    tester,
  ) async {
    var starts = 0;
    await show(
      tester,
      (_) async => switch (++starts) {
        1 => ready,
        2 => {'issue': 'Нет локальной сети IPv4'},
        _ => {'url': 'http://10.0.0.2:8787/#01234567'},
      },
    );
    await tester.pump(const Duration(seconds: 5));
    await tester.pump();
    expect(find.byType(QrImageView), findsNothing);
    expect(find.text('Нет локальной сети IPv4'), findsOneWidget);
    await tester.pump(const Duration(seconds: 5));
    await tester.pump();
    expect(find.text('http://10.0.0.2:8787/#01234567'), findsOneWidget);
    expect(control(tester, 3).focused, isTrue);
  });

  testWidgets('В узком окне QR идёт под источниками и сохраняется фокус', (
    tester,
  ) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(1080, 1920);
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    await show(tester, (_) async => ready);
    await press(tester, LogicalKeyboardKey.arrowUp);
    final qr = find.byType(QrImageView);
    final launch = find.byKey(const ValueKey('control-3'));
    expect(
      tester.getTopLeft(qr).dy,
      greaterThan(tester.getBottomLeft(launch).dy),
    );
    expect(
      tester.getTopRight(qr).dx - tester.getTopLeft(qr).dx,
      greaterThan(360),
    );
    tester.view.physicalSize = const Size(1920, 1080);
    await tester.pumpAndSettle();
    expect(
      tester.getTopLeft(qr).dx,
      greaterThan(tester.getTopRight(launch).dx),
    );
    expect(control(tester, 2).focused, isTrue);
  });

  testWidgets('Фоновая потеря сети не уводит фокус с запуска', (tester) async {
    var attempts = 0;
    await show(
      tester,
      (_) async =>
          ++attempts == 1 ? ready : {'issue': 'Нет локальной сети IPv4'},
    );
    await tester.pump(const Duration(seconds: 5));
    await tester.pump();
    expect(control(tester, 3).focused, isTrue);
    await press(tester, LogicalKeyboardKey.arrowUp);
    await press(tester, LogicalKeyboardKey.arrowRight);
    expect(control(tester, 4).focused, isTrue);
    await press(tester, LogicalKeyboardKey.arrowLeft);
    expect(control(tester, 2).focused, isTrue);
  });

  testWidgets(
    'После ошибки канала повтор восстанавливает сохранённый источник',
    (tester) async {
      var attempts = 0;
      await show(tester, (_) async {
        if (++attempts == 1) throw PlatformException(code: 'initialization');
        return {'url': url, 'source': 'demo'};
      });
      expect(control(tester, 4).focused, isTrue);
      await press(tester, LogicalKeyboardKey.enter);
      expect(control(tester, 2).checked, isTrue);
    },
  );

  testWidgets('В узком окне повтор доступен по вертикали', (tester) async {
    tester.view.physicalSize = const Size(900, 1400);
    addTearDown(tester.view.resetPhysicalSize);
    await show(
      tester,
      (_) async => {'issue': 'Порт 8787 занят', 'source': 'demo'},
    );
    expect(control(tester, 4).focused, isTrue);
    await press(tester, LogicalKeyboardKey.arrowUp);
    expect(control(tester, 3).focused, isTrue);
    await press(tester, LogicalKeyboardKey.arrowDown);
    expect(control(tester, 4).focused, isTrue);
  });
}
