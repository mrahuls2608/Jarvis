import { useEffect, useMemo, useState } from "react";
import { ActivityIndicator, Image, ScrollView, StyleSheet, Text, useWindowDimensions, View } from "react-native";
import Animated, { Easing, FadeInDown, useAnimatedStyle, useReducedMotion, useSharedValue, withRepeat, withTiming } from "react-native-reanimated";
import { SafeAreaView } from "react-native-safe-area-context";
import Svg, { Defs, LinearGradient, Path, Rect, Stop } from "react-native-svg";
import { CloudFace } from "./CloudFace";
import { Icon, type IconName } from "./Icon";
import { PressableScale } from "./PressableScale";
import { font } from "./theme";
import { EASE_OUT, tap } from "./motion";

const WORDS = ["your calls.", "your music.", "your maps.", "your day."];
const HERO = require("../../assets/hero.jpg");

const FEATURES: { icon: IconName; title: string; sub: string }[] = [
  { icon: "mic", title: "Just talk", sub: "Calls, music, maps, time and your calendar." },
  { icon: "wifiOff", title: "Works offline", sub: "Commands run on your phone, no signal needed." },
  { icon: "shield", title: "Private by design", sub: "Nothing you say is stored. Chats vanish when you stop." },
];

/** First screen: what Jarvis is, and sign in with Google or carry on without an account. */
export function Welcome({ dark, canSignIn, onGoogle, onSkip }: {
  dark: boolean; canSignIn: boolean; onGoogle: () => Promise<void>; onSkip: () => void;
}) {
  const { height } = useWindowDimensions();
  const compact = height < 760;
  const reduced = useReducedMotion();
  const zoom = useSharedValue(1.18);
  const [word, setWord] = useState(0);
  useEffect(() => {
    // The photo pulls back into place, then drifts slowly (Ken Burns); the last words of the headline keep changing.
    zoom.value = reduced ? 1 : withTiming(1, { duration: 2200, easing: Easing.out(Easing.cubic) }, () => {
      zoom.value = withRepeat(withTiming(1.1, { duration: 22000, easing: Easing.inOut(Easing.sin) }), -1, true);
    });
    if (reduced) return;
    const id = setInterval(() => setWord((w) => (w + 1) % WORDS.length), 2600);
    return () => clearInterval(id);
  }, [reduced, zoom]);
  const photo = useAnimatedStyle(() => ({ transform: [{ scale: zoom.value }] }));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const enter = useMemo(() => [0, 1, 2, 3, 4, 5, 6].map((i) => FadeInDown.duration(600).delay(150 + i * 110).easing(EASE_OUT)), []);

  const google = async () => {
    tap();
    setBusy(true);
    setError(null);
    try { await onGoogle(); } catch (e) { setError(e instanceof Error ? e.message : "Sign-in failed."); } finally { setBusy(false); }
  };

  return (
    <View style={styles.fill}>
      <Animated.View style={[StyleSheet.absoluteFill, photo]}>
        <Image source={HERO} style={styles.photo} resizeMode="cover" accessibilityLabel="A driver's hands on the steering wheel at dusk" />
      </Animated.View>
      <Shade />
      <SafeAreaView style={styles.fill} edges={["top", "bottom"]}>
        <ScrollView contentContainerStyle={styles.scroll} showsVerticalScrollIndicator={false}>
        <Animated.View entering={enter[0]} style={styles.brand}>
          <CloudFace state="LISTENING" level={0} width={compact ? 92 : 112} height={compact ? 70 : 84} />
          <Text style={styles.brandText}>Jarvis</Text>
        </Animated.View>
        <Animated.View entering={enter[1]} style={styles.head}>
          <Text style={[styles.title, compact && { fontSize: 36, lineHeight: 38 }]}>Hands on the wheel.{"\n"}Jarvis handles</Text>
          <Animated.Text key={word} entering={reduced ? undefined : FadeInDown.duration(500).easing(EASE_OUT)} style={[styles.title, styles.hot, compact && { fontSize: 36, lineHeight: 38 }]}>{WORDS[word]}</Animated.Text>
        </Animated.View>
        <Animated.Text entering={enter[2]} style={styles.tagline}>A voice co-pilot for your drive. Works offline and stores nothing.</Animated.Text>

        <View style={styles.features}>
          {FEATURES.map((f, i) => (
            <Animated.View key={f.title} entering={enter[3 + i]} style={[styles.feature, dark ? styles.glassDark : styles.glassLight]}>
              <View style={styles.featureIcon}><Icon name={f.icon} size={20} /></View>
              <View style={styles.fill}>
                <Text style={styles.featureTitle}>{f.title}</Text>
                <Text style={styles.featureSub}>{f.sub}</Text>
              </View>
            </Animated.View>
          ))}
        </View>

        <Animated.View entering={enter[6]} style={styles.actions}>
          <PressableScale onPress={google} disabled={!canSignIn || busy} style={[styles.google, !canSignIn && { opacity: 0.55 }]} accessibilityRole="button" accessibilityLabel="Continue with Google">
            {busy ? <ActivityIndicator color="#1F1F1F" /> : (
              <>
                <GoogleG />
                <Text style={styles.googleText}>Continue with Google</Text>
              </>
            )}
          </PressableScale>
          <PressableScale onPress={() => { tap(); onSkip(); }} style={[styles.skip, !canSignIn && styles.skipHot]} accessibilityRole="button" accessibilityLabel="Continue without an account">
            <Text style={styles.skipText}>Continue without an account</Text>
          </PressableScale>
          <Text style={styles.fine}>
            {error ?? (canSignIn
              ? "Signing in syncs your settings and turns on AI answers."
              : "Google sign-in isn't set up in this build yet. Everything else works without it.")}
          </Text>
        </Animated.View>
        </ScrollView>
      </SafeAreaView>
    </View>
  );
}

