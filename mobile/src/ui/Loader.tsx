import { useEffect, useState } from "react";
import { StyleSheet, Text, View } from "react-native";
import Animated, {
  Easing, FadeInDown, useAnimatedStyle, useReducedMotion, useSharedValue, withDelay, withRepeat, withSequence, withTiming, ZoomIn,
} from "react-native-reanimated";
import { CloudFace } from "./CloudFace";
import { font } from "./theme";

const MESSAGES = ["Starting the engine…", "Checking the mirrors…", "Tuning the microphone…", "Finding your music…", "Ready to drive."];
const LETTERS = ["J", "A", "R", "V", "I", "S"];
const CURTAIN = Easing.bezier(0.77, 0, 0.175, 1);

/** Opening sequence: the cloud pops in, J-A-R-V-I-S rises letter by letter over a sound wave,
 *  a progress bar fills with driving-themed messages, then the screen lifts like a curtain.
 *  It waits for `ready` (fonts and settings loaded) but never less than ~1.8 s; skipped with reduced motion. */
export function Loader({ ready, onDone }: { ready: boolean; onDone: () => void }) {
  const reduced = useReducedMotion();
  const progress = useSharedValue(0);
  const lift = useSharedValue(0);
  const [pct, setPct] = useState(0);
  const [minDone, setMinDone] = useState(false);

  useEffect(() => {
    if (reduced) { setMinDone(true); return; }
    progress.value = withTiming(0.9, { duration: 1700, easing: Easing.out(Easing.cubic) });
    const start = Date.now();
    const id = setInterval(() => setPct((p) => Math.max(p, Math.min(90, Math.round(((Date.now() - start) / 1700) * 90)))), 60);
    const t = setTimeout(() => setMinDone(true), 1800);
    return () => { clearInterval(id); clearTimeout(t); };
  }, [reduced, progress]);

  useEffect(() => {
    if (!ready || !minDone) return;
    if (reduced) { onDone(); return; }
    setPct(100);
    progress.value = withTiming(1, { duration: 300 });
    lift.value = withDelay(450, withTiming(1, { duration: 800, easing: CURTAIN }));
    const t = setTimeout(onDone, 1300);
    return () => clearTimeout(t);
  }, [ready, minDone, reduced, onDone, progress, lift]);

  const bar = useAnimatedStyle(() => ({ width: `${progress.value * 100}%` }));
  const curtain = useAnimatedStyle(() => ({ transform: [{ translateY: `${-lift.value * 100}%` }] }));
  const msg = MESSAGES[Math.min(MESSAGES.length - 1, Math.floor(pct / 20.5))];

  return (
    <Animated.View style={[StyleSheet.absoluteFill, styles.wrap, curtain]} accessibilityRole="progressbar" accessibilityLabel="Loading Jarvis">
      <Animated.View entering={reduced ? undefined : ZoomIn.duration(700).easing(Easing.out(Easing.back(1.4)))}>
        <CloudFace state="LISTENING" level={0.3} width={170} height={130} />
      </Animated.View>
      <View style={styles.word}>
        {LETTERS.map((l, i) => (
          <Animated.Text key={l + i} entering={reduced ? undefined : FadeInDown.duration(500).delay(350 + i * 70)} style={styles.letter}>{l}</Animated.Text>
        ))}
      </View>
      <View style={styles.wave}>{Array.from({ length: 24 }, (_, i) => <Bar key={i} i={i} still={reduced} />)}</View>
      <View style={styles.box}>
        <View style={styles.row}>
          <Text style={styles.msg}>{msg}</Text>
          <Text style={styles.pct}>{pct}%</Text>
        </View>
        <View style={styles.track}><Animated.View style={[styles.fill, bar]} /></View>
      </View>
    </Animated.View>
  );
}

function Bar({ i, still }: { i: number; still: boolean }) {
  const s = useSharedValue(0.3 + Math.abs(Math.sin(i)) * 0.7);
  useEffect(() => {
    if (still) return;
    s.value = withDelay((i * 70) % 600, withRepeat(withSequence(withTiming(1, { duration: 420 }), withTiming(0.25, { duration: 420 })), -1, true));
  }, [i, s, still]);
  const st = useAnimatedStyle(() => ({ transform: [{ scaleY: s.value }] }));
  return <Animated.View style={[styles.waveBar, st]} />;
}

const styles = StyleSheet.create({
  wrap: { backgroundColor: "#0B0D10", alignItems: "center", justifyContent: "center", zIndex: 100, gap: 18 },
  word: { flexDirection: "row", gap: 8 },
  letter: { color: "#F3F1EE", fontSize: 32, fontFamily: font.display, fontWeight: "800" },
  wave: { flexDirection: "row", alignItems: "center", gap: 3, height: 26 },
  waveBar: { width: 3, height: 26, borderRadius: 2, backgroundColor: "#FF5A4E" },
  box: { width: 300, maxWidth: "84%", gap: 10 },
  row: { flexDirection: "row", justifyContent: "space-between" },
  msg: { color: "#A9B0BB", fontSize: 14, fontFamily: font.body },
  pct: { color: "#F3F1EE", fontSize: 15, fontFamily: font.heading, fontWeight: "700", fontVariant: ["tabular-nums"] },
  track: { height: 2, borderRadius: 2, backgroundColor: "rgba(255,255,255,0.1)", overflow: "hidden" },
  fill: { height: 2, borderRadius: 2, backgroundColor: "#FF5A4E" },
});
