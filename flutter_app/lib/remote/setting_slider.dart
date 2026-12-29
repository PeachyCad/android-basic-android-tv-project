import 'package:material_ui/material_ui.dart';

import '../shared/settings.dart';
import '../shared/style.dart';

class SettingSlider extends StatefulWidget {
  const SettingSlider({
    super.key,
    required this.field,
    required this.value,
    required this.onChanged,
  });

  final String field;
  final int value;
  final ValueChanged<int>? onChanged;

  @override
  State<SettingSlider> createState() => _SettingSliderState();
}

class _SettingSliderState extends State<SettingSlider> {
  int? _drag;

  @override
  void didUpdateWidget(SettingSlider oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.onChanged == null) _drag = null;
  }

  @override
  Widget build(BuildContext context) {
    final (label, max, unit) = scales[widget.field]!;
    final primary = widget.field == 'sensitivity';
    final value = _drag ?? widget.value;
    final change = widget.onChanged;
    return Opacity(
      opacity: change == null ? .55 : 1,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          ExcludeSemantics(
            child: Wrap(
              alignment: WrapAlignment.spaceBetween,
              crossAxisAlignment: WrapCrossAlignment.center,
              spacing: 8,
              children: [
                Text(
                  label,
                  style: TextStyle(
                    fontSize: primary ? 19 : 18,
                    fontWeight: FontWeight.w500,
                  ),
                ),
                Text(
                  '$value$unit',
                  style: TextStyle(
                    fontSize: primary ? 45 : 20,
                    height: 1.2,
                    letterSpacing: primary ? -1.5 : 0,
                    fontWeight: primary ? FontWeight.bold : FontWeight.w500,
                    fontFeatures: const [FontFeature.tabularFigures()],
                  ),
                ),
              ],
            ),
          ),
          SizedBox(height: primary ? 18 : 4),
          SliderTheme(
            data: SliderTheme.of(context).copyWith(
              trackShape: _Track(primary),
              thumbShape: SliderComponentShape.noThumb,
              overlayColor: const Color(0x44ffffff),
              overlayShape: const RoundSliderOverlayShape(overlayRadius: 22),
              showValueIndicator: ShowValueIndicator.never,
              trackHeight: 5,
            ),
            child: SizedBox(
              height: primary ? 60 : 48,
              child: Slider(
                padding: const EdgeInsets.symmetric(horizontal: 6),
                label: label,
                max: max.toDouble(),
                value: value.toDouble(),
                semanticFormatterCallback: (v) => '${v.round()}$unit',
                onChanged: change == null
                    ? null
                    : (v) {
                        setState(() => _drag = v.round());
                        change(v.round());
                      },
                onChangeEnd: (_) => setState(() => _drag = null),
              ),
            ),
          ),
          SizedBox(height: primary ? 42 : 14),
        ],
      ),
    );
  }
}

// Keep Material's hit testing, keyboard handling and slider semantics.
class _Track extends SliderTrackShape with BaseSliderTrackShape {
  const _Track(this.primary);
  final bool primary;

  @override
  void paint(
    PaintingContext context,
    Offset offset, {
    required RenderBox parentBox,
    required SliderThemeData sliderTheme,
    required Animation<double> enableAnimation,
    required TextDirection textDirection,
    required Offset thumbCenter,
    Offset? secondaryOffset,
    bool isDiscrete = false,
    bool isEnabled = false,
  }) {
    final track = getPreferredRect(
      parentBox: parentBox,
      offset: offset,
      sliderTheme: sliderTheme,
    );
    final canvas = context.canvas;
    final paint = Paint()..color = ink;
    final y = thumbCenter.dy;
    if (primary) {
      paint.strokeWidth = 2;
      for (var i = 0; i <= 60; i++) {
        final x = track.left + i * track.width / 60;
        if ((x - thumbCenter.dx).abs() <= 6) continue;
        final h = i % 5 == 0 ? 21 : 11;
        paint.color = x < thumbCenter.dx ? ink : const Color(0xff666666);
        canvas.drawLine(Offset(x, y - h), Offset(x, y + h), paint);
      }
    } else {
      paint
        ..strokeWidth = 5
        ..strokeCap = StrokeCap.round;
      canvas.drawLine(track.centerLeft, thumbCenter, paint);
      paint.color = const Color(0xff575757);
      canvas.drawLine(thumbCenter, track.centerRight, paint);
    }
    paint.color = ink;
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        Rect.fromCenter(
          center: thumbCenter,
          width: primary ? 8 : 12,
          height: primary ? 52 : 31,
        ),
        const Radius.circular(3),
      ),
      paint,
    );
  }
}
