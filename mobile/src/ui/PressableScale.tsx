import { Pressable, StyleSheet, type PressableProps, type StyleProp, type ViewStyle } from "react-native";
import Animated, { useAnimatedStyle, useSharedValue, withTiming } from "react-native-reanimated";
import { EASE_OUT } from "./motion";

/** Press feedback: shrinks to 97% on press-in (120 ms), commits on press-out. */
export function PressableScale({ style, children, ...rest }: Omit<PressableProps, "style" | "children"> & { style?: StyleProp<ViewStyle>; children: React.ReactNode }) {
  const s = useSharedValue(1);
  const anim = useAnimatedStyle(() => ({ transform: [{ scale: s.get() }] }));
  // The press target wraps the styled view, so it must take the same share of a row (flex) for layouts like segmented controls.
  const flex = StyleSheet.flatten(style)?.flex;
  return (
    <Pressable
      {...rest}
      style={flex !== undefined ? { flex } : undefined}
      onPressIn={(e) => { s.set(withTiming(0.97, { duration: 120, easing: EASE_OUT })); rest.onPressIn?.(e); }}
      onPressOut={(e) => { s.set(withTiming(1, { duration: 160, easing: EASE_OUT })); rest.onPressOut?.(e); }}
      hitSlop={rest.hitSlop ?? 8}
      pressRetentionOffset={16}
    >
      <Animated.View style={[style, anim]}>{children}</Animated.View>
    </Pressable>
  );
}
