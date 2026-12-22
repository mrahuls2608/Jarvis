import { useEffect, useRef, useState } from "react";
import {
  ActivityIndicator, FlatList, KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Switch,
  Text, TextInput, useColorScheme, View,
} from "react-native";
import { StatusBar } from "expo-status-bar";
import { SafeAreaProvider, SafeAreaView } from "react-native-safe-area-context";
import { firebaseConfigured } from "./src/services/firebase";
import { signInWithGoogle, signOut, useUser } from "./src/services/auth";
import { useSettings, type Settings } from "./src/services/settings";
import { useJarvis, type Jarvis } from "./src/useJarvis";
import { CloudFace } from "./src/ui/CloudFace";
import { Wave } from "./src/ui/Wave";
import { Sky } from "./src/ui/Sky";
import type { EngineState } from "./modules/jarvis-engine";
import { dark, light, type Palette } from "./src/ui/theme";
import { HELP } from "./src/brain/assistant";

export default function App() {
  return (
    <SafeAreaProvider>
      <Main />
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

  return (
    <View style={styles.fill}>
    <Sky dark={isDark} />
    <SafeAreaView style={styles.fill} edges={["top", "bottom"]}>
      <StatusBar style="light" />
      <View style={styles.header}>
        <Text style={[styles.title, { color: "#FFFFFF" }]}>Jarvis</Text>
        <Pressable onPress={() => setScreen(screen === "home" ? "settings" : "home")} style={[styles.pill, { backgroundColor: c.card, borderColor: c.border }]} accessibilityRole="button">
          <Text style={{ color: c.text, fontWeight: "600" }}>{screen === "home" ? (user ? "⚙︎ Account" : "⚙︎ Settings") : "← Back"}</Text>
        </Pressable>
      </View>
      {screen === "home" ? (
        <Home jarvis={jarvis} c={c} />
      ) : (
        <SettingsScreen settings={settings} update={update} jarvis={jarvis} c={c} user={user ? { name: user.displayName ?? user.email ?? "Signed in", email: user.email } : null} />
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

function Home({ jarvis, c }: { jarvis: Jarvis; c: Palette }) {
  const [text, setText] = useState("");
  const list = useRef<FlatList>(null);
  useEffect(() => {
    if (jarvis.messages.length) setTimeout(() => list.current?.scrollToEnd({ animated: true }), 50);
  }, [jarvis.messages.length]);

  const send = () => {
    const t = text.trim();
    if (!t) return;
    setText("");
    jarvis.send(t);
  };

  return (
    <KeyboardAvoidingView style={styles.fill} behavior={Platform.OS === "ios" ? "padding" : undefined}>
      <Pressable
        onPress={() => (jarvis.running ? jarvis.stop() : void jarvis.start())}
        style={styles.faceBox}
        accessibilityRole="button"
        accessibilityLabel={jarvis.running ? "Stop driving mode" : "Start driving mode"}
      >
        <CloudFace state={jarvis.state} level={jarvis.level} height={230} width={340} />
      </Pressable>
      <Text style={[styles.stateLabel, { color: c.text }]}>{LABEL[jarvis.state]}</Text>
      <View style={styles.waveBox}>
        <Wave state={jarvis.state} level={jarvis.level} />
      </View>
      <Text style={[styles.live, { color: c.text }]} numberOfLines={2}>{jarvis.live || " "}</Text>
      {jarvis.hint ? <Text style={[styles.hint, { color: c.warn }]}>{jarvis.hint}</Text> : null}
      <FlatList
        ref={list}
        style={styles.fill}
        contentContainerStyle={styles.chat}
        data={jarvis.messages}
        keyExtractor={(m, i) => `${m.time}-${i}`}
        ListEmptyComponent={
          <View style={[styles.card, { backgroundColor: c.card, borderColor: c.border }]}>
            <Text style={[styles.cardTitle, { color: c.text }]}>Tap the cloud to start driving mode</Text>
            <Text style={{ color: c.sub, lineHeight: 20 }}>{HELP}</Text>
            {jarvis.engine === "js" ? (
              <Text style={{ color: c.sub, marginTop: 8, lineHeight: 20 }}>
                {Platform.OS === "web"
                  ? "On the web, Jarvis listens only while this tab is open. Music, calls and SIM choice need the Android app."
                  : "On iPhone, Jarvis listens while the app is open. Calls ask you to confirm; music control needs the Android app."}
              </Text>
            ) : null}
          </View>
        }
        renderItem={({ item }) => (
          <View style={[styles.bubble, item.fromUser ? [styles.mine, { backgroundColor: c.userBubble }] : [styles.theirs, { backgroundColor: c.jarvisBubble, borderColor: c.border }]]}>
            <Text style={{ color: item.fromUser ? c.onAccent : c.text, fontSize: 16, lineHeight: 22 }}>{item.text}</Text>
          </View>
        )}
      />
      <View style={[styles.inputBar, { backgroundColor: c.card, borderColor: c.border }]}>
        <TextInput
          value={text}
          onChangeText={setText}
          onSubmitEditing={send}
          placeholder="Type a command or question"
          placeholderTextColor={c.sub}
          style={[styles.input, { color: c.text }]}
          returnKeyType="send"
        />
        <Pressable onPress={send} style={[styles.send, { backgroundColor: c.accent }]} accessibilityRole="button" accessibilityLabel="Send">
          <Text style={{ color: c.onAccent, fontWeight: "700" }}>↑</Text>
        </Pressable>
      </View>
      <Pressable onPress={() => (jarvis.running ? jarvis.stop() : void jarvis.start())} style={[styles.big, { backgroundColor: jarvis.running ? c.on : c.off }]} accessibilityRole="button">
        <Text style={styles.bigText}>{jarvis.running ? "■  STOP" : "▶  START"}</Text>
      </Pressable>
    </KeyboardAvoidingView>
  );
}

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

function SettingsScreen({ settings, update, jarvis, c, user }: {
  settings: Settings; update: (p: Partial<Settings>) => void; jarvis: Jarvis; c: Palette;
  user: { name: string; email: string | null } | null;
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
    setBusy(true);
    setError(null);
    try { await signInWithGoogle(); } catch (e) { setError(e instanceof Error ? e.message : "Sign-in failed."); } finally { setBusy(false); }
  };
  const card = [styles.card, { backgroundColor: c.card, borderColor: c.border }];
  const field = [styles.field, { color: c.text, borderColor: c.border }];

  return (
    <ScrollView contentContainerStyle={styles.settings} keyboardShouldPersistTaps="handled">
      <View style={card}>
        <Text style={[styles.cardTitle, { color: c.text }]}>Account</Text>
        {!firebaseConfigured ? (
          <Text style={{ color: c.sub, lineHeight: 20 }}>Accounts aren't set up in this build. Jarvis works fully without one; settings stay on this device.</Text>
        ) : user ? (
          <>
            <Text style={{ color: c.text }}>{user.name}</Text>
            {user.email ? <Text style={{ color: c.sub }}>{user.email}</Text> : null}
            <Text style={{ color: c.sub, marginTop: 6, lineHeight: 18 }}>Your settings sync to this account. Chats are never saved.</Text>
            <Pressable onPress={() => void signOut()} style={[styles.button, { borderColor: c.border }]}><Text style={{ color: c.text, fontWeight: "600" }}>Sign out</Text></Pressable>
          </>
        ) : (
          <>
            <Text style={{ color: c.sub, lineHeight: 20 }}>Sign in to sync your settings across phones and use AI answers.</Text>
            <Pressable onPress={doSignIn} disabled={busy} style={[styles.button, { backgroundColor: c.accent, borderColor: c.accent }]}>
              {busy ? <ActivityIndicator color={c.onAccent} /> : <Text style={{ color: c.onAccent, fontWeight: "700" }}>Sign in with Google</Text>}
            </Pressable>
            {error ? <Text style={{ color: c.warn, marginTop: 6 }}>{error}</Text> : null}
          </>
        )}
      </View>

      <View style={card}>
        <Text style={[styles.cardTitle, { color: c.text }]}>Listening</Text>
        <Text style={{ color: c.text, fontWeight: "600" }}>Wake word</Text>
        <TextInput value={wake} onChangeText={setWake} onEndEditing={() => wake.trim() && update({ wakeWord: wake.trim() })} onSubmitEditing={() => wake.trim() && update({ wakeWord: wake.trim() })} style={field} autoCapitalize="none" maxLength={40} />
        <Row label="Only when I say the wake word" sub="Ignore everything else I say." c={c}>
          <Switch value={settings.wakeWordOnly} onValueChange={(v) => update({ wakeWordOnly: v })} />
        </Row>
      </View>

      <View style={card}>
        <Text style={[styles.cardTitle, { color: c.text }]}>AI answers</Text>
        <Row label="Answer other questions with AI" sub={"Say \"Jarvis, …\" then any question. Your question (and the last few lines of this drive's chat) goes to the AI over the internet; nothing is stored."} c={c}>
          <Switch value={settings.aiAnswers} onValueChange={(v) => update({ aiAnswers: v })} disabled={!user} />
        </Row>
        {!user ? <Text style={{ color: c.sub }}>Sign in to turn this on.</Text> : null}
      </View>

      <View style={card}>
        <Text style={[styles.cardTitle, { color: c.text }]}>Places</Text>
        <Text style={{ color: c.text, fontWeight: "600" }}>Home address</Text>
        <TextInput value={home} onChangeText={setHome} onEndEditing={() => update({ home })} style={field} placeholder="Used by “navigate home”" placeholderTextColor={c.sub} maxLength={200} />
        <Text style={{ color: c.text, fontWeight: "600", marginTop: 8 }}>Office address</Text>
        <TextInput value={office} onChangeText={setOffice} onEndEditing={() => update({ office })} style={field} placeholder="Used by “take me to office”" placeholderTextColor={c.sub} maxLength={200} />
        {jarvis.engine === "android" ? <Text style={{ color: c.sub, marginTop: 6 }}>On Android, “home” and “office” use the places saved in Google Maps.</Text> : null}
      </View>

      <View style={card}>
        <Text style={[styles.cardTitle, { color: c.text }]}>Look</Text>
        <View style={styles.segment}>
          {(["auto", "dark", "light"] as const).map((t) => (
            <Pressable key={t} onPress={() => update({ theme: t })} style={[styles.segItem, { borderColor: c.border, backgroundColor: settings.theme === t ? c.accent : "transparent" }]}>
              <Text style={{ color: settings.theme === t ? c.onAccent : c.text, fontWeight: "600" }}>{t === "auto" ? "Auto" : t === "dark" ? "Dark" : "Light"}</Text>
            </Pressable>
          ))}
        </View>
      </View>

      <View style={card}>
        <Text style={[styles.cardTitle, { color: c.text }]}>Status</Text>
        <Text style={{ color: c.sub }}>Engine: {jarvis.engine === "android" ? "Android (full)" : Platform.OS === "web" ? "Web" : "iPhone / basic"}</Text>
        {Object.entries(jarvis.diagnostics).map(([k, v]) => (
          <Text key={k} style={{ color: c.sub }}>{k}: {v}</Text>
        ))}
      </View>
      <Text style={{ color: c.sub, textAlign: "center", marginVertical: 12 }}>Chats live in memory only and are wiped when driving mode stops.</Text>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  header: { flexDirection: "row", alignItems: "center", justifyContent: "space-between", paddingHorizontal: 16, paddingTop: 8 },
  title: { fontSize: 28, fontWeight: "800" },
  pill: { paddingHorizontal: 14, paddingVertical: 8, borderRadius: 20, borderWidth: 1 },
  faceBox: { alignItems: "center", marginTop: -8 },
  stateLabel: { textAlign: "center", fontSize: 16, fontWeight: "700", marginTop: -10 },
  waveBox: { alignItems: "center", marginTop: 6 },
  live: { textAlign: "center", fontSize: 18, fontStyle: "italic", paddingHorizontal: 24, minHeight: 26 },
  hint: { textAlign: "center", paddingHorizontal: 24, marginTop: 4 },
  chat: { padding: 16, gap: 8, flexGrow: 1 },
  bubble: { maxWidth: "82%", paddingHorizontal: 14, paddingVertical: 10, borderRadius: 18 },
  mine: { alignSelf: "flex-end", borderBottomRightRadius: 6 },
  theirs: { alignSelf: "flex-start", borderBottomLeftRadius: 6, borderWidth: 1 },
  inputBar: { flexDirection: "row", alignItems: "center", marginHorizontal: 16, borderRadius: 24, borderWidth: 1, paddingLeft: 16, paddingRight: 6, paddingVertical: 6 },
  input: { flex: 1, fontSize: 16, paddingVertical: 8 },
  send: { width: 38, height: 38, borderRadius: 19, alignItems: "center", justifyContent: "center" },
  big: { margin: 16, height: 64, borderRadius: 32, alignItems: "center", justifyContent: "center" },
  bigText: { color: "#FFFFFF", fontSize: 22, fontWeight: "800", letterSpacing: 1 },
  settings: { padding: 16, gap: 12 },
  card: { borderRadius: 18, borderWidth: 1, padding: 16, gap: 6 },
  cardTitle: { fontSize: 18, fontWeight: "700", marginBottom: 4 },
  row: { flexDirection: "row", alignItems: "center", gap: 12, marginTop: 8 },
  field: { borderWidth: 1, borderRadius: 12, paddingHorizontal: 12, paddingVertical: 10, fontSize: 16, marginTop: 4 },
  button: { marginTop: 10, borderWidth: 1, borderRadius: 14, paddingVertical: 12, alignItems: "center" },
  segment: { flexDirection: "row", gap: 8 },
  segItem: { flex: 1, borderWidth: 1, borderRadius: 12, paddingVertical: 10, alignItems: "center" },
});
