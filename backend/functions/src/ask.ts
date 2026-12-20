import Anthropic from "@anthropic-ai/sdk";

/** The model that answers questions Jarvis has no command for. */
export const MODEL = "claude-opus-5-5";

export const SYSTEM_PROMPT = `You are Jarvis, a voice assistant the user talks to while driving.
Your answer is read aloud by text-to-speech, so:
- Answer in one or two short spoken sentences (under 40 words) unless the user asks for more.
- Plain words only: no markdown, lists, emoji, links or symbols that sound odd when read aloud.
- Lead with the answer itself. No greetings, no "great question".
- The user is driving: never suggest reading the screen, typing, or anything that takes their eyes off the road.
- For live facts (weather, scores, news, opening hours, prices) use web search, and say the answer briefly.
- If you don't know or can't find it, say so in one sentence.`;

export interface Turn {
  role: "user" | "assistant";
  text: string;
}

export interface AskInput {
  question: string;
  /** Last few turns of this drive's chat (kept on the phone only; sent so follow-ups make sense). */
  history: Turn[];
  /** The phone's local time, e.g. "Sunday 20 December 2026, 6:42 PM", and time zone. */
  localTime?: string;
  timeZone?: string;
}

export class InputError extends Error {}

const MAX_QUESTION = 500;
const MAX_TURNS = 6;
const MAX_TURN_TEXT = 500;

/** Checks and trims what the app sent. Throws InputError for anything unusable. */
export function parseInput(data: unknown): AskInput {
  if (typeof data !== "object" || data === null) throw new InputError("Send { question }.");
  const d = data as Record<string, unknown>;
  const question = typeof d.question === "string" ? d.question.trim() : "";
  if (!question) throw new InputError("The question is empty.");
  if (question.length > MAX_QUESTION) throw new InputError("The question is too long.");
  const history: Turn[] = [];
  if (Array.isArray(d.history)) {
    for (const t of d.history) {
      if (typeof t !== "object" || t === null) continue;
      const role = (t as Record<string, unknown>).role;
      const text = (t as Record<string, unknown>).text;
      if ((role === "user" || role === "assistant") && typeof text === "string" && text.trim()) {
        history.push({ role, text: text.trim().slice(0, MAX_TURN_TEXT) });
      }
    }
    history.splice(0, Math.max(0, history.length - MAX_TURNS));
  }
  const short = (v: unknown, n: number) => (typeof v === "string" && v.trim() ? v.trim().slice(0, n) : undefined);
  return { question, history, localTime: short(d.localTime, 80), timeZone: short(d.timeZone, 60) };
}

/** The conversation for Claude: alternating turns that start with the user and end with the question. */
export function buildMessages(input: AskInput): Anthropic.Beta.BetaMessageParam[] {
  const messages: Anthropic.Beta.BetaMessageParam[] = [];
  for (const t of input.history) {
    const last = messages[messages.length - 1];
    if (!last && t.role === "assistant") continue; // must start with the user
    if (last && last.role === t.role) {
      last.content = `${last.content as string}\n${t.text}`;
    } else {
      messages.push({ role: t.role, content: t.text });
    }
  }
  const context = [input.localTime && `Local time: ${input.localTime}`, input.timeZone && `Time zone: ${input.timeZone}`]
    .filter(Boolean)
    .join(". ");
  const question = context ? `${input.question}\n\n(${context}.)` : input.question;
  const last = messages[messages.length - 1];
  if (last && last.role === "user") last.content = `${last.content as string}\n${question}`;
  else messages.push({ role: "user", content: question });
  return messages;
}

/** Makes Claude's text safe to read aloud: no markdown, citations markers or URLs. */
export function spoken(text: string): string {
  return text
    .replace(/https?:\/\/\S+/g, "")
    .replace(/\[(\d+|[^\]]*source[^\]]*)\]/gi, "")
    .replace(/[*_`#>]+/g, "")
    .replace(/^\s*[-•]\s+/gm, "")
    .replace(/\s*\n+\s*/g, " ")
    .replace(/\s{2,}/g, " ")
    .trim();
}

/** Asks Claude and returns the spoken answer. */
export async function answer(client: Anthropic, input: AskInput): Promise<string> {
  const messages = buildMessages(input);
  // Web search can pause a long turn; continue it once.
  for (let attempt = 0; attempt < 2; attempt++) {
    const response = await client.beta.messages.create({
      model: MODEL,
      max_tokens: 4000,
      system: SYSTEM_PROMPT,
      output_config: { effort: "low" },
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      tools: [{ type: "web_search_20260318", name: "web_search", max_uses: 2 }],
      messages,
    });
    if (response.stop_reason === "refusal") return "Sorry, I can't help with that one.";
    if (response.stop_reason === "pause_turn") {
      messages.push({ role: "assistant", content: response.content });
      continue;
    }
    const text = response.content
      .filter((b): b is Anthropic.Beta.BetaTextBlock => b.type === "text")
      .map((b) => b.text)
      .join(" ");
    const out = spoken(text);
    return out || "Sorry, I don't have an answer for that.";
  }
  return "Sorry, that took too long. Please ask again.";
}
