import { useEffect } from "react";
import type { StyleProp, ViewStyle } from "react-native";
import Animated, { cancelAnimation, Easing, useAnimatedStyle, useReducedMotion, useSharedValue, withRepeat, withTiming } from "react-native-reanimated";

/** A dot that breathes while `on` (state indication: Jarvis is listening). */
export function Pulse({ on, style }: { on: boolean; style: StyleProp<ViewStyle> }) {
  const v = useSharedValue(0);
  const reduced = useReducedMotion();
  useEffect(() => {
    if (on && !reduced) v.set(withRepeat(withTiming(1, { duration: 800, easing: Easing.bezier(0.77, 0, 0.175, 1) }), -1, true));
    else { cancelAnimation(v); v.set(withTiming(0, { duration: 150 })); }
  }, [on, reduced, v]);
  const a = useAnimatedStyle(() => ({ opacity: 1 - v.get() * 0.6, transform: [{ scale: 1 + v.get() * 0.5 }] }));
  return <Animated.View style={[style, a]} />;
}
