import { Linking, Platform } from "react-native";
import type { Abilities } from "../brain/assistant";
import type { Settings } from "./settings";

/** Edit distance, for names the recogniser spells a little wrong ("rahool" → Rahul). */
function distance(a: string, b: string): number {
  const d = Array.from({ length: a.length + 1 }, (_, i) => [i, ...Array(b.length).fill(0)]);
  for (let j = 1; j <= b.length; j++) d[0][j] = j;
  for (let i = 1; i <= a.length; i++)
    for (let j = 1; j <= b.length; j++)
      d[i][j] = Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
  return d[a.length][b.length];
}

const simple = (s: string) => s.toLowerCase().replace(/[^a-z0-9 ]/g, "").trim();

/** Best contact for a spoken name: exact, then starts-with or word match, then close spelling. */
export function bestContact<T extends { name: string }>(spoken: string, contacts: T[]): T | null {
  const want = simple(spoken);
  if (!want) return null;
  let best: T | null = null;
  let bestScore = Infinity;
  for (const c of contacts) {
    const name = simple(c.name);
    if (!name) continue;
    let score: number;
    if (name === want) score = 0;
    else if (name.startsWith(`${want} `) || name.split(" ").includes(want)) score = 1;
    else {
      const parts = [name, ...name.split(" ")];
      const ratio = Math.min(...parts.map((p) => distance(p, want) / Math.max(p.length, want.length)));
      score = ratio <= 0.34 ? 2 + ratio : Infinity;
    }
    if (score < bestScore) { bestScore = score; best = c; }
  }
  return best;
}

/** iPhone and web (and Android without the engine): what the JavaScript Jarvis can do. */
export function makeAbilities(settings: () => Settings): Abilities {
  return {
    canChooseSim: false,
    now: () => new Date(),

    async call(name) {
      if (Platform.OS === "web") return null;
      const Contacts = await import("expo-contacts");
      const perm = await Contacts.requestPermissionsAsync();
      if (!perm.granted) return null;
      const all = await Contacts.Contact.getAllDetails([Contacts.ContactField.FULL_NAME, Contacts.ContactField.PHONES] as const, { limit: 5000 });
      const list = all
        .map((c) => ({ name: c.fullName ?? "", number: c.phones?.[0]?.number ?? "" }))
        .filter((c) => c.name && c.number);
      const hit = bestContact(name, list);
      if (!hit) return null;
      // iPhone asks you to confirm the call; Android opens the dialer.
      await Linking.openURL(`tel:${hit.number.replace(/[^\d+]/g, "")}`);
      return hit.name;
    },

    async navigate(place) {
      const s = settings();
      const where = place === "home" && s.home ? s.home : (place === "office" || place === "work") && s.office ? s.office : place;
      const q = encodeURIComponent(where);
      const url = Platform.OS === "ios"
        ? `https://maps.apple.com/?daddr=${q}&dirflg=d`
        : `https://www.google.com/maps/dir/?api=1&destination=${q}&travelmode=driving`;
      await Linking.openURL(url);
    },

    async agenda(day) {
      if (Platform.OS === "web") return null;
      const Calendar = await import("expo-calendar");
      const perm = await Calendar.requestCalendarPermissions();
      if (!perm.granted) return null;
      const start = new Date();
      start.setHours(0, 0, 0, 0);
      start.setDate(start.getDate() + day);
      const end = new Date(start);
      end.setDate(end.getDate() + 1);
      const calendars = await Calendar.getCalendars(Calendar.EntityTypes.EVENT);
      const events = await Calendar.listEvents(calendars, start, end);
      return events
        .map((e) => ({ title: e.title || "Untitled", start: new Date(e.startDate ?? start), allDay: Boolean(e.allDay) }))
        .sort((a, b) => Number(b.allDay) - Number(a.allDay) || a.start.getTime() - b.start.getTime());
    },
  };
}
