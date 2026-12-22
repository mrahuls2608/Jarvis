import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { PermissionsAndroid, Platform } from "react-native";
import * as Speech from "expo-speech";
import { ExpoSpeechRecognitionModule, useSpeechRecognitionEvent } from "expo-speech-recognition";
import { JarvisEngine, type EngineSnapshot, type EngineState } from "../modules/jarvis-engine";
import { Assistant, type Listen } from "./brain/assistant";
import * as P from "./brain/parser";
import { askAi, type Turn } from "./services/ai";
import { makeAbilities } from "./services/abilities";
import type { Settings } from "./services/settings";

export interface ChatLine {
  fromUser: boolean;
  text: string;
  time: number;
}

export interface Jarvis {
  /** "android" = the full native engine; "js" = iPhone, web, or Android without it. */
  engine: "android" | "js";
  running: boolean;
  state: EngineState;
  messages: ChatLine[];
  live: string;
  hint: string | null;
  level: number;
  diagnostics: Record<string, string>;
  start(): Promise<void>;
  stop(): void;
  send(text: string): void;
}

const toTurns = (m: ChatLine[]): Turn[] => m.slice(-6).map((l) => ({ role: l.fromUser ? "user" : "assistant", text: l.text }));

/** Picks the Android engine when it's in this build, else the JavaScript one. */
export function useJarvis(settings: Settings, update: (p: Partial<Settings>) => void, signedIn: boolean): Jarvis {
  const native = useNativeJarvis(settings, update, signedIn);
  const js = useJsJarvis(settings, update, signedIn, !JarvisEngine);
  return JarvisEngine ? native : js;
}

// ---------- Android: the original Kotlin engine ----------

const ANDROID_PERMISSIONS = [
  "android.permission.RECORD_AUDIO",
  "android.permission.READ_CONTACTS",
  "android.permission.CALL_PHONE",
  "android.permission.READ_PHONE_STATE",
  "android.permission.READ_CALENDAR",
  "android.permission.POST_NOTIFICATIONS",
  "android.permission.BLUETOOTH_CONNECT",
] as const;

