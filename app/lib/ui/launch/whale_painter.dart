import 'dart:ui' as ui;
import 'package:flutter/material.dart';
import '../shell/xixi_mark.dart';
class WhaleScene {
  WhaleScene({required this.dark,this.icon,TextStyle? text});
  final bool dark;
  final ui.Image? icon;
  void dispose(){}
}
class WhalePainter extends CustomPainter {
  WhalePainter({required this.scene,required this.cover,required this.progress}) : super(repaint:progress);
  final WhaleScene scene;
  final Rect cover;
  final Animation<double> progress;
  @override void paint(Canvas canvas, Size size) {
    final scale = size.shortestSide / 480 * (.90 + .10 * progress.value);
    canvas.save();
    canvas.translate(size.width / 2, size.height / 2);
    canvas.scale(scale);
    canvas.translate(-54, -54);
    canvas.drawPath(BrandGlyph.body,Paint()..shader = scene.dark ? BrandGlyph.tailDark : BrandGlyph.tailLight);
    canvas.restore();
  }
  @override bool shouldRepaint(WhalePainter old) => old.scene != scene || old.cover != cover;
}
