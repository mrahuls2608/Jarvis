import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ActivityIndicator, KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Switch,
  Text, TextInput, useColorScheme, useWindowDimensions, View,
} from "react-native";
import Animated, { FadeIn, FadeInDown, FadeOut, useReducedMotion } from "react-native-reanimated";
import AsyncStorage from "@react-native-async-storage/async-storage";
import { StatusBar } from "expo-status-bar";
import { useFonts } from "expo-font";
import { InterTight_700Bold, InterTight_800ExtraBold } from "@expo-google-fonts/inter-tight";
import { Inter_400Regular, Inter_500Medium, Inter_600SemiBold } from "@expo-google-fonts/inter";
import { SafeAreaProvider, SafeAreaView } from "react-native-safe-area-context";
import { firebaseConfigured } from "./src/services/firebase";
import { signInWithGoogle, signOut, useUser } from "./src/services/auth";
import { useSettings, type Settings } from "./src/services/settings";
import { useJarvis, type Jarvis } from "./src/useJarvis";
import { CloudFace } from "./src/ui/CloudFace";
import { Wave } from "./src/ui/Wave";
import { Sky } from "./src/ui/Sky";
import { Road } from "./src/ui/Road";
import { MapCard } from "./src/ui/MapCard";
import { Pulse } from "./src/ui/Pulse";
import { Welcome } from "./src/ui/Welcome";
import { Loader } from "./src/ui/Loader";
import { Icon, type IconName } from "./src/ui/Icon";
import { PressableScale } from "./src/ui/PressableScale";
import { EASE_OUT, tap } from "./src/ui/motion";
import type { EngineState } from "./modules/jarvis-engine";
import { dark, font, light, type Palette } from "./src/ui/theme";

const WELCOMED = "jarvis.welcomed.v1";

export default function App() {
  const [fontsLoaded, fontError] = useFonts({ InterTight_700Bold, InterTight_800ExtraBold, Inter_400Regular, Inter_500Medium, Inter_600SemiBold });
  const [loading, setLoading] = useState(true);
  const done = useCallback(() => setLoading(false), []);
  return (
    <SafeAreaProvider>
      <View style={[styles.fill, { backgroundColor: "#0B0D10" }]}>
        {fontsLoaded || fontError ? <Main /> : null}
        {loading ? <Loader ready={fontsLoaded || Boolean(fontError)} onDone={done} /> : null}
      </View>
    </SafeAreaProvider>
  );
}

function Main() {
  const user = useUser();
  const { settings, update } = useSettings(user);
  const system = useColorScheme();
  const isDark = settings.theme === "dark" || (settings.theme === "auto" && system === "dark");
  const c = isDark ? dark : light;
  const jarvis = useJarvis(settings, update, Boolean(user));
  const [screen, setScreen] = useState<"home" | "settings">("home");
  const [welcomed, setWelcomed] = useState<boolean | null>(null);
  useEffect(() => { void AsyncStorage.getItem(WELCOMED).then((v) => setWelcomed(v === "1")); }, []);
  const finishWelcome = () => { setWelcomed(true); void AsyncStorage.setItem(WELCOMED, "1"); };

  if (welcomed === null) return <View style={[styles.fill, { backgroundColor: "#0B0D10" }]} />;
  if (!welcomed && !user) {
    return (
      <>
        <StatusBar style="light" />
        <Welcome dark={isDark} canSignIn={firebaseConfigured} onSkip={finishWelcome}
          onGoogle={async () => { await signInWithGoogle(); finishWelcome(); }} />
      </>
    );
  }

  return (
    <View style={styles.fill}>
      <Sky dark={isDark} />
      <SafeAreaView style={styles.fill} edges={["top", "bottom"]}>
        <StatusBar style="light" />
        {screen === "home" ? (
          <Animated.View key="home" entering={FadeIn.duration(200)} exiting={FadeOut.duration(150)} style={styles.fill}>
            <Home jarvis={jarvis} c={c} dark={isDark} userInitial={user ? (user.displayName ?? user.email ?? "?").slice(0, 1).toUpperCase() : null}
              openSettings={() => { tap(); setScreen("settings"); }} />
          </Animated.View>
        ) : (
          <Animated.View key="settings" entering={FadeIn.duration(200)} exiting={FadeOut.duration(150)} style={styles.fill}>
            <SettingsScreen settings={settings} update={update} jarvis={jarvis} c={c} back={() => { tap(); setScreen("home"); }}
              user={user ? { name: user.displayName ?? user.email ?? "Signed in", email: user.email } : null} />
          </Animated.View>
        )}
      </SafeAreaView>
    </View>
  );
}

