import 'dart:ui';
abstract final class BrandGlyph {
  static const box = Rect.fromLTWH(22, 22, 64, 64);
  static const aspect = 1.0;
  static const centroid = Offset(54, 54);
  static const tileBox = Rect.fromLTWH(0, 0, 108, 108);
  static final Path body = Path()
    ..moveTo(22, 22)..lineTo(42, 22)..lineTo(54, 40)..lineTo(66, 22)
    ..lineTo(86, 22)..lineTo(64, 54)..lineTo(86, 86)..lineTo(66, 86)
    ..lineTo(54, 68)..lineTo(42, 86)..lineTo(22, 86)..lineTo(44, 54)..close();
  static final Path bubble = Path(), fin = Path(), belly = Path();
  static final Path tile = Path()..addRRect(RRect.fromRectAndRadius(tileBox, const Radius.circular(24)));
  static Shader shade(int a, int b) => Gradient.linear(Offset.zero, const Offset(90,90), [Color(a),Color(b)]);
  static final Shader tailLight = shade(0xff00776c,0xff0c514d);
  static final Shader tailDark = shade(0xffdffff6,0xff64e4cf);
  static final Shader tileFill = shade(0xffedf9f6,0xffa3dfd4);
  static final Shader finLight = tailLight, finDark = tailDark, bellyLight = tailLight, bellyDark = tailDark, bubbleLight = tailLight, bubbleDark = tailDark;
}
