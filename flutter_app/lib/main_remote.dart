import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

import 'remote/link.dart';
import 'remote/setting_slider.dart';
import 'shared/settings.dart';
import 'shared/style.dart';

void main() => runApp(RemoteApp(RemoteLink(Uri.base)));

@pragma('vm:entry-point')
void mainRemote() {
  WidgetsFlutterBinding.ensureInitialized();
  final address = ServicesBinding.instance.platformDispatcher.defaultRouteName;
  runApp(RemoteApp(RemoteLink(Uri.parse(address))));
}

class RemoteApp extends StatefulWidget {
  const RemoteApp(this.link, {super.key});
  final RemoteLink link;

  @override
  State<RemoteApp> createState() => _RemoteAppState();
}

class _RemoteAppState extends State<RemoteApp> {
  RemoteLink get link => widget.link;
  late final AppLifecycleListener lifecycle;

  @override
  void initState() {
    super.initState();
    link.connect();
    lifecycle = AppLifecycleListener(
      onHide: link.suspend,
      onShow: link.connect,
    );
  }

  @override
  void dispose() {
    lifecycle.dispose();
    link.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: theme,
    initialRoute: '/',
    // A named route would overwrite the pairing code in the browser hash.
    onGenerateRoute: (_) => MaterialPageRoute<void>(
      builder: (_) => Scaffold(
        body: SafeArea(
          child: Align(
            alignment: Alignment.topCenter,
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 500),
              child: ListenableBuilder(
                listenable: link,
                builder: (context, _) => _Panel(link),
              ),
            ),
          ),
        ),
      ),
    ),
  );
}

class _Panel extends StatelessWidget {
  const _Panel(this.link);
  final RemoteLink link;

  @override
  Widget build(BuildContext context) {
    final settings = link.settings;
    final (title, details) = switch (link.state) {
      LinkState.online => (
        'Пульт',
        link.restored
            ? 'Связь восстановлена · данные с ТВ'
            : 'Подключено к ТВ · ${link.address.host}',
      ),
      LinkState.offline => ('Связь потеряна', 'Повторяем подключение к ТВ…'),
      LinkState.syncing => ('Синхронизация', 'Загружаем настройки с ТВ…'),
      LinkState.connecting => ('Подключение', 'Соединяемся с ТВ…'),
      LinkState.rejected => ('Нет доступа', 'Проверьте адрес ТВ'),
    };
    return ListView(
      padding: const EdgeInsets.symmetric(horizontal: 24, vertical: 32),
      children: [
        Wrap(
          alignment: WrapAlignment.spaceBetween,
          crossAxisAlignment: WrapCrossAlignment.center,
          runSpacing: 8,
          children: [
            const FittedBox(fit: BoxFit.scaleDown, child: Brand()),
            if (settings != null)
              Text(
                sources[settings.source]!,
                style: const TextStyle(fontSize: 16, color: dim),
              ),
          ],
        ),
        const SizedBox(height: 38),
        Text(
          title,
          style: const TextStyle(
            fontSize: 36,
            height: 1.2,
            letterSpacing: -1,
            fontWeight: FontWeight.bold,
          ),
        ),
        const SizedBox(height: 14),
        Semantics(
          liveRegion: true,
          child: Text(
            link.issue ?? details,
            style: const TextStyle(fontSize: 17, color: dim),
          ),
        ),
        const SizedBox(height: 30),
        const Divider(height: 1, color: Color(0xff404040)),
        const SizedBox(height: 32),
        if (settings != null) ...[
          for (final key in scales.keys)
            SettingSlider(
              key: ValueKey(key),
              field: key,
              value: settings.values[key]!,
              onChanged: link.online ? (v) => link.set(key, v) : null,
            ),
          const SizedBox(height: 16),
          Text(
            link.online
                ? 'Настройки сохраняются на ТВ'
                : 'Последние значения · ввод отключён',
            style: const TextStyle(color: dim, fontSize: 16),
          ),
        ],
        if (link.state == LinkState.offline) ...[
          const SizedBox(height: 20),
          OutlinedButton(
            onPressed: link.connect,
            child: const Text('Повторить сейчас'),
          ),
        ],
      ],
    );
  }
}