function useNativeJarvis(settings: Settings, update: (p: Partial<Settings>) => void, signedIn: boolean): Jarvis {
  const [snap, setSnap] = useState<EngineSnapshot | null>(() => JarvisEngine?.snapshot() ?? null);
  const [level, setLevel] = useState(0);
  const snapRef = useRef(snap);
  snapRef.current = snap;

  useEffect(() => {
    if (!JarvisEngine) return;
    const subs = [
      JarvisEngine.addListener("onChange", setSnap),
      JarvisEngine.addListener("onLevel", (e) => setLevel(e.level)),
      JarvisEngine.addListener("onAiQuestion", async ({ id, question }) => {
        const answer = await askAi(question, toTurns(snapRef.current?.messages ?? []));
        JarvisEngine?.answerAi(id, answer);
      }),
    ];
    setSnap(JarvisEngine.snapshot());
    return () => subs.forEach((s) => s.remove());
  }, []);

  // Settings → engine.
  useEffect(() => {
    if (!JarvisEngine) return;
    if (P.normalizeWake(settings.wakeWord) !== P.normalizeWake(JarvisEngine.snapshot().wakeWord)) JarvisEngine.setWakeWord(settings.wakeWord);
    JarvisEngine.setWakeWordOnly(settings.wakeWordOnly);
  }, [settings.wakeWord, settings.wakeWordOnly]);
  useEffect(() => {
    JarvisEngine?.setAiEnabled(settings.aiAnswers && signedIn);
  }, [settings.aiAnswers, signedIn]);

  // Wake word changed by voice ("change wake word to Friday") → settings (and your account).
  const engineWake = snap?.wakeWord;
  useEffect(() => {
    if (engineWake && P.normalizeWake(engineWake) !== P.normalizeWake(settings.wakeWord)) update({ wakeWord: engineWake });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [engineWake]);

  const start = useCallback(async () => {
    if (!JarvisEngine) return;
    if (Platform.OS === "android") {
      await PermissionsAndroid.requestMultiple(
        ANDROID_PERMISSIONS.filter((p) => p !== "android.permission.POST_NOTIFICATIONS" || Number(Platform.Version) >= 33)
          .filter((p) => p !== "android.permission.BLUETOOTH_CONNECT" || Number(Platform.Version) >= 31) as never,
      );
      const mic = await PermissionsAndroid.check("android.permission.RECORD_AUDIO");
      if (!mic) return;
    }
    JarvisEngine.start();
  }, []);

  return {
    engine: "android",
    running: snap?.running ?? false,
    state: snap?.state ?? "OFF",
    messages: snap?.messages ?? [],
    live: snap?.live ?? "",
    hint: snap?.hint ?? null,
    level,
    diagnostics: snap?.diagnostics ?? {},
    start,
    stop: () => JarvisEngine?.stop(),
    send: (text) => JarvisEngine?.sendText(text),
  };
}

// ---------- iPhone and web: JavaScript brain + the phone's or browser's speech ----------

function useJsJarvis(settings: Settings, update: (p: Partial<Settings>) => void, signedIn: boolean, active: boolean): Jarvis {
  const [running, setRunning] = useState(false);
  const [state, setState] = useState<EngineState>("OFF");
  const [messages, setMessages] = useState<ChatLine[]>([]);
  const [live, setLive] = useState("");
  const [hintText, setHintText] = useState<string | null>(null);
  const [level, setLevel] = useState(0);
  const [lastHeard, setLastHeard] = useState("—");
  const [lastError, setLastError] = useState("—");

  const settingsRef = useRef(settings);
  settingsRef.current = settings;
  const r = useRef({ running: false, standby: false, busy: false, listen: "commands" as Listen, messages: [] as ChatLine[] });

  const assistant = useMemo(
    () => new Assistant(makeAbilities(() => settingsRef.current), (w) => update({ wakeWord: w })),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [],
  );

  useEffect(() => P.setWakeWord(settings.wakeWord), [settings.wakeWord]);

  const add = (fromUser: boolean, text: string) => {
    if (r.current.standby && !fromUser) return;
    r.current.messages = [...r.current.messages, { fromUser, text, time: Date.now() }].slice(-60);
    setMessages(r.current.messages);
  };

  const hint = (text: string) => {
    setHintText(text);
    setTimeout(() => setHintText((h) => (h === text ? null : h)), 5000);
  };

  const listen = useCallback((mode: Listen) => {
    if (!active) return;
    if (!r.current.running) {
      r.current.busy = false;
      setState("OFF");
      return;
    }
    r.current.listen = mode;
    r.current.busy = false;
    setState(r.current.standby ? "STANDBY" : "LISTENING");
    try {
      ExpoSpeechRecognitionModule.start({
        lang: "en-IN",
        interimResults: true,
        continuous: false,
        maxAlternatives: 1,
        volumeChangeEventOptions: { enabled: true, intervalMillis: 120 },
        contextualStrings: ["Jarvis", settingsRef.current.wakeWord, "SIM 1", "SIM 2", "navigate home"],
      });
    } catch (e) {
      setLastError(String(e));
    }
  }, [active]);

  const speak = useCallback((text: string | null, then: Listen = "commands") => {
    if (text) add(false, text);
    if (!text || !r.current.running) {
      listen(then);
      return;
    }
    r.current.busy = true;
    setState("SPEAKING");
    let done = false;
    const after = () => {
      if (done) return;
      done = true;
      setTimeout(() => listen(then), 250);
    };
    Speech.speak(text, { language: "en-IN", rate: 1.05, onDone: after, onStopped: after, onError: after });
    // Some voices never report "done": carry on anyway.
    setTimeout(after, 2500 + text.length * 90);
  }, [listen]);

  const handle = useCallback(async (raw: string, typed: boolean) => {
    const text = raw.trim();
    if (!text) return;
    const st = r.current;
    if (st.standby) {
      if (P.wakesUp(text) || typed) {
        st.standby = false;
        speak("I'm listening.");
      } else listen("commands");
      return;
    }
    const addressed = P.isAddressed(text);
    if (!typed && settingsRef.current.wakeWordOnly && !addressed && !assistant.isWaitingForAnswer && st.listen === "commands") {
      listen("commands");
      return;
    }
    const aiOn = settingsRef.current.aiAnswers && signedIn;
    const cmd = assistant.understand(text);
    if (!cmd) {
      const again = assistant.notUnderstood();
      if (again) {
        add(true, text);
        speak(again.speech, again.listen);
        return;
      }
      const words = P.normalize(text).split(" ").filter(Boolean).length;
      if (aiOn && words >= 2 && (typed || addressed || st.listen === "anything")) {
        add(true, text);
        setState("THINKING");
        st.busy = true;
        const answer = await askAi(P.normalize(text), toTurns(st.messages.slice(0, -1)));
        speak(answer);
        return;
      }
      if (typed || (words <= 6 && !settingsRef.current.wakeWordOnly)) {
        add(true, text);
        speak(aiOn ? "Start with Jarvis to ask me anything." : `Sorry, I heard ${text}. That's not a command I know.`);
      } else {
        hint(`I heard "${text}", but that's not a command.`);
        listen("commands");
      }
      return;
    }
    add(true, text.charAt(0).toUpperCase() + text.slice(1));
    setState("THINKING");
    st.busy = true;
    const reply = await assistant.execute(cmd);
    if (reply.standby === true) {
      speak(reply.speech);
      st.standby = true;
      st.messages = [];
      setTimeout(() => setMessages([]), 3000);
      return;
    }
    if (reply.standby === false) st.standby = false;
    if (reply.stopDrivingMode) {
      if (reply.speech) Speech.speak(reply.speech, { language: "en-IN" });
      stopRef.current();
      return;
    }
    speak(reply.speech, reply.listen);
  }, [assistant, listen, speak, signedIn]);

  useSpeechRecognitionEvent("result", (e) => {
    if (!active) return;
    const t = e.results[0]?.transcript ?? "";
    setLive(t);
    if (e.isFinal) {
      setLastHeard(`“${t}”`);
      r.current.busy = true;
      ExpoSpeechRecognitionModule.abort();
      void handle(t, false);
      setTimeout(() => setLive(""), 1500);
    }
  });
  useSpeechRecognitionEvent("end", () => {
    if (active && r.current.running && !r.current.busy) setTimeout(() => !r.current.busy && listen(r.current.listen), 300);
  });
  useSpeechRecognitionEvent("error", (e) => {
    if (!active) return;
    if (e.error === "not-allowed" || e.error === "service-not-allowed") {
      setLastError("Microphone not allowed");
      hint("⚠️ Allow the microphone for Jarvis in settings.");
      stopRef.current();
    } else if (e.error !== "no-speech" && e.error !== "aborted") {
      setLastError(`${e.error}: ${e.message}`);
    }
  });
  useSpeechRecognitionEvent("volumechange", (e) => {
    if (active && typeof e?.value === "number") setLevel(Math.max(0, Math.min(1, (e.value + 2) / 12)));
  });

  const stop = useCallback(() => {
    r.current.running = false;
    r.current.standby = false;
    r.current.messages = [];
    setRunning(false);
    setState("OFF");
    setLive("");
    setLevel(0);
    try { ExpoSpeechRecognitionModule.abort(); } catch { /* not listening */ }
    setTimeout(() => setMessages([]), 2500);
  }, []);
  const stopRef = useRef(stop);
  stopRef.current = stop;

  const start = useCallback(async () => {
    if (!active || r.current.running) return;
    const perm = await ExpoSpeechRecognitionModule.requestPermissionsAsync();
    if (!perm.granted) {
      hint("⚠️ Jarvis needs the microphone and speech recognition.");
      return;
    }
    r.current.running = true;
    r.current.standby = false;
    setRunning(true);
    speak("Driving mode on. Say help to hear what I can do.");
  }, [active, speak]);

  return {
    engine: "js",
    running,
    state,
    messages,
    live,
    hint: hintText,
    level,
    diagnostics: {
      Platform: Platform.OS,
      Listener: running ? (Platform.OS === "web" ? "Browser speech recognition" : "Phone speech recognition") : "Off",
      "Last heard": lastHeard,
      "Last problem": lastError,
    },
    start,
    stop,
    send: (text) => {
      if (!r.current.running) {
        // Typed while driving mode is off: answer in the chat without listening.
        void handle(text, true);
        return;
      }
      r.current.busy = true;
      try { ExpoSpeechRecognitionModule.abort(); } catch { /* not listening */ }
      void handle(text, true);
    },
  };
}
