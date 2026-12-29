import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:web_socket_channel/web_socket_channel.dart';

import '../shared/settings.dart';

enum LinkState { connecting, offline, syncing, online, rejected }

class RemoteLink extends ChangeNotifier {
  RemoteLink(this.address, {this.open = WebSocketChannel.connect});

  final Uri address;
  final WebSocketChannel Function(Uri) open;
  Settings? settings;
  LinkState state = LinkState.connecting;
  String? issue;
  bool restored = false;
  bool get online => state == LinkState.online;
  WebSocketChannel? _channel;
  Timer? _retry, _watchdog, _heartbeat, _flush;
  final _pending = <String, int>{};
  int _attempt = 0;

  void connect() {
    // A lifecycle transition cannot fix an invalid pairing code.
    if (state == LinkState.rejected) return;
    _reset();
    issue = null;
    if (!RegExp(r'^[0-9]{8}$').hasMatch(address.fragment) ||
        address.host.isEmpty ||
        address.scheme != 'http') {
      _reject('Откройте полный адрес с экрана ТВ, включая код после #.');
      return;
    }
    state = settings == null ? LinkState.connecting : LinkState.offline;
    notifyListeners();
    final uri = Uri(
      scheme: 'ws',
      host: address.host,
      port: address.port,
      path: '/ws/${address.fragment}',
    );
    try {
      final socket = _channel = open(uri);
      void lost() {
        if (_channel != socket) return;
        if (socket.closeCode == 1008) {
          _reject('Проверьте код после # или отсканируйте QR ещё раз.');
        } else {
          _disconnect();
        }
      }

      _watchdog = Timer(const Duration(seconds: 10), lost);
      socket.ready.then((_) {
        if (_channel == socket && !online) {
          state = LinkState.syncing;
          notifyListeners();
        }
      }, onError: (Object e) => lost());
      socket.stream.listen(
        (message) {
          if (_channel != socket) return;
          try {
            final data = jsonDecode(message as String);
            if (data['type'] == 'error') {
              if (!online) return lost();
              issue = data['code'] == 'storage'
                  ? 'Не удалось сохранить настройки на ТВ'
                  : 'ТВ отклонил изменение';
              notifyListeners();
              return;
            }
            if (data['type'] != 'pong') {
              final next = Settings.snapshot(data);
              restored = !online && settings != null;
              settings = next;
              _attempt = 0;
              issue = null;
              state = LinkState.online;
              _heartbeat ??= Timer.periodic(
                const Duration(seconds: 4),
                (_) => _send('{"type":"ping"}'),
              );
              notifyListeners();
            }
            if (online) {
              _watchdog?.cancel();
              _watchdog = Timer(const Duration(seconds: 10), lost);
            }
          } on Object {
            lost();
          }
        },
        onDone: lost,
        onError: (Object e) => lost(),
        cancelOnError: true,
      );
    } on Exception {
      _disconnect();
    }
  }

  void _send(String message) {
    final socket = _channel;
    if (!online || socket == null) return;
    try {
      socket.sink.add(message);
    } on StateError {
      // A close can race the timer before the stream delivers onDone.
      _disconnect();
    } on WebSocketChannelException {
      _disconnect();
    }
  }

  void set(String key, int value) {
    if (!online) return;
    Settings.validate(key, value);
    _pending[key] = value;
    _flush ??= Timer(const Duration(milliseconds: 40), () {
      _flush = null;
      _send(Settings.patch(_pending));
      _pending.clear();
    });
  }

  void _reset() {
    _retry?.cancel();
    _heartbeat?.cancel();
    _heartbeat = null;
    _watchdog?.cancel();
    _flush?.cancel();
    _flush = null;
    _pending.clear();
    final old = _channel;
    _channel = null;
    old?.sink.close();
  }

  void suspend() {
    if (state == LinkState.rejected) return;
    _reset();
    state = LinkState.offline;
    notifyListeners();
  }

  void _reject(String reason) {
    _reset();
    issue = reason;
    state = LinkState.rejected;
    notifyListeners();
  }

  void _disconnect() {
    issue = null;
    suspend();
    _retry = Timer(Duration(seconds: 1 << (_attempt++).clamp(0, 3)), connect);
  }

  @override
  void dispose() {
    _reset();
    super.dispose();
  }
}
