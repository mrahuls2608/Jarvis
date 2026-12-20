import * as P from "./parser";
import type { Command } from "./parser";

/** What the phone or browser can do. iPhone and web can't do everything Android can. */
export interface Abilities {
  /** Finds a contact and starts the call; returns the contact's name, or null if not found. */
  call(name: string, sim: 1 | 2 | null): Promise<string | null>;
  /** True if the phone lets Jarvis pick SIM 1 or SIM 2 (only the Android engine). */
  canChooseSim: boolean;
  navigate(place: string): Promise<void>;
  /** Events for today (0) or tomorrow (1); null = calendar not available here. */
  agenda(day: 0 | 1): Promise<{ title: string; start: Date; allDay: boolean }[] | null>;
  now(): Date;
}

export type Listen = "commands" | "name" | "place" | "anything";

export interface Reply {
  speech: string | null;
  listen: Listen;
  /** true = go quiet and forget the chat; false = wake up. */
  standby?: boolean;
  stopDrivingMode?: boolean;
}

const say = (speech: string | null, listen: Listen = "commands", extra: Partial<Reply> = {}): Reply => ({ speech, listen, ...extra });

const ANDROID_ONLY = "That needs Jarvis on an Android phone.";

export const HELP =
  "Say: what's the time, what's the date, call a name, navigate home, what's on my calendar, " +
  "change wake word, sleep, or start. With AI answers on, ask me anything after saying Jarvis.";

/**
 * The JavaScript Jarvis, for iPhone and web (Android uses the native engine).
 * Remembers only this drive's open question (who to call, where to go); nothing is saved.
 */
export class Assistant {
  private waitingFor: "name" | "place" | "wakeWord" | null = null;
  constructor(private readonly can: Abilities, private readonly onWakeWord: (w: string) => void) {}

  get isWaitingForAnswer() {
    return this.waitingFor !== null;
  }

  /** The command these words mean, using what Jarvis just asked. Null = no command. */
  understand(text: string): Command | null {
    const cmd = P.parse(text);
    if (this.waitingFor === "name") {
      if (cmd?.type === "Cancel") return cmd;
      const name = P.nameFrom(text);
      return name ? { type: "Call", target: name, sim: null } : null;
    }
    if (this.waitingFor === "place") {
      if (cmd?.type === "Cancel" || cmd?.type === "Navigate") return cmd;
      const place = P.placeFrom(text);
      return place ? { type: "Navigate", place } : null;
    }
    if (this.waitingFor === "wakeWord") {
      if (cmd?.type === "Cancel") return cmd;
      const phrase = P.normalizeWake(text);
      return phrase ? { type: "SetWakeWord", phrase } : null;
    }
    return cmd;
  }

  async execute(cmd: Command): Promise<Reply> {
    const wasWaiting = this.waitingFor;
    this.waitingFor = null;
    const now = this.can.now();
    switch (cmd.type) {
      case "Time":
        return say(`It's ${now.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" })}.`);
      case "Date":
        return say(`Today is ${now.toLocaleDateString([], { weekday: "long", day: "numeric", month: "long" })}.`);
      case "Help":
        return say(HELP);
      case "Wake":
        return say("Yes?", "anything");
      case "Standby":
        return say("Okay, I'll be quiet. Say start or my wake word when you need me.", "commands", { standby: true });
      case "Resume":
        return say("I'm listening.", "commands", { standby: false });
      case "StopDrivingMode":
        return say("Driving mode off. Drive safe!", "commands", { stopDrivingMode: true });
      case "Cancel":
        return say(wasWaiting ? "Okay, cancelled." : "Okay.");
      case "SetWakeWord": {
        if (!cmd.phrase) {
          this.waitingFor = "wakeWord";
          return say("What should my new wake word be?", "anything");
        }
        P.setWakeWord(cmd.phrase);
        this.onWakeWord(P.wakeWord());
        return say(`Done. Say ${P.wakeWord()} to wake me.`);
      }
      case "AskWhoToCall":
        this.waitingFor = "name";
        return say("Who should I call?", "name");
      case "Call": {
        const who = await this.can.call(cmd.target, cmd.sim);
        if (!who) {
          this.waitingFor = "name";
          return say(`I couldn't find ${cmd.target} in your contacts. Who should I call?`, "name");
        }
        return say(`Calling ${who}.`);
      }
      case "ChooseSim":
        return say(this.can.canChooseSim ? "Say call and a name first." : "This phone picks the SIM itself.");
      case "Navigate": {
        if (!cmd.place) {
          this.waitingFor = "place";
          return say("Where to?", "place");
        }
        await this.can.navigate(cmd.place);
        return say(`Starting navigation to ${cmd.place}.`);
      }
      case "Agenda": {
        const events = await this.can.agenda(cmd.day);
        const when = cmd.day === 0 ? "today" : "tomorrow";
        if (events === null) return say("I can't read your calendar here. Allow calendar access in settings.");
        if (!events.length) return say(`Nothing on your calendar ${when}.`);
        const list = events.slice(0, 5).map((e) => (e.allDay ? `All day: ${e.title}` : `${time(e.start)}: ${e.title}`));
        return say(`You have ${events.length} ${events.length === 1 ? "event" : "events"} ${when}. ${list.join(". ")}.`);
      }
      case "NextEvent": {
        const today = (await this.can.agenda(0)) ?? [];
        const tomorrow = (await this.can.agenda(1)) ?? [];
        const next = [...today, ...tomorrow].find((e) => !e.allDay && e.start.getTime() > now.getTime());
        if (!next) return say("No more meetings today or tomorrow.");
        const mins = Math.round((next.start.getTime() - now.getTime()) / 60000);
        const inText = mins < 60 ? `in ${mins} minutes` : `in about ${Math.round(mins / 60)} hours`;
        return say(`Your next event is ${next.title} at ${time(next.start)}, ${inText}.`);
      }
      case "NextSong": case "PreviousSong": case "Pause": case "Play": case "VolumeUp": case "VolumeDown":
      case "SetVolume": case "NowPlaying": case "NextTurn": case "Eta": case "ReadMessages":
        return say(ANDROID_ONLY);
    }
  }

  /** What to say when the words aren't a command; null = let the AI (or "not a command") handle it. */
  notUnderstood(): Reply | null {
    if (this.waitingFor === "name") return say("Sorry, who should I call?", "name");
    if (this.waitingFor === "place") return say("Sorry, where to?", "place");
    if (this.waitingFor === "wakeWord") return say("Sorry, what should my new wake word be?", "anything");
    return null;
  }
}

function time(d: Date) {
  return d.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
}
