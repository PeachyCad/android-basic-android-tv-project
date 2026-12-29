import 'dart:async';
import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'shared/style.dart';

void main() => mainShell();

@pragma('vm:entry-point')
void mainShell() {
  WidgetsFlutterBinding.ensureInitialized();
  SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
  runApp(
    MaterialApp(
      debugShowCheckedModeBanner: false,
      theme: theme,
      home: const Shell(),
    ),
  );
}

class Shell extends StatefulWidget {
  const Shell({super.key});
  @override
  State<Shell> createState() => _ShellState();
}

class _ShellState extends State<Shell> {
  static const channel = MethodChannel('lumositty/tv');
  static const launch = 3, retry = 4;
  final focus = FocusNode();
  String? url, issue, audio;
  String source = 'system';
  int index = launch;
  int beforeRetry = launch;
  bool sourceRestored = false;

  bool get stacked => MediaQuery.orientationOf(context) == Orientation.portrait;
  bool pending = false, starting = false, initialized = false;
  late final Timer poll;

  @override
  void initState() {
    super.initState();
    channel.setMethodCallHandler((call) async {
      if (mounted && call.method == 'audio') {
        focus.requestFocus();
        setState(() {
          audio = call.arguments as String?;
          index = audio == null ? launch : alternative;
        });
      }
    });
    refresh();
    poll = Timer.periodic(const Duration(seconds: 5), (_) {
      if (!pending && (issue == null || issue == 'Нет локальной сети IPv4')) {
        refresh(background: true);
      }
    });
  }

  @override
  void dispose() {
    channel.setMethodCallHandler(null);
    poll.cancel();
    focus.dispose();
    super.dispose();
  }

  int get alternative => source == 'system' ? 1 : 2;

  Future<void> refresh({bool background = false}) async {
    if (starting) return;
    starting = true;
    String? address, error, saved;
    try {
      final reply = await channel.invokeMapMethod<String, String>('start');
      address = reply?['url'];
      error = reply?['issue'];
      saved = reply?['source'];
    } on PlatformException {
      error = 'Ошибка запуска сервера';
    } finally {
      starting = false;
    }
    if (!mounted) return;
    if (background && url == address && issue == error && sourceRestored) {
      return;
    }
    setState(() {
      url = address;
      if (!background && error != null && index == launch && !pending) {
        beforeRetry = launch;
        index = retry;
      }
      issue = error;
      if (index == retry && issue == null) index = beforeRetry;
      if (!sourceRestored && sources.containsKey(saved)) {
        source = saved!;
        sourceRestored = true;
      }
      initialized = true;
    });
  }

  Future<void> choose(int i) async {
    if (pending || !initialized) return;
    if (i == retry) {
      if (starting) return;
      setState(() {
        issue = null;
        index = launch;
      });
      await refresh();
      return;
    }
    setState(() {
      pending = true;
      index = i;
    });
    try {
      if (i == launch) {
        final result = await channel.invokeMethod<String>('open', source);
        if (mounted) {
          setState(() {
            audio = result;
            index = result == null ? launch : alternative;
          });
        }
      } else {
        final next = sources.keys.elementAt(i);
        await channel.invokeMethod<void>('source', next);
        if (mounted) {
          setState(() {
            source = next;
            sourceRestored = true;
            index = launch;
            audio = null;
          });
        }
      }
    } on PlatformException catch (e) {
      if (mounted) setState(() => audio = e.message ?? 'Нет доступа к звуку');
    } finally {
      if (mounted) setState(() => pending = false);
    }
  }

  KeyEventResult key(FocusNode node, KeyEvent event) {
    if (event is KeyUpEvent) return KeyEventResult.ignored;
    final k = event.logicalKey;
    if (k == LogicalKeyboardKey.select ||
        k == LogicalKeyboardKey.enter ||
        k == LogicalKeyboardKey.gameButtonA) {
      if (event is KeyDownEvent) choose(index);
    } else if (k == LogicalKeyboardKey.arrowUp) {
      if (!pending && index > 0 && (index != retry || stacked)) {
        setState(() => index = index == retry ? beforeRetry : index - 1);
      }
    } else if (k == LogicalKeyboardKey.arrowDown) {
      if (!pending && index < launch) {
        setState(() => index++);
      } else if (stacked && index == launch) {
        focusRetry();
      }
    } else if (k == LogicalKeyboardKey.arrowLeft) {
      if (!pending && index == retry) setState(() => index = beforeRetry);
    } else if (k == LogicalKeyboardKey.arrowRight) {
      focusRetry();
    } else {
      return KeyEventResult.ignored;
    }
    return KeyEventResult.handled;
  }

  void focusRetry() {
    if (pending || issue == null || index == retry) return;
    beforeRetry = index;
    setState(() => index = retry);
  }

