import { useEffect } from "react";
import { StyleSheet, Text, View } from "react-native";
import Animated, {
  FadeInDown, useAnimatedProps, useAnimatedStyle, useReducedMotion, useSharedValue, withDelay, withSpring, withTiming,
} from "react-native-reanimated";
import Svg, { Circle, Path, Rect } from "react-native-svg";
import { EASE_OUT } from "./motion";
import { Icon } from "./Icon";
import type { Palette } from "./theme";

const AnimatedPath = Animated.createAnimatedComponent(Path);
const W = 280, H = 150;
const ROUTE = "M30 128 L30 100 Q30 88 42 88 L120 88 Q132 88 132 76 L132 52 Q132 40 144 40 L232 40";
const LEN = 360;

/** Shown in the chat when Jarvis starts navigation: the route draws itself, then the pin drops. */
export function MapCard({ place, c, dark, pending }: { place: string; c: Palette; dark: boolean; pending?: boolean }) {
  const reduced = useReducedMotion();
  const draw = useSharedValue(reduced ? 0 : LEN);
  const pin = useSharedValue(reduced ? 0 : -28);
  const pinOpacity = useSharedValue(reduced ? 1 : 0);
  useEffect(() => {
    if (reduced) return;
    draw.set(withTiming(0, { duration: 900, easing: EASE_OUT }));
    pinOpacity.set(withDelay(750, withTiming(1, { duration: 150 })));
    pin.set(withDelay(750, withSpring(0, { duration: 450, dampingRatio: 0.55 })));
  }, [reduced, draw, pin, pinOpacity]);

  const routeProps = useAnimatedProps(() => ({ strokeDashoffset: draw.get() }));
  const pinStyle = useAnimatedStyle(() => ({ opacity: pinOpacity.get(), transform: [{ translateY: pin.get() }] }));

  const land = dark ? "#12151A" : "#EEF3EA";
  const street = dark ? "#262B33" : "#FFFFFF";
  const park = dark ? "#16261F" : "#CFE8C9";
  const water = dark ? "#13202E" : "#BFDBF7";

  return (
    <Animated.View entering={FadeInDown.duration(250).easing(EASE_OUT)} style={[styles.card, { backgroundColor: c.card, borderColor: c.border }]}>
      <View style={styles.map}>
        <Svg width={W} height={H}>
          <Rect x={0} y={0} width={W} height={H} fill={land} />
          <Path d="M0 18 Q70 6 140 20 T280 14 L280 0 L0 0 Z" fill={water} />
          <Rect x={168} y={70} width={80} height={52} rx={14} fill={park} />
          <Rect x={52} y={22} width={52} height={40} rx={10} fill={park} />
          {[28, 88, 40, 128].map((y, i) => <Rect key={`h${i}`} x={0} y={y - 5} width={W} height={10} fill={street} />)}
          {[30, 132, 232].map((x, i) => <Rect key={`v${i}`} x={x - 5} y={0} width={10} height={H} fill={street} />)}
          <Path d={ROUTE} stroke={c.accent} strokeOpacity={0.18} strokeWidth={9} fill="none" strokeLinecap="round" strokeLinejoin="round" />
          <AnimatedPath animatedProps={routeProps} d={ROUTE} stroke={c.accent} strokeWidth={5} fill="none" strokeLinecap="round" strokeLinejoin="round" strokeDasharray={`${LEN} ${LEN}`} />
          <Circle cx={30} cy={128} r={9} fill={c.accent} fillOpacity={0.25} />
          <Circle cx={30} cy={128} r={5.5} fill={c.accent} stroke="#FFFFFF" strokeWidth={2} />
        </Svg>
        <Animated.View style={[styles.pin, pinStyle]}>
          <Svg width={28} height={36} viewBox="0 0 28 36">
            <Path d="M14 35s12-11.6 12-21A12 12 0 0 0 2 14c0 9.4 12 21 12 21z" fill="#FF5A4E" stroke="#FFFFFF" strokeWidth={2} />
            <Circle cx={14} cy={14} r={4.5} fill="#FFFFFF" />
          </Svg>
        </Animated.View>
      </View>
      <View style={styles.footer}>
        <View style={[styles.badge, { backgroundColor: c.accent }]}><Icon name="navigation" size={16} /></View>
        <View style={{ flex: 1 }}>
          <Text style={{ color: c.text, fontWeight: "700", fontSize: 16 }} numberOfLines={1}>{place}</Text>
          <Text style={{ color: c.sub, fontSize: 13 }}>{pending ? "Tap the notification to open Maps" : "Opening Google Maps…"}</Text>
        </View>
      </View>
    </Animated.View>
  );
}

const styles = StyleSheet.create({
  card: { alignSelf: "flex-start", width: W + 2, borderRadius: 20, borderWidth: 1, overflow: "hidden" },
  map: { width: W, height: H },
  pin: { position: "absolute", left: 232 - 14, top: 40 - 34 },
  footer: { flexDirection: "row", alignItems: "center", gap: 10, padding: 12 },
  badge: { width: 32, height: 32, borderRadius: 16, alignItems: "center", justifyContent: "center" },
});
