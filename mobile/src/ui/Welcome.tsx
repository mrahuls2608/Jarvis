import { useMemo, useState } from "react";
import { ActivityIndicator, ScrollView, StyleSheet, Text, useWindowDimensions, View } from "react-native";
import Animated, { FadeInDown } from "react-native-reanimated";
import { SafeAreaView } from "react-native-safe-area-context";
import Svg, { Path } from "react-native-svg";
import { CloudFace } from "./CloudFace";
import { Icon, type IconName } from "./Icon";
import { PressableScale } from "./PressableScale";
import { Road } from "./Road";
import { Sky } from "./Sky";
import { EASE_OUT, tap } from "./motion";

const FEATURES: { icon: IconName; title: string; sub: string }[] = [
  { icon: "mic", title: "Just talk", sub: "Calls, music, maps, time and your calendar." },
  { icon: "wifiOff", title: "Works offline", sub: "Commands run on your phone, no signal needed." },
  { icon: "shield", title: "Private by design", sub: "Nothing you say is stored. Chats vanish when you stop." },
];

/** First screen: what Jarvis is, and sign in with Google or carry on without an account. */
export function Welcome({ dark, canSignIn, onGoogle, onSkip }: {
  dark: boolean; canSignIn: boolean; onGoogle: () => Promise<void>; onSkip: () => void;
}) {
  const { width, height } = useWindowDimensions();
  const compact = height < 760;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const enter = useMemo(() => [0, 1, 2, 3, 4, 5, 6].map((i) => FadeInDown.duration(420).delay(120 + i * 70).easing(EASE_OUT)), []);

  const google = async () => {
    tap();
    setBusy(true);
    setError(null);
    try { await onGoogle(); } catch (e) { setError(e instanceof Error ? e.message : "Sign-in failed."); } finally { setBusy(false); }
  };

  return (
    <View style={styles.fill}>
      <Sky dark={dark} deep />
      <SafeAreaView style={styles.fill} edges={["top", "bottom"]}>
        <ScrollView contentContainerStyle={styles.scroll} showsVerticalScrollIndicator={false}>
        <View style={[styles.hero, compact && { height: 190 }]}>
          <View style={styles.road}><Road moving dark={dark} width={Math.min(width, 520)} height={95} /></View>
          <Animated.View entering={enter[0]} style={styles.above}><CloudFace state="LISTENING" level={0} width={compact ? 250 : 300} height={compact ? 170 : 210} /></Animated.View>
        </View>
        <Animated.Text entering={enter[1]} style={styles.title}>Jarvis</Animated.Text>
        <Animated.Text entering={enter[2]} style={styles.tagline}>Your hands-free co-pilot for the road.</Animated.Text>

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
          <PressableScale onPress={() => { tap(); onSkip(); }} style={styles.skip} accessibilityRole="button" accessibilityLabel="Continue without an account">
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
  fill: { flex: 1 },
  scroll: { flexGrow: 1, paddingBottom: 8 },
  hero: { alignItems: "center", justifyContent: "flex-end", height: 240, marginTop: 8 },
  road: { position: "absolute", bottom: 0, left: 0, right: 0, alignItems: "center" },
  above: { zIndex: 1 },
  title: { color: "#FFFFFF", fontSize: 40, fontWeight: "800", textAlign: "center", marginTop: 12, letterSpacing: -0.5 },
  tagline: { color: "rgba(255,255,255,0.88)", fontSize: 17, textAlign: "center", marginTop: 4, paddingHorizontal: 24 },
  features: { paddingHorizontal: 20, gap: 8, marginTop: 18 },
  feature: { flexDirection: "row", alignItems: "center", gap: 14, padding: 12, borderRadius: 18, borderWidth: 1 },
  glassLight: { backgroundColor: "rgba(255,255,255,0.22)", borderColor: "rgba(255,255,255,0.45)" },
  glassDark: { backgroundColor: "rgba(255,255,255,0.07)", borderColor: "rgba(255,255,255,0.14)" },
  featureIcon: { width: 40, height: 40, borderRadius: 12, backgroundColor: "rgba(15,27,45,0.35)", alignItems: "center", justifyContent: "center" },
  featureTitle: { color: "#FFFFFF", fontSize: 16, fontWeight: "700" },
  featureSub: { color: "rgba(255,255,255,0.85)", fontSize: 14, marginTop: 2, lineHeight: 19 },
  actions: { marginTop: "auto", paddingTop: 16, paddingHorizontal: 20, gap: 10 },
  google: { height: 56, borderRadius: 28, backgroundColor: "#FFFFFF", flexDirection: "row", alignItems: "center", justifyContent: "center", gap: 12 },
  googleText: { color: "#1F1F1F", fontSize: 17, fontWeight: "700" },
  skip: { height: 52, borderRadius: 26, alignItems: "center", justifyContent: "center", borderWidth: 1.5, borderColor: "rgba(255,255,255,0.7)" },
  skipText: { color: "#FFFFFF", fontSize: 16, fontWeight: "700" },
  fine: { color: "rgba(255,255,255,0.8)", fontSize: 13, textAlign: "center", lineHeight: 18 },
});
