import { httpsCallable } from "firebase/functions";
import { firebase } from "./firebase";

export interface Turn {
  role: "user" | "assistant";
  text: string;
}

/**
 * Asks the AI (Claude, through your Firebase backend). Returns the spoken answer.
 * Sends only the question and the last few lines of this drive's chat; nothing is stored.
 */
export async function askAi(question: string, history: Turn[]): Promise<string> {
  const fb = firebase();
  if (!fb) return "AI answers aren't set up in this build.";
  if (!fb.auth.currentUser) return "Sign in first to use AI answers.";
  const ask = httpsCallable<
    { question: string; history: Turn[]; localTime: string; timeZone: string },
    { answer: string }
  >(fb.functions, "ask", { timeout: 60_000 });
  const now = new Date();
  try {
    const res = await ask({
      question,
      history: history.slice(-6),
      localTime: now.toLocaleString([], { weekday: "long", day: "numeric", month: "long", year: "numeric", hour: "numeric", minute: "2-digit" }),
      timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
    });
    return res.data.answer;
  } catch (e) {
    const msg = e instanceof Error ? e.message : "";
    return msg && msg.length < 120 ? msg : "Sorry, I couldn't reach the AI. Check your internet.";
  }
}
