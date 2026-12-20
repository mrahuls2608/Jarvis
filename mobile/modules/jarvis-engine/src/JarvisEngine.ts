import { Platform } from "react-native";
import { requireOptionalNativeModule, type EventSubscription } from "expo-modules-core";

/** What the Android engine (the original Jarvis voice service) reports. */
export type EngineState = "OFF" | "STANDBY" | "LISTENING" | "HEARING" | "THINKING" | "SPEAKING" | "IN_CALL";

export interface EngineMessage {
  fromUser: boolean;
  text: string;
  time: number;
}

export interface EngineSnapshot {
  running: boolean;
  state: EngineState;
  messages: EngineMessage[];
  live: string;
  hint: string | null;
  wakeWord: string;
  wakeWordOnly: boolean;
  diagnostics: Record<string, string>;
}

type Events = {
  onChange: (s: EngineSnapshot) => void;
  onLevel: (e: { level: number }) => void;
  onAiQuestion: (e: { id: string; question: string }) => void;
};

interface NativeEngine {
  snapshot(): EngineSnapshot;
  start(): void;
  stop(): void;
  sendText(text: string): void;
  setWakeWord(phrase: string): void;
  setWakeWordOnly(on: boolean): void;
  setAiEnabled(on: boolean): void;
  answerAi(id: string, answer: string | null): void;
  addListener<K extends keyof Events>(event: K, listener: Events[K]): EventSubscription;
}

/**
 * The Android voice engine: offline listening with the screen off, calls with SIM 1/2,
 * music and volume control, calendar. Null on iPhone and web (they use the JavaScript brain).
 */
export const JarvisEngine: NativeEngine | null =
  Platform.OS === "android" ? requireOptionalNativeModule<NativeEngine>("JarvisEngine") : null;