const LABEL: Record<EngineState, string> = {
  OFF: "Tap the cloud to start",
  STANDBY: "Sleeping · say start",
  LISTENING: "Listening…",
  HEARING: "Hearing you…",
  THINKING: "Thinking…",
  SPEAKING: "Speaking…",
  IN_CALL: "On a call",
};
const DOT: Record<EngineState, string> = {
  OFF: "#A9B0BB", STANDBY: "#2FA866", LISTENING: "#FF5A4E", HEARING: "#FF5A4E", THINKING: "#FFB38A", SPEAKING: "#9CD4FF", IN_CALL: "#2FA866",
};

const CHIPS: { icon: IconName; label: string; say: string }[] = [
  { icon: "clock", label: "Time", say: "what's the time" },
  { icon: "calendar", label: "Today", say: "what's on my calendar today" },
  { icon: "home", label: "Home", say: "navigate home" },
  { icon: "music", label: "Next song", say: "next song" },
  { icon: "volume", label: "Volume up", say: "volume up" },
  { icon: "help", label: "Help", say: "help" },
];

function greeting(): string {
  const h = new Date().getHours();
  return h < 5 ? "Driving late?" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
}

const NAV = /^(?:starting navigation to|tap the notification to start navigation to) (.+?)\.?$/i;

