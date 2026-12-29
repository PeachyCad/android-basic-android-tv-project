import 'package:material_ui/material_ui.dart';

const bg = Color(0xff0d0d0d),
    panel = Color(0xff202020),
    ink = Color(0xfff6f6f6),
    dim = Color(0xffb8b8b8),
    warning = ink;
const sources = {'system': 'Звук ТВ', 'mic': 'Микрофон', 'demo': 'Демо'};
final theme = ThemeData(
  brightness: Brightness.dark,
  fontFamily: 'Lumo',
  scaffoldBackgroundColor: bg,
  colorScheme: const ColorScheme.dark(
    primary: ink,
    onPrimary: bg,
    surface: bg,
    onSurface: ink,
    error: ink,
    secondary: ink,
    tertiary: ink,
  ),
);

class Brand extends StatelessWidget {
  const Brand({super.key});
  @override
  Widget build(BuildContext context) => Row(
    children: [
      for (final height in [15.0, 28.0, 20.0, 11.0])
        Container(
          height: height,
          width: 4,
          margin: const EdgeInsets.only(right: 3),
          decoration: BoxDecoration(
            color: ink,
            borderRadius: BorderRadius.circular(1),
          ),
        ),
      const SizedBox(width: 8),
      const Text(
        'Lumositty',
        style: TextStyle(fontSize: 22, fontWeight: FontWeight.bold),
      ),
    ],
  );
}