  Widget button(int i, String label) {
    final radio = i < launch;
    final selected = radio && sources.keys.elementAt(i) == source;
    final active = index == i;
    final color = active ? bg : ink;
    return Semantics(
      key: ValueKey('control-$i'),
      button: !radio,
      inMutuallyExclusiveGroup: radio,
      checked: radio ? selected : null,
      focused: active,
      focusable: true,
      child: GestureDetector(
        onTap: () => choose(i),
        child: Container(
          height: radio
              ? 52
              : i == launch
              ? 66
              : 60,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(9),
            color: active
                ? ink
                : radio
                ? Colors.transparent
                : panel,
          ),
          child: Row(
            mainAxisAlignment: radio
                ? MainAxisAlignment.start
                : MainAxisAlignment.center,
            children: [
              if (radio) ...[
                const SizedBox(width: 12),
                Container(
                  width: 22,
                  height: 22,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    border: Border.all(width: 2, color: color),
                  ),
                  alignment: Alignment.center,
                  child: selected
                      ? Container(
                          width: 12,
                          height: 12,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            color: color,
                          ),
                        )
                      : null,
                ),
                const SizedBox(width: 15),
              ],
              Flexible(
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  child: Text(
                    label,
                    style: TextStyle(
                      fontSize: radio
                          ? 23
                          : i == launch
                          ? 22
                          : 20,
                      fontWeight: radio ? FontWeight.w500 : FontWeight.bold,
                      color: color,
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  String get hint => pending
      ? 'Подождите…'
      : audio ??
            switch (source) {
              'demo' => 'Тестовый сигнал без записи звука',
              'mic' => 'Разрешите доступ к микрофону',
              _ => 'Подтвердите захват звука при запуске',
            };

  Widget remote() => Column(
    children: [
      const FittedBox(
        fit: BoxFit.scaleDown,
        child: Text(
          'Пульт на телефоне',
          style: TextStyle(fontSize: 26, fontWeight: FontWeight.bold),
        ),
      ),
      if (url != null) ...[
        const SizedBox(height: 24),
        QrImageView(
          data: url!,
          size: 222,
          backgroundColor: Colors.white,
          padding: const EdgeInsets.all(24),
        ),
        const SizedBox(height: 21),
        const FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            'Сканируйте QR в той же сети Wi-Fi',
            style: TextStyle(fontSize: 18),
          ),
        ),
        const SizedBox(height: 16),
        SizedBox(
          width: 382,
          child: FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(
              url!,
              style: const TextStyle(fontSize: 18, fontFamily: 'monospace'),
            ),
          ),
        ),
        const Spacer(),
        const Text(
          'Пульт доступен',
          style: TextStyle(fontSize: 17, color: dim),
        ),
      ] else ...[
        const Spacer(),
        Text(
          issue ?? 'Запускаем пульт…',
          textAlign: TextAlign.center,
          style: const TextStyle(fontSize: 23, fontWeight: FontWeight.w600),
        ),
        if (issue != null) ...[
          const SizedBox(height: 12),
          const Text(
            'Светомузыка работает без пульта',
            style: TextStyle(fontSize: 17, color: dim),
          ),
          const SizedBox(height: 36),
          SizedBox(width: 246, child: button(retry, 'Повторить')),
        ],
        const Spacer(),
      ],
    ],
  );

  @override
  Widget build(BuildContext context) => Scaffold(
    body: Focus(
      focusNode: focus,
      autofocus: true,
      onKeyEvent: key,
      child: SizedBox.expand(
        child: FittedBox(
          child: SizedBox(
            width: stacked ? 506 : 960,
            height: stacked ? 1040 : 540,
            child: MediaQuery.withClampedTextScaling(
              maxScaleFactor: 1.1,
              child: Stack(
                children: [
                  const Positioned(left: 56, top: 43, child: Brand()),
                  const Positioned(
                    left: 56,
                    top: 113,
                    width: 394,
                    child: FittedBox(
                      fit: BoxFit.scaleDown,
                      alignment: Alignment.centerLeft,
                      child: Text(
                        'Источник звука',
                        style: TextStyle(
                          fontSize: 40,
                          fontWeight: FontWeight.w600,
                          letterSpacing: -1,
                        ),
                      ),
                    ),
                  ),
                  for (int i = 0; i < sources.length; i++)
                    Positioned(
                      left: 56,
                      top: 184 + i * 56.0,
                      width: 394,
                      child: button(i, sources.values.elementAt(i)),
                    ),
                  Positioned(
                    left: 56,
                    top: 361,
                    width: 394,
                    height: 56,
                    child: Align(
                      alignment: Alignment.centerLeft,
                      child: Text(
                        hint,
                        style: TextStyle(
                          fontSize: 18,
                          height: 1.2,
                          color: audio == null ? dim : ink,
                        ),
                      ),
                    ),
                  ),
                  Positioned(
                    left: 56,
                    top: 424,
                    width: 394,
                    child: button(launch, 'Запустить светомузыку'),
                  ),
                  Positioned(
                    left: stacked ? 56 : 493,
                    top: stacked ? 526 : 48,
                    width: stacked ? 394 : 1,
                    height: stacked ? 1 : 442,
                    child: const ColoredBox(color: Color(0xff404040)),
                  ),
                  Positioned(
                    left: stacked ? 62 : 523,
                    top: stacked ? 563 : 46,
                    width: 382,
                    height: 432,
                    child: remote(),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    ),
  );
}