function Home({ jarvis, c, dark, userInitial, openSettings }: {
  jarvis: Jarvis; c: Palette; dark: boolean; userInitial: string | null; openSettings: () => void;
}) {
  const { width, height } = useWindowDimensions();
  const compact = height < 880;
  const [text, setText] = useState("");
  const list = useRef<React.ComponentRef<typeof ScrollView>>(null);
  const reduced = useReducedMotion();
  const bubbleIn = useMemo(() => FadeInDown.duration(reduced ? 0 : 240).easing(EASE_OUT), [reduced]);
  useEffect(() => {
    if (jarvis.messages.length) setTimeout(() => list.current?.scrollToEnd({ animated: true }), 60);
  }, [jarvis.messages.length]);

  const toggle = () => { tap("medium"); if (jarvis.running) jarvis.stop(); else void jarvis.start(); };
  const send = (t = text) => {
    const v = t.trim();
    if (!v) return;
    setText("");
    jarvis.send(v);
  };
  const listening = jarvis.state === "LISTENING" || jarvis.state === "HEARING";

  return (
    <KeyboardAvoidingView style={styles.fill} behavior={Platform.OS === "ios" ? "padding" : undefined}>
      <View style={styles.header}>
        <View>
          <Text style={styles.hello}>{greeting()}</Text>
          <Text style={styles.title}>Jarvis</Text>
        </View>
        <PressableScale onPress={openSettings} style={[styles.round, dark ? styles.glassDark : styles.glassLight]} accessibilityRole="button" accessibilityLabel="Settings">
          {userInitial ? <Text style={styles.initial}>{userInitial}</Text> : <Icon name="sliders" size={20} />}
        </PressableScale>
      </View>

      <PressableScale onPress={toggle} style={[styles.hero, compact && { height: 178 }]} accessibilityRole="button" accessibilityLabel={jarvis.running ? "Stop driving mode" : "Start driving mode"}>
        <View style={styles.road}><Road moving={jarvis.running} dark={dark} width={Math.min(width, 520)} height={compact ? 74 : 92} /></View>
        <View style={styles.above}><CloudFace state={jarvis.state} level={jarvis.level} height={compact ? 172 : 210} width={compact ? 270 : 320} /></View>
      </PressableScale>

      <View style={[styles.status, dark ? styles.glassDark : styles.statusLight]}>
        <Pulse on={listening} style={[styles.dot, { backgroundColor: DOT[jarvis.state] }]} />
        <Text style={styles.statusText}>{LABEL[jarvis.state]}</Text>
      </View>
      <View style={styles.waveBox}><Wave state={jarvis.state} level={jarvis.level} width={240} height={compact ? 30 : 40} /></View>
      <Text style={[styles.live, { color: dark ? c.text : "#FFFFFF" }]} numberOfLines={2}>{jarvis.live ? `“${jarvis.live}”` : " "}</Text>
      {jarvis.hint ? <Animated.Text entering={FadeIn.duration(200)} style={[styles.hint, { color: c.warn }]}>{jarvis.hint}</Animated.Text> : null}

      <ScrollView ref={list} style={styles.fill} contentContainerStyle={styles.chat} keyboardShouldPersistTaps="handled">
        {jarvis.messages.length === 0 ? (
          <Animated.View entering={bubbleIn} style={[styles.card, { backgroundColor: c.card, borderColor: c.border }]}>
            <View style={styles.cardHead}>
              <View style={[styles.cardIcon, { backgroundColor: c.accent }]}><Icon name="sparkles" size={18} /></View>
              <Text style={[styles.cardTitle, { color: c.text }]}>{jarvis.running ? "I'm listening. Try saying…" : "Tap the cloud, then say…"}</Text>
            </View>
            {["“Call Amma”", "“Next song”", "“Take me home”", "“What's on my calendar today?”"].map((s) => (
              <Text key={s} style={{ color: c.sub, fontSize: 15, lineHeight: 24 }}>{s}</Text>
            ))}
            {jarvis.engine === "js" ? (
              <Text style={{ color: c.sub, marginTop: 8, fontSize: 13, lineHeight: 18 }}>
                {Platform.OS === "web"
                  ? "On the web, Jarvis listens only while this tab is open. Music, calls and SIM choice need the Android app."
                  : "On iPhone, Jarvis listens while the app is open. Calls ask you to confirm; music control needs the Android app."}
              </Text>
            ) : null}
          </Animated.View>
        ) : jarvis.messages.map((m, i) => {
          const nav = !m.fromUser ? NAV.exec(m.text) : null;
          if (nav) return <MapCard key={`${m.time}-${i}`} place={capital(nav[1])} c={c} dark={dark} pending={/^tap/i.test(m.text)} />;
          return (
            <Animated.View key={`${m.time}-${i}`} entering={bubbleIn}
              style={[styles.bubble, m.fromUser ? [styles.mine, { backgroundColor: c.userBubble }] : [styles.theirs, { backgroundColor: c.jarvisBubble, borderColor: c.border }]]}>
              <Text style={{ color: m.fromUser ? c.onAccent : c.text, fontSize: 16, lineHeight: 22, fontFamily: font.body }}>{m.text}</Text>
            </Animated.View>
          );
        })}
      </ScrollView>

      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.chips} style={styles.chipsBar} keyboardShouldPersistTaps="handled">
        {CHIPS.map((ch) => (
          <PressableScale key={ch.label} onPress={() => { tap(); send(ch.say); }} style={[styles.chip, { backgroundColor: c.card, borderColor: c.border }]} accessibilityRole="button" accessibilityLabel={ch.label}>
            <Icon name={ch.icon} size={16} color={c.accent} />
            <Text style={{ color: c.text, fontWeight: "600", fontFamily: font.semibold }}>{ch.label}</Text>
          </PressableScale>
        ))}
      </ScrollView>

      <View style={styles.bottom}>
        <View style={[styles.inputBar, { backgroundColor: c.card, borderColor: c.border }]}>
          <TextInput value={text} onChangeText={setText} onSubmitEditing={() => send()} placeholder="Type a command or question"
            placeholderTextColor={c.sub} style={[styles.input, { color: c.text }]} returnKeyType="send" />
          <PressableScale onPress={() => send()} style={[styles.send, { backgroundColor: text.trim() ? c.accent : c.border }]} accessibilityRole="button" accessibilityLabel="Send">
            <Icon name="send" size={18} />
          </PressableScale>
        </View>
        <PressableScale onPress={toggle} style={[styles.big, { backgroundColor: jarvis.running ? c.on : c.off }]} accessibilityRole="button"
          accessibilityLabel={jarvis.running ? "Stop driving mode" : "Start driving mode"}>
          <Icon name={jarvis.running ? "stop" : "play"} size={20} />
          <Text style={styles.bigText}>{jarvis.running ? "STOP" : "START"}</Text>
        </PressableScale>
      </View>
    </KeyboardAvoidingView>
  );
}

