import { useEffect } from "react";
import { StyleSheet, View } from "react-native";
import Animated, {
  cancelAnimation, Easing, useAnimatedStyle, useReducedMotion, useSharedValue, withRepeat, withTiming,
  type SharedValue,
} from "react-native-reanimated";
import Svg, { Defs, LinearGradient, Line, Polygon, Stop } from "react-native-svg";

const DASHES = 6;

/**
 * The road under the cloud. Lane markings rush towards you while driving mode is on
 * (state indication) and stand still when it's off. Transforms only, on the UI thread.
 */
export function Road({ moving, dark, width, height = 130 }: { moving: boolean; dark: boolean; width: number; height?: number }) {
  const p = useSharedValue(0);
  const reduced = useReducedMotion();
  useEffect(() => {
    if (moving && !reduced) {
      p.set(0);
      p.set(withRepeat(withTiming(1, { duration: 650, easing: Easing.linear }), -1, false));
    } else {
      cancelAnimation(p);
    }
  }, [moving, reduced, p]);

  const top = width * 0.07;   // half-width of the road at the horizon
  const bottom = width * 0.4; // half-width at the bottom edge
  const cx = width / 2;
  const asphalt = dark ? ["#1B2640", "#2B3A5C"] : ["#4D5F80", "#33425E"];

  return (
    <View pointerEvents="none" style={{ width, height }}>
      <Svg width={width} height={height} style={StyleSheet.absoluteFill}>
        <Defs>
          <LinearGradient id="asphalt" x1="0" y1="0" x2="0" y2="1">
            <Stop offset="0" stopColor={asphalt[0]} stopOpacity={0} />
            <Stop offset="0.3" stopColor={asphalt[0]} stopOpacity={0.9} />
            <Stop offset="0.75" stopColor={asphalt[1]} stopOpacity={0.9} />
            <Stop offset="1" stopColor={asphalt[1]} stopOpacity={0} />
          </LinearGradient>
          <LinearGradient id="edge" x1="0" y1="0" x2="0" y2="1">
            <Stop offset="0" stopColor="#FFFFFF" stopOpacity={0} />
            <Stop offset="0.7" stopColor="#FFFFFF" stopOpacity={0.75} />
            <Stop offset="1" stopColor="#FFFFFF" stopOpacity={0} />
          </LinearGradient>
        </Defs>
        <Polygon points={`${cx - top},0 ${cx + top},0 ${cx + bottom},${height} ${cx - bottom},${height}`} fill="url(#asphalt)" />
        <Line x1={cx - top * 0.85} y1={0} x2={cx - bottom * 0.9} y2={height} stroke="url(#edge)" strokeWidth={3} />
        <Line x1={cx + top * 0.85} y1={0} x2={cx + bottom * 0.9} y2={height} stroke="url(#edge)" strokeWidth={3} />
      </Svg>
      {Array.from({ length: DASHES }, (_, i) => <Dash key={i} i={i} p={p} cx={cx} height={height} />)}
    </View>
  );
}

function Dash({ i, p, cx, height }: { i: number; p: SharedValue<number>; cx: number; height: number }) {
  const style = useAnimatedStyle(() => {
    const d = (i + p.get()) / DASHES;     // 0 at the horizon, 1 at the bottom
    const depth = d * d;                   // perspective: closer dashes move faster
    return {
      opacity: Math.min(1, d * 2.5, (1 - d) * 4),
      transform: [{ translateY: depth * height - 12 }, { scale: 0.18 + depth * 0.95 }],
    };
  });
  return <Animated.View style={[styles.dash, { left: cx - 4 }, style]} />;
}

const styles = StyleSheet.create({
  dash: { position: "absolute", top: 0, width: 8, height: 26, borderRadius: 3, backgroundColor: "rgba(255,255,255,0.92)" },
});
