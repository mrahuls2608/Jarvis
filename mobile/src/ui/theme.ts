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
}

export const light: Palette = {
  bg: "#EAF3FF",
  card: "#FFFFFF",
  text: "#0F1B2D",
  sub: "#5B6B80",
  accent: "#3366FF",
  onAccent: "#FFFFFF",
  userBubble: "#3366FF",
  jarvisBubble: "#FFFFFF",
  border: "#D6E2F2",
  on: "#E5484D",
  off: "#30A46C",
  warn: "#B54708",
};

export const dark: Palette = {
  bg: "#0B1220",
  card: "#131C2E",
  text: "#E8EEF8",
  sub: "#93A3B8",
  accent: "#5B8CFF",
  onAccent: "#FFFFFF",
  userBubble: "#3D6BFF",
  jarvisBubble: "#1A2540",
  border: "#24314A",
  on: "#FF6369",
  off: "#3DD68C",
  warn: "#F5A524",
};
