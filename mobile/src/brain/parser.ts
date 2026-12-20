/**
 * Everything Jarvis understands, as words → command. Same rules as the Android app's
 * CommandParser.kt, so iPhone and web hear the same commands. No React, no platform code.
 */
export type Command =
  | { type: "NextSong" } | { type: "PreviousSong" } | { type: "Pause" } | { type: "Play" }
  | { type: "VolumeUp" } | { type: "VolumeDown" } | { type: "SetVolume"; percent: number }
  | { type: "NowPlaying" } | { type: "Time" } | { type: "Date" } | { type: "NextTurn" } | { type: "Eta" }
  | { type: "Agenda"; day: 0 | 1 } | { type: "NextEvent" } | { type: "Navigate"; place: string | null }
  | { type: "ReadMessages" } | { type: "Call"; target: string; sim: 1 | 2 | null } | { type: "ChooseSim"; sim: 1 | 2 }
  | { type: "Cancel" } | { type: "StopDrivingMode" } | { type: "Help" } | { type: "Wake" } | { type: "AskWhoToCall" }
  | { type: "Standby" } | { type: "Resume" } | { type: "SetWakeWord"; phrase: string | null };

const c = <T extends Command["type"]>(type: T) => ({ type }) as Extract<Command, { type: T }>;

let wakeWordValue = "jarvis";

