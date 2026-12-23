/** Night Drive theme: dark cinematic background, red accent (tail lights), sky blue as the second colour. Matches the landing page. */
export interface Palette {
  bg: string;
  card: string;
  text: string;
  sub: string;
  accent: string;
  onAccent: string;
  userBubble: string;
  jarvisBubble: string;
  border: string;
  on: string;
  off: string;
  warn: string;
  sky: string;
}

export const dark: Palette = {
  bg: "#0B0D10",
  card: "#171B21",
  text: "#F3F1EE",
  sub: "#A9B0BB",
  accent: "#FF5A4E",
  onAccent: "#FFFFFF",
  userBubble: "#FF5A4E",
  jarvisBubble: "#1F242C",
  border: "#2A2F37",
  on: "#FF5A4E",
  off: "#2FA866",
  warn: "#FFB38A",
  sky: "#9CD4FF",
};

export const light: Palette = {
  bg: "#F6F3EF",
  card: "#FFFFFF",
  text: "#16181D",
  sub: "#5E6470",
  accent: "#E5483D",
  onAccent: "#FFFFFF",
  userBubble: "#E5483D",
  jarvisBubble: "#FFFFFF",
  border: "#E6E0D9",
  on: "#E5483D",
  off: "#2F9E62",
  warn: "#B54708",
  sky: "#2F7FD0",
};

/** Fonts: Inter Tight for headings, Inter for text. Falls back to the system font until loaded. */
export const font = {
  display: "InterTight_800ExtraBold",
  heading: "InterTight_700Bold",
  body: "Inter_400Regular",
  medium: "Inter_500Medium",
  semibold: "Inter_600SemiBold",
};
