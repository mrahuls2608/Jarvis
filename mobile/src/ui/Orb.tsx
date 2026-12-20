import { useEffect, useRef } from "react";
import { Animated, Easing, Pressable, StyleSheet, Text, View } from "react-native";
import type { EngineState } from "../../modules/jarvis-engine";
import type { Palette } from "./theme";

const LABEL: Record<EngineState, string> = {
  OFF: "Tap to start",
  STANDBY: "Sleeping · say start",
  LISTENING: "Listening…",
  HEARING: "Hearing you…",
  THINKING: "Thinking…",
  SPEAKING: "Speaking…",
  IN_CALL: "On a call",
};

/** The cloud face: green when off, red when on. Tap to switch driving mode. Grows with your voice. */
export function Orb({ state, level, running, onPress, c }: {
  state: EngineState; level: number; running: boolean; onPress: () => void; c: Palette;
}) {
  const scale = useRef(new Animated.Value(1)).current;
  const pulse = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    Animated.timing(scale, { toValue: 1 + Math.min(level, 1) * 0.18, duration: 110, useNativeDriver: true }).start();
  }, [level, scale]);

  useEffect(() => {
    if (!running) { pulse.stopAnimation(); pulse.setValue(0); return; }
    const loop = Animated.loop(Animated.sequence([
      Animated.timing(pulse, { toValue: 1, duration: 1400, easing: Easing.out(Easing.quad), useNativeDriver: true }),
      Animated.timing(pulse, { toValue: 0, duration: 0, useNativeDriver: true }),
    ]));
    loop.start();
    return () => loop.stop();
  }, [running, pulse]);

  const color = running ? c.on : c.off;
  return (
    <View style={styles.wrap}>
      <Pressable onPress={onPress} accessibilityRole="button" accessibilityLabel={running ? "Stop driving mode" : "Start driving mode"}>
        <View style={styles.center}>
          <Animated.View style={[styles.ring, { borderColor: color, opacity: pulse.interpolate({ inputRange: [0, 1], outputRange: [0.6, 0] }), transform: [{ scale: pulse.interpolate({ inputRange: [0, 1], outputRange: [1, 1.6] }) }] }]} />
          <Animated.View style={[styles.orb, { backgroundColor: color, transform: [{ scale }] }]}>
            <View style={styles.eyes}>
              <View style={styles.eye} />
              <View style={styles.eye} />
            </View>
            <View style={[styles.mouth, state === "SPEAKING" && styles.mouthOpen]} />
          </Animated.View>
        </View>
      </Pressable>
      <Text style={[styles.label, { color: c.sub }]}>{LABEL[state]}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { alignItems: "center", paddingVertical: 12 },
  center: { width: 150, height: 150, alignItems: "center", justifyContent: "center" },
  ring: { position: "absolute", width: 130, height: 130, borderRadius: 65, borderWidth: 3 },
  orb: { width: 120, height: 120, borderRadius: 60, alignItems: "center", justifyContent: "center", shadowColor: "#000", shadowOpacity: 0.2, shadowRadius: 12, shadowOffset: { width: 0, height: 6 }, elevation: 6 },
  eyes: { flexDirection: "row", gap: 22, marginBottom: 10 },
  eye: { width: 12, height: 16, borderRadius: 6, backgroundColor: "#FFFFFF" },
  mouth: { width: 28, height: 6, borderRadius: 3, backgroundColor: "#FFFFFF" },
  mouthOpen: { height: 14, borderRadius: 7 },
  label: { marginTop: 4, fontSize: 15, fontWeight: "600" },
});