export function normalizeWake(s: string): string {
  return s.toLowerCase().replace(/’/g, "'").replace(/[^a-z0-9' ]/g, " ").replace(/\s+/g, " ").trim();
}

/** Your own wake word ("Jarvis" by default). "Jarvis" always works too. */
export function setWakeWord(phrase: string) {
  wakeWordValue = normalizeWake(phrase) || "jarvis";
}
export const wakeWord = () => wakeWordValue;

const esc = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

/** While asleep: does this wake Jarvis? */
export function wakesUp(raw: string): boolean {
  const t = normalizeWake(raw);
  if (!t) return false;
  const words = t.split(" ");
  if (/\b(?:wake ?up|wakeup|start|resume)\b/.test(t) && words.length <= 8) return true;
  return [...new Set([wakeWordValue, "jarvis"])].some((n) => new RegExp(`(?:^| )${esc(n)}(?: |$)`).test(t));
}

export function isAddressed(raw: string): boolean {
  const t = normalizeWake(raw);
  const w = wakeWordValue;
  return ["jarvis", w, "hey jarvis", "ok jarvis", `hey ${w}`, `ok ${w}`].some((p) => t === p || t.startsWith(`${p} `));
}

const wakeChangeRegex =
  /^(?:please )?(?:change|set|update|make|switch)(?: my| the| your)? (?:a?wake(?: ?up)?(?: key ?word| word| call| phrase| name| command)?|key ?word|activation word|hot ?word|trigger word|call ?sign|name)(?: to| as| into)?(?: (.+))?$/;

/** Lenient answer to "SIM 1 or SIM 2?". */
export function simAnswer(raw: string): 1 | 2 | null {
  const t = normalizeWake(raw).replace(/\b(sim|seem|sym|cim|sin)(\d)/g, "$1 $2");
  const words = t.split(" ").filter(Boolean);
  if (!words.length || words.length > 8) return null;
  const one = new Set(["1", "one", "won", "first", "1st"]);
  const two = new Set(["2", "two", "second", "2nd"]);
  const simWords = new Set(["sim", "seem", "sym", "cim", "sin", "sims", "some"]);
  const hasSim = words.some((w) => simWords.has(w));
  const ones = words.filter((w) => one.has(w)).length;
  const twos = words.filter((w) => two.has(w)).length + (hasSim ? words.filter((w) => w === "to" || w === "too").length : 0);
  if (words.some((w) => w === "second" || w === "2nd")) return 2;
  if (words.some((w) => w === "first" || w === "1st")) return 1;
  if (ones > 0 && twos === 0) return 1;
  if (twos > 0 && ones === 0) return 2;
  return null;
}

const fillerPrefixes = [
  "hey jarvis", "ok jarvis", "okay jarvis", "hi jarvis", "jarvis",
  "please", "can you", "could you", "would you", "will you", "i want to", "i wanna",
  "hey", "ok", "okay",
];

const SIM_WORD = "(?:sim|seem|sym|cim|sin|sims|some)";
const ONE = "(?:1|one|won|first|1st)";
const TWO = "(?:2|two|to|too|second|2nd)";
const simOnlyRegex = new RegExp(
  `^(?:go with |go on |go for |choose |select |take |pick |dial with |call with |call from |call on |use |using |on |via |with |from |through )?(?:the )?(?:${SIM_WORD}\\s*(?:card\\s*)?(?:number\\s*)?)?(${ONE}|${TWO})(?: sim| one)?$`,
);
const callRegex =
  /^(?:(?:please |can you |could you |will you |just )?(?:make a call to|make a call|place a call to|give a call to|give a ring to|call up|call to|calls|called|calling|call|kall|kal|cal|phone|dial|ring|connect me to|connect to|get me|talk to))\s+(.+)$/;
const trailingSimRegex = new RegExp(`\\s+(?:on|using|with|from|via|through|by)\\s+(?:the\\s+)?${SIM_WORD}\\s*(${ONE}|${TWO})$`);
const trailingSimRegex2 = new RegExp(`\\s+${SIM_WORD}\\s*(${ONE}|${TWO})$`);

const simNumber = (w: string): 1 | 2 => (["1", "one", "won", "first", "1st"].includes(w) ? 1 : 2);

/** "to the airport please" → "airport"; "my house" → "home". */
export function placeFrom(raw: string): string {
  let t = normalizeWake(raw);
  const m = /^(?:navigate|take me|directions|drive me|go)(?: to)? /.exec(t);
  if (m) t = t.slice(m[0].length);
  t = t.replace(/^(?:to |the |my )+/, "").replace(/\s+(?:please|now)$/, "").trim();
  if (["house", "home", "my house", "my place"].includes(t)) return "home";
  if (["office", "work"].includes(t)) return t;
  if (t === "workplace") return "work";
  return t;
}

/** "calls amma", "call to amma please", "amma" → "amma". */
export function nameFrom(raw: string): string {
  let t = normalizeWake(raw);
  const m = callRegex.exec(t);
  if (m) t = m[1];
  return t.replace(/^(?:to |the |my )+/, "").replace(/\s+(?:please|now|na|ji please)$/, "").trim();
}

export function normalize(raw: string): string {
  let s = raw.toLowerCase().replace(/’/g, "'").replace(/[^a-z0-9' +]/g, " ").replace(/\s+/g, " ").trim();
  const custom = wakeWordValue;
  if (custom !== "jarvis") {
    for (const w of [`hey ${custom}`, `ok ${custom}`, custom]) {
      if (s === w) return "";
      if (s.startsWith(`${w} `)) { s = s.slice(w.length + 1).trim(); break; }
    }
  }
  let changed = true;
  while (changed) {
    changed = false;
    for (const p of fillerPrefixes) {
      if (s === p) return "";
      if (s.startsWith(`${p} `)) { s = s.slice(p.length + 1).trim(); changed = true; }
    }
  }
  if (s.endsWith(" please")) s = s.slice(0, -7);
  if (s.endsWith(" jarvis")) s = s.slice(0, -7);
  return s.trim();
}

export function parse(raw: string): Command | null {
  return parseExact(raw) ?? findInside(raw);
}

const unsafeInside = new Set<Command["type"]>(["Standby", "Resume", "Cancel", "StopDrivingMode", "Wake", "AskWhoToCall", "Help"]);

/** A command inside a longer sentence ("can you play music now"); never stop/cancel from chatter. */
function findInside(raw: string): Command | null {
  const words = normalize(raw).split(" ").filter(Boolean);
  if (words.length < 2 || words.length > 12) return null;
  const callAt = words.findIndex((w) => ["call", "dial", "phone", "ring"].includes(w));
  if (callAt >= 1 && callAt <= 3 && callAt < words.length - 1 && !["you", "me", "back", "it", "later"].includes(words[callAt + 1])) {
    const cmd = parseExact(words.slice(callAt).join(" "));
    if (cmd?.type === "Call") return cmd;
  }
  for (let len = words.length - 1; len >= 1; len--) {
    for (let start = 0; start <= words.length - len; start++) {
      const cmd = parseExact(words.slice(start, start + len).join(" "));
      if (!cmd) continue;
      if (cmd.type === "Call" || unsafeInside.has(cmd.type) || cmd.type === "ChooseSim" || cmd.type === "SetWakeWord") continue;
      if (len === 1 && !["Pause", "Play", "Time", "Date"].includes(cmd.type)) continue;
      return cmd;
    }
  }
  return null;
}

const levels: Record<string, number> = { max: 100, maximum: 100, full: 100, half: 50, medium: 50, minimum: 10, min: 10, zero: 0, mute: 0 };
const numWords: Record<string, number> = {
  ten: 10, twenty: 20, thirty: 30, forty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90, hundred: 100, "one hundred": 100,
};

function parseExact(raw: string): Command | null {
  const plain = raw.toLowerCase().replace(/[^a-z0-9' ]/g, " ").replace(/\s+/g, " ").trim();
  if (/^(?:(?:hey|ok|okay|hi|hello) )?jarvis$/.test(plain)) return c("Wake");
  const wake = wakeWordValue;
  if (plain === wake || plain === `hey ${wake}` || plain === `ok ${wake}`) return c("Wake");
  let m = wakeChangeRegex.exec(plain);
  if (m) return { type: "SetWakeWord", phrase: m[1]?.trim() || null };
  const s = normalize(raw);
  if (!s) return null;
  m = wakeChangeRegex.exec(s);
  if (m) return { type: "SetWakeWord", phrase: m[1]?.trim() || null };
  if (["call", "make a call", "phone call", "call someone", "make a phone call"].includes(s)) return c("AskWhoToCall");

  if (["stop", "stop listening", "stop jarvis", "be quiet", "go to sleep", "sleep", "quiet"].includes(s)) return c("Standby");
  if (/^(?:(?:you can |please |now )?(?:go to |go )?sleep|take a (?:nap|break)|stop listening|be quiet|keep quiet)(?: .*)?$/.test(s) &&
    !/\b(?:music|song|songs)\b/.test(s)) return c("Standby");
  if (["start", "start listening", "start jarvis", "wake up", "wakeup", "wake", "start again", "come back", "get up",
    "wake up jarvis", "jarvis wake up", "jarvis wakeup", "are you there", "you there"].includes(s)) return c("Resume");
  if (/^(?:stop|exit|end|close|quit|turn off|switch off|disable) (?:the )?(?:driving mode|drive mode|assistant)$/.test(s) ||
    ["goodbye", "bye", "bye bye", "driving mode off"].includes(s)) return c("StopDrivingMode");
  if (["cancel", "cancel it", "cancel call", "cancel the call", "never mind", "nevermind", "no", "don't call", "dont call",
    "do not call", "forget it", "leave it"].includes(s)) return c("Cancel");

  m = simOnlyRegex.exec(s);
  if (m) return { type: "ChooseSim", sim: simNumber(m[1]) };

  m = callRegex.exec(s);
  if (m) {
    let target = m[1].trim();
    let sim: 1 | 2 | null = null;
    const sm = trailingSimRegex.exec(target) ?? trailingSimRegex2.exec(target);
    if (sm) { sim = simNumber(sm[1]); target = target.slice(0, sm.index).trim(); }
    target = target.replace(/^to /, "").replace(/^my /, "").replace(/^contact /, "").trim();
    for (const suf of [" please", " right now", " now", " immediately", " for me"]) if (target.endsWith(suf)) target = target.slice(0, -suf.length);
    target = target.trim();
    if (target && !["it", "him", "her", "them"].includes(target)) return { type: "Call", target, sim };
  }

  if (["help", "what can you do", "what can i say", "commands"].includes(s)) return c("Help");

  if (/^(?:(?:play )?(?:the )?next(?: song| track| one| music)?|go next|(?:play )?(?:another|a different|different) song|change song|skip(?: this| it| song| this song| the song| track)?|change (?:the )?(?:song|track)|play (?:the )?next (?:song|track)|go to (?:the )?next (?:song|track)?)$/.test(s)) return c("NextSong");
  if (/^(?:(?:play )?(?:the )?(?:previous|last|prior)(?: song| track| one)?|go back(?: a song)?|back|go to (?:the )?previous (?:song|track)?|replay(?: song)?)$/.test(s)) return c("PreviousSong");
  if (/^(?:pause(?: the)?(?: music| song| it| track)?|stop(?: the)?(?: music| song| songs| playing| it)|mute(?: (?:the )?music)?)$/.test(s)) return c("Pause");
  if (/^(?:play|resume|continue|unpause|play (?:the )?(?:music|song|songs|it)|play (?:a|some) (?:song|songs|music)|start (?:the )?music|resume (?:the )?music|resume (?:the )?(?:music|song|it)|start (?:the )?(?:music|song)|continue (?:the )?(?:music|song))$/.test(s)) return c("Play");
  if (/^(?:(?:a )?(?:little |bit |a bit )?louder|increase|raise|volume (?:up|increase|high|higher)|(?:increase|raise) (?:the )?(?:volume|sound)|turn (?:it |the volume |the sound )?up|sound up|more volume|too low|can't hear|cant hear|call volume up)(?: a bit| a little| please)?$/.test(s)) return c("VolumeUp");
  if (/^(?:quieter|softer|decrease|reduce|lower|volume (?:down|decrease|reduce|low|lower)|(?:decrease|reduce|lower) (?:the )?(?:volume|sound)|turn (?:it |the volume |the sound )?down|sound down|less volume|too loud|call volume down)(?: a bit| a little| please)?$/.test(s)) return c("VolumeDown");

  m = /^(?:set |make |put |turn )?(?:the )?(?:volume|sound)(?: to| at| on)? (.+?)(?: percent| per cent|%)?$/.exec(s) ?? /^(max|maximum|full|half|medium|minimum|min) (?:volume|sound)$/.exec(s);
  if (m) {
    const v = m[1].trim();
    const pct = /^\d+$/.test(v) ? Number(v) : numWords[v] ?? levels[v];
    if (pct !== undefined && pct >= 0 && pct <= 100) return { type: "SetVolume", percent: pct };
  }
  {
    const w = s.split(" ");
    if (w.length <= 7 && w.some((x) => ["volume", "sound", "audio", "loud", "louder", "quieter", "softer"].includes(x))) {
      const up = ["up", "increase", "increased", "raise", "high", "higher", "more", "louder", "full", "max", "maximum", "boost", "plus"];
      const down = ["down", "decrease", "decreased", "reduce", "reduced", "lower", "low", "less", "quieter", "softer", "minimum", "min", "minus"];
      const u = w.filter((x) => up.includes(x)).length;
      const d = w.filter((x) => down.includes(x)).length;
      if (u > d) return c("VolumeUp");
      if (d > u) return c("VolumeDown");
    }
  }

  if (/^(?:(?:what|which|whats|what's)(?: is)? (?:song|this song|the song|playing|is playing|song is (?:this|playing)|this)(?: song)?|(?:what|which) song is (?:this|playing)|now playing|who is singing|whats playing|what's playing|song name|which song|what's this song|whats this song)$/.test(s)) return c("NowPlaying");

  if (/^(?:when is |what is |what's |whats )?(?:my |the )?next (?:meeting|event|appointment|call on my calendar)(?: .*)?$/.test(s)) return c("NextEvent");
  if ((/\b(?:calendar|events?|meetings?|schedule|agenda|appointments?)\b/.test(s) && !/^(?:call|dial|phone|ring) /.test(s)) ||
    /^(?:(?:what's|whats|what is|what do i have|anything) on (?:for )?(?:today|tomorrow)|what do i have (?:today|tomorrow)|am i free (?:today|tomorrow))$/.test(s))
    return { type: "Agenda", day: /\btomorrow\b/.test(s) ? 1 : 0 };

  m = /^(?:please )?(?:navigate|start navigation|take me|route me|drive me|(?:(?:give|get) me )?(?:directions|navigation|the way) to)(?: to)?(?: (.+))?$/.exec(s);
  if (m) return { type: "Navigate", place: placeFrom(m[1] ?? "") || null };
  if (["go home", "go to home", "go to office", "go to work", "lets go home", "let's go home", "take me home"].includes(s)) {
    const rest = s.slice(s.indexOf("go ") + 3).replace(/^to /, "").replace(/^home/, "");
    return { type: "Navigate", place: placeFrom(rest || "home") };
  }

  if ((/\b(?:eta|arrival|arrive|arriving|reach|reaching|destination|remaining|left to go|to go)\b/.test(s) && !/\b(?:call|song|music)\b/.test(s)) ||
    /^(?:how (?:much|many) (?:more )?(?:time|minutes|kilometres|kilometers|km)|how long|how far)(?: (?:more|left|is it|still|now|will it take|does it take|to go))*$/.test(s))
    return c("Eta");

  if (/\b(?:read|any|new|check|who)\b.*\b(?:messages?|whatsapp|texts?|sms|messaged|texted)\b/.test(s) ||
    ["messages", "my messages", "whatsapp", "read it", "read message", "read messages"].includes(s)) return c("ReadMessages");

  if ((/\bturn\b/.test(s) && /\b(?:next|when|where|which|how far)\b/.test(s)) ||
    /\b(?:directions?|next instruction|where do i go|where should i go|next exit)\b/.test(s)) return c("NextTurn");

  if ((/\b(?:what|whats|what's|tell me|say|check|know)\b.*\btime\b/.test(s) && !s.includes("how much time")) ||
    /^(?:the )?(?:time|time now|current time|time please|clock)$/.test(s)) return c("Time");

  if (/\b(?:what|whats|what's|tell me|which)\b.*\b(?:date|day|today)\b/.test(s) ||
    ["date", "today's date", "todays date", "today", "date please", "day today"].includes(s)) return c("Date");

  return null;
}