/** Darkens the photo so white text stays readable: stronger at the bottom where the buttons sit. */
function Shade() {
  return (
    <Svg style={StyleSheet.absoluteFill} width="100%" height="100%" preserveAspectRatio="none">
      <Defs>
        <LinearGradient id="shade" x1="0" y1="0" x2="0" y2="1">
          <Stop offset="0" stopColor="#0B0D10" stopOpacity={0.55} />
          <Stop offset="0.45" stopColor="#0B0D10" stopOpacity={0.7} />
          <Stop offset="1" stopColor="#0B0D10" stopOpacity={0.97} />
        </LinearGradient>
      </Defs>
      <Rect x="0" y="0" width="100%" height="100%" fill="url(#shade)" />
    </Svg>
  );
}

function GoogleG() {
  return (
    <Svg width={20} height={20} viewBox="0 0 48 48">
      <Path fill="#FFC107" d="M43.6 20.5H42V20H24v8h11.3C33.7 32.7 29.2 36 24 36c-6.6 0-12-5.4-12-12s5.4-12 12-12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 12.9 4 4 12.9 4 24s8.9 20 20 20 20-8.9 20-20c0-1.3-.1-2.4-.4-3.5z" />
      <Path fill="#FF3D00" d="M6.3 14.7l6.6 4.8C14.7 15.1 19 12 24 12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 16.3 4 9.7 8.3 6.3 14.7z" />
      <Path fill="#4CAF50" d="M24 44c5.2 0 9.9-2 13.4-5.2l-6.2-5.2C29.2 35.1 26.7 36 24 36c-5.2 0-9.6-3.3-11.3-8l-6.5 5C9.5 39.6 16.2 44 24 44z" />
      <Path fill="#1976D2" d="M43.6 20.5H42V20H24v8h11.3c-.8 2.2-2.2 4.2-4.1 5.6l6.2 5.2C37 39.2 44 34 44 24c0-1.3-.1-2.4-.4-3.5z" />
    </Svg>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1, backgroundColor: "transparent" },
  photo: { width: "100%", height: "100%" },
  brand: { flexDirection: "row", alignItems: "center", gap: 4, paddingHorizontal: 14, marginTop: 6 },
  brandText: { color: "#FFFFFF", fontSize: 24, fontFamily: font.display, fontWeight: "800", letterSpacing: -0.5 },
  head: { paddingHorizontal: 22, marginTop: 18 },
  hot: { color: "#FF5A4E" },
  scroll: { flexGrow: 1, paddingBottom: 8 },
  title: { color: "#FFFFFF", fontSize: 42, lineHeight: 44, fontFamily: font.display, fontWeight: "800", letterSpacing: -1.2 },
  tagline: { color: "#C9CED6", fontSize: 16, lineHeight: 23, marginTop: 12, paddingHorizontal: 22, fontFamily: font.body },
  features: { paddingHorizontal: 20, gap: 8, marginTop: 18 },
  feature: { flexDirection: "row", alignItems: "center", gap: 14, padding: 12, borderRadius: 18, borderWidth: 1 },
  glassLight: { backgroundColor: "rgba(18,21,26,0.6)", borderColor: "rgba(255,255,255,0.12)" },
  glassDark: { backgroundColor: "rgba(18,21,26,0.6)", borderColor: "rgba(255,255,255,0.12)" },
  featureIcon: { width: 40, height: 40, borderRadius: 12, backgroundColor: "#FF5A4E", alignItems: "center", justifyContent: "center" },
  featureTitle: { color: "#FFFFFF", fontSize: 16, fontFamily: font.heading, fontWeight: "700" },
  featureSub: { color: "#B8BEC8", fontSize: 14, fontFamily: font.body, marginTop: 2, lineHeight: 19 },
  actions: { marginTop: "auto", paddingTop: 16, paddingHorizontal: 20, gap: 10 },
  google: { height: 56, borderRadius: 28, backgroundColor: "#FFFFFF", flexDirection: "row", alignItems: "center", justifyContent: "center", gap: 12 },
  googleText: { color: "#1F1F1F", fontSize: 17, fontFamily: font.semibold, fontWeight: "700" },
  skip: { height: 52, borderRadius: 26, alignItems: "center", justifyContent: "center", borderWidth: 1, borderColor: "rgba(255,255,255,0.3)", backgroundColor: "rgba(255,255,255,0.06)" },
  skipHot: { backgroundColor: "#FF5A4E", borderColor: "#FF5A4E" },
  skipText: { color: "#FFFFFF", fontSize: 16, fontFamily: font.semibold, fontWeight: "700" },
  fine: { color: "#A9B0BB", fontSize: 13, fontFamily: font.body, textAlign: "center", lineHeight: 18 },
});
