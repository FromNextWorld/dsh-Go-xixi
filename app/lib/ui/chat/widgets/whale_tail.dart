import 'package:flutter/material.dart';
const deepSeekBlue = Color(0xFF4D6BFE);
const deepSeekBlueDark = Color(0xFF7A98FB);
Color whaleColorFor(Brightness brightness) => brightness == Brightness.dark ? deepSeekBlueDark : deepSeekBlue;
class WhaleTail extends StatelessWidget {
  const WhaleTail({super.key,this.level=1,required this.color,this.height=20,this.still=false});
  final int level;
  final Color color;
  final double height;
  final bool still;
  @override Widget build(BuildContext context) => SizedBox.square(
    dimension:height,child:CircularProgressIndicator(color:color,strokeWidth:2,value:still ? 0.75 : null));
}
