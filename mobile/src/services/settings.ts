import { useCallback, useEffect, useRef, useState } from "react";
import AsyncStorage from "@react-native-async-storage/async-storage";
import { doc, onSnapshot, serverTimestamp, setDoc } from "firebase/firestore";
import type { User } from "firebase/auth";
import { firebase } from "./firebase";

/** Your settings. The only thing Jarvis keeps; synced to your account when you sign in. */
export interface Settings {
  wakeWord: string;
  wakeWordOnly: boolean;
  home: string;
  office: string;
  /** Send questions that aren't commands to the AI (needs sign-in and internet). Off by default. */
  aiAnswers: boolean;
  theme: "auto" | "dark" | "light";
}

export const defaultSettings: Settings = {
  wakeWord: "jarvis",
  wakeWordOnly: false,
  home: "",
  office: "",
  aiAnswers: false,
  theme: "dark",
};

const KEY = "jarvis.settings.v1";

function clean(raw: unknown): Partial<Settings> {
  if (typeof raw !== "object" || raw === null) return {};
  const r = raw as Record<string, unknown>;
  const out: Partial<Settings> = {};
  if (typeof r.wakeWord === "string" && r.wakeWord.trim()) out.wakeWord = r.wakeWord.slice(0, 40);
  if (typeof r.wakeWordOnly === "boolean") out.wakeWordOnly = r.wakeWordOnly;
  if (typeof r.home === "string") out.home = r.home.slice(0, 200);
  if (typeof r.office === "string") out.office = r.office.slice(0, 200);
  if (typeof r.aiAnswers === "boolean") out.aiAnswers = r.aiAnswers;
  if (r.theme === "auto" || r.theme === "dark" || r.theme === "light") out.theme = r.theme;
  return out;
}

/** Settings kept on the device, and mirrored to Firestore (users/{uid}) while signed in. */
export function useSettings(user: User | null) {
  const [settings, setSettings] = useState<Settings>(defaultSettings);
  const [loaded, setLoaded] = useState(false);
  const latest = useRef(settings);
  latest.current = settings;

  useEffect(() => {
    AsyncStorage.getItem(KEY)
      .then((s) => s && setSettings({ ...defaultSettings, ...clean(JSON.parse(s)) }))
      .catch(() => {})
      .finally(() => setLoaded(true));
  }, []);

  // Signed in: the account's copy wins; a new account gets this device's settings.
  useEffect(() => {
    const fb = firebase();
    if (!fb || !user || !loaded) return;
    const ref = doc(fb.db, "users", user.uid);
    return onSnapshot(
      ref,
      (snap) => {
        if (!snap.exists()) {
          setDoc(ref, { ...latest.current, updatedAt: serverTimestamp() }).catch(() => {});
          return;
        }
        const next = { ...latest.current, ...clean(snap.data()) };
        setSettings(next);
        AsyncStorage.setItem(KEY, JSON.stringify(next)).catch(() => {});
      },
      () => {},
    );
  }, [user, loaded]);

  const update = useCallback(
    (patch: Partial<Settings>) => {
      const next = { ...latest.current, ...clean(patch) };
      setSettings(next);
      AsyncStorage.setItem(KEY, JSON.stringify(next)).catch(() => {});
      const fb = firebase();
      if (fb && user) {
        setDoc(doc(fb.db, "users", user.uid), { ...clean(patch), updatedAt: serverTimestamp() }, { merge: true }).catch(() => {});
      }
    },
    [user],
  );

  return { settings, update, loaded };
}
