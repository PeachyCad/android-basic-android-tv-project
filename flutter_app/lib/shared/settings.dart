import 'dart:convert';

const scales = {
  'sensitivity': ('Чувствительность', 100, '%'),
  'smoothing': ('Сглаживание', 100, '%'),
  'hue': ('Оттенок', 359, '°'),
  'brightness': ('Яркость', 100, '%'),
};

class Settings {
  final String source;
  final Map<String, int> values;
  Settings(this.source, this.values);

  static int validate(String key, Object? value) {
    final scale = scales[key];
    if (scale == null || value is! int || value < 0 || value > scale.$2) {
      throw const FormatException('Invalid setting');
    }
    return value;
  }

  factory Settings.snapshot(dynamic data) {
    if (data is! Map || data.length != 2 || data['type'] != 'snapshot') {
      throw const FormatException();
    }
    final raw = data['settings'];
    if (raw is! Map ||
        raw.length != scales.length + 1 ||
        !const ['system', 'mic', 'demo'].contains(raw['source'])) {
      throw const FormatException();
    }
    return Settings(raw['source'], {
      for (final key in scales.keys) key: validate(key, raw[key]),
    });
  }

  static String patch(Map<String, Object?> fields) {
    if (fields.isEmpty) throw const FormatException();
    fields.forEach(validate);
    return jsonEncode({'type': 'patch', 'settings': fields});
  }
}