function capital(s: string) { return s.replace(/\b\w/g, (m) => m.toUpperCase()); }

function Row({ label, sub, children, c }: { label: string; sub?: string; children: React.ReactNode; c: Palette }) {
  return (
    <View style={styles.row}>
      <View style={styles.fill}>
        <Text style={{ color: c.text, fontSize: 16, fontWeight: "600" }}>{label}</Text>
        {sub ? <Text style={{ color: c.sub, marginTop: 2, lineHeight: 18 }}>{sub}</Text> : null}
      </View>
      {children}
    </View>
  );
}

function Section({ icon, title, c, index, children }: { icon: IconName; title: string; c: Palette; index: number; children: React.ReactNode }) {
  const reduced = useReducedMotion();
  const enter = useMemo(() => FadeInDown.duration(reduced ? 0 : 260).delay(reduced ? 0 : index * 45).easing(EASE_OUT), [index, reduced]);
  return (
    <Animated.View entering={enter} style={[styles.card, { backgroundColor: c.card, borderColor: c.border }]}>
      <View style={styles.cardHead}>
        <View style={[styles.cardIcon, { backgroundColor: c.accent }]}><Icon name={icon} size={18} /></View>
        <Text style={[styles.cardTitle, { color: c.text }]}>{title}</Text>
      </View>
      {children}
    </Animated.View>
  );
}

function SettingsScreen({ settings, update, jarvis, c, user, back }: {
  settings: Settings; update: (p: Partial<Settings>) => void; jarvis: Jarvis; c: Palette;
  user: { name: string; email: string | null } | null; back: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [wake, setWake] = useState(settings.wakeWord);
  const [home, setHome] = useState(settings.home);
  const [office, setOffice] = useState(settings.office);
  useEffect(() => setWake(settings.wakeWord), [settings.wakeWord]);
  useEffect(() => setHome(settings.home), [settings.home]);
  useEffect(() => setOffice(settings.office), [settings.office]);

  const doSignIn = async () => {
    tap();
    setBusy(true);
    setError(null);
    try { await signInWithGoogle(); tap("success"); } catch (e) { setError(e instanceof Error ? e.message : "Sign-in failed."); } finally { setBusy(false); }
  };
  const field = [styles.field, { color: c.text, borderColor: c.border, backgroundColor: c.bg }];

  return (
    <View style={styles.fill}>
      <View style={styles.header}>
        <PressableScale onPress={back} style={[styles.round, styles.glassLight]} accessibilityRole="button" accessibilityLabel="Back">
          <Icon name="back" size={22} />
        </PressableScale>
        <Text style={[styles.title, { flex: 1, marginLeft: 12 }]}>Settings</Text>
      </View>
      <ScrollView contentContainerStyle={styles.settings} keyboardShouldPersistTaps="handled">
        <Section icon="user" title="Account" c={c} index={0}>
          {!firebaseConfigured ? (
            <Text style={{ color: c.sub, lineHeight: 20 }}>Accounts aren't set up in this build. Jarvis works fully without one; settings stay on this device.</Text>
          ) : user ? (
            <>
              <View style={styles.profile}>
                <View style={[styles.avatar, { backgroundColor: c.accent }]}><Text style={styles.initial}>{user.name.slice(0, 1).toUpperCase()}</Text></View>
                <View style={styles.fill}>
                  <Text style={{ color: c.text, fontWeight: "700", fontSize: 16 }}>{user.name}</Text>
                  {user.email ? <Text style={{ color: c.sub }}>{user.email}</Text> : null}
                </View>
              </View>
              <Text style={{ color: c.sub, marginTop: 6, lineHeight: 18 }}>Your settings sync to this account. Chats are never saved.</Text>
              <PressableScale onPress={() => { tap(); void signOut(); }} style={[styles.button, { borderColor: c.border }]}><Text style={{ color: c.text, fontWeight: "600" }}>Sign out</Text></PressableScale>
            </>
          ) : (
            <>
              <Text style={{ color: c.sub, lineHeight: 20 }}>Sign in to sync your settings across phones and use AI answers.</Text>
              <PressableScale onPress={doSignIn} disabled={busy} style={[styles.button, { backgroundColor: c.accent, borderColor: c.accent }]}>
                {busy ? <ActivityIndicator color={c.onAccent} /> : <Text style={{ color: c.onAccent, fontWeight: "700" }}>Sign in with Google</Text>}
              </PressableScale>
              {error ? <Text style={{ color: c.warn, marginTop: 6 }}>{error}</Text> : null}
            </>
          )}
        </Section>

        <Section icon="mic" title="Listening" c={c} index={1}>
          <Text style={{ color: c.text, fontWeight: "600" }}>Wake word</Text>
          <TextInput value={wake} onChangeText={setWake} onEndEditing={() => wake.trim() && update({ wakeWord: wake.trim() })} onSubmitEditing={() => wake.trim() && update({ wakeWord: wake.trim() })} style={field} autoCapitalize="none" maxLength={40} />
          <Row label="Only when I say the wake word" sub="Ignore everything else I say." c={c}>
            <Switch trackColor={{ true: c.accent, false: c.border }} thumbColor="#FFFFFF" value={settings.wakeWordOnly} onValueChange={(v) => { tap(); update({ wakeWordOnly: v }); }} />
          </Row>
        </Section>

        <Section icon="sparkles" title="AI answers" c={c} index={2}>
          <Row label="Answer other questions with AI" sub={"Say \"Jarvis, …\" then any question. Your question (and the last few lines of this drive's chat) goes to the AI over the internet; nothing is stored."} c={c}>
            <Switch trackColor={{ true: c.accent, false: c.border }} thumbColor="#FFFFFF" value={settings.aiAnswers} onValueChange={(v) => { tap(); update({ aiAnswers: v }); }} disabled={!user} />
          </Row>
          {!user ? <Text style={{ color: c.sub }}>Sign in to turn this on.</Text> : null}
        </Section>

        <Section icon="navigation" title="Places" c={c} index={3}>
          <Text style={{ color: c.text, fontWeight: "600" }}>Home address</Text>
          <TextInput value={home} onChangeText={setHome} onEndEditing={() => update({ home })} style={field} placeholder="Used by “navigate home”" placeholderTextColor={c.sub} maxLength={200} />
          <Text style={{ color: c.text, fontWeight: "600", marginTop: 8 }}>Office address</Text>
          <TextInput value={office} onChangeText={setOffice} onEndEditing={() => update({ office })} style={field} placeholder="Used by “take me to office”" placeholderTextColor={c.sub} maxLength={200} />
          {jarvis.engine === "android" ? <Text style={{ color: c.sub, marginTop: 6 }}>On Android, “home” and “office” use the places saved in Google Maps.</Text> : null}
        </Section>

        <Section icon="sliders" title="Look" c={c} index={4}>
          <View style={[styles.segment, { backgroundColor: c.bg, borderColor: c.border }]}>
            {(["auto", "dark", "light"] as const).map((t) => (
              <PressableScale key={t} onPress={() => { tap(); update({ theme: t }); }} style={[styles.segItem, { backgroundColor: settings.theme === t ? c.accent : "transparent" }]}>
                <Text style={{ color: settings.theme === t ? c.onAccent : c.text, fontWeight: "600" }}>{t === "auto" ? "Auto" : t === "dark" ? "Dark" : "Light"}</Text>
              </PressableScale>
            ))}
          </View>
        </Section>

        <Section icon="help" title="Status" c={c} index={5}>
          <Text style={{ color: c.sub }}>Engine: {jarvis.engine === "android" ? "Android (full)" : Platform.OS === "web" ? "Web" : "iPhone / basic"}</Text>
          {Object.entries(jarvis.diagnostics).map(([k, v]) => (
            <Text key={k} style={{ color: c.sub }}>{k}: {v}</Text>
          ))}
        </Section>
        <Text style={{ color: c.sub, textAlign: "center", marginVertical: 12 }}>Chats live in memory only and are wiped when driving mode stops.</Text>
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  header: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", paddingHorizontal: 20, paddingTop: 8 },
  hello: { color: "#C9CED6", fontSize: 14, fontFamily: font.medium, fontWeight: "600" },
  title: { color: "#FFFFFF", fontSize: 32, fontFamily: font.display, fontWeight: "800", letterSpacing: -1 },
  round: { width: 46, height: 46, borderRadius: 23, alignItems: "center", justifyContent: "center", borderWidth: 1 },
  glassLight: { backgroundColor: "rgba(255,255,255,0.1)", borderColor: "rgba(255,255,255,0.2)" },
  glassDark: { backgroundColor: "rgba(255,255,255,0.08)", borderColor: "rgba(255,255,255,0.16)" },
  initial: { color: "#FFFFFF", fontSize: 18, fontFamily: font.display, fontWeight: "800" },
  hero: { alignItems: "center", justifyContent: "flex-end", height: 220 },
  road: { position: "absolute", bottom: 0, alignItems: "center", left: 0, right: 0 },
  above: { zIndex: 1 },
  status: { alignSelf: "center", flexDirection: "row", alignItems: "center", gap: 8, paddingHorizontal: 14, paddingVertical: 7, borderRadius: 18, borderWidth: 1, marginTop: 4 },
  statusLight: { backgroundColor: "rgba(11,13,16,0.55)", borderColor: "rgba(255,255,255,0.18)" },
  statusText: { color: "#FFFFFF", fontFamily: font.semibold, fontWeight: "700", fontSize: 15 },
  dot: { width: 9, height: 9, borderRadius: 5 },
  waveBox: { alignItems: "center", marginTop: 6 },
  live: { textAlign: "center", fontSize: 17, fontFamily: font.medium, paddingHorizontal: 24, minHeight: 24 },
  hint: { textAlign: "center", paddingHorizontal: 24, marginTop: 4 },
  chat: { paddingHorizontal: 16, paddingTop: 8, paddingBottom: 8, gap: 8, flexGrow: 1 },
  bubble: { maxWidth: "82%", paddingHorizontal: 14, paddingVertical: 10, borderRadius: 20 },
  mine: { alignSelf: "flex-end", borderBottomRightRadius: 6 },
  theirs: { alignSelf: "flex-start", borderBottomLeftRadius: 6, borderWidth: 1 },
  chipsBar: { flexGrow: 0 },
  chips: { paddingHorizontal: 16, gap: 8, paddingVertical: 6 },
  chip: { flexDirection: "row", alignItems: "center", gap: 6, paddingHorizontal: 14, height: 38, borderRadius: 19, borderWidth: 1 },
  bottom: { paddingHorizontal: 16, paddingBottom: 8, gap: 10 },
  inputBar: { flexDirection: "row", alignItems: "center", borderRadius: 26, borderWidth: 1, paddingLeft: 16, paddingRight: 6, paddingVertical: 6 },
  input: { flex: 1, fontSize: 16, fontFamily: font.body, paddingVertical: 8 },
  send: { width: 40, height: 40, borderRadius: 20, alignItems: "center", justifyContent: "center" },
  big: { height: 62, borderRadius: 31, alignItems: "center", justifyContent: "center", flexDirection: "row", gap: 12 },
  bigText: { color: "#FFFFFF", fontSize: 20, fontFamily: font.display, fontWeight: "800", letterSpacing: 2 },
  settings: { padding: 16, gap: 12 },
  card: { borderRadius: 22, borderWidth: 1, padding: 16, gap: 6 },
  cardHead: { flexDirection: "row", alignItems: "center", gap: 10, marginBottom: 6 },
  cardIcon: { width: 32, height: 32, borderRadius: 10, alignItems: "center", justifyContent: "center" },
  cardTitle: { fontSize: 17, fontFamily: font.heading, fontWeight: "700", flex: 1 },
  row: { flexDirection: "row", alignItems: "center", gap: 12, marginTop: 8 },
  field: { borderWidth: 1, borderRadius: 14, paddingHorizontal: 12, paddingVertical: 11, fontSize: 16, marginTop: 4 },
  button: { marginTop: 10, borderWidth: 1, borderRadius: 16, paddingVertical: 13, alignItems: "center" },
  profile: { flexDirection: "row", alignItems: "center", gap: 12 },
  avatar: { width: 46, height: 46, borderRadius: 23, alignItems: "center", justifyContent: "center" },
  segment: { flexDirection: "row", gap: 4, padding: 4, borderRadius: 14, borderWidth: 1 },
  segItem: { flex: 1, borderRadius: 10, paddingVertical: 10, alignItems: "center" },
});
