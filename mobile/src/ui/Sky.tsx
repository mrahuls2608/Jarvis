import { StyleSheet } from "react-native";
import Svg, { Defs, LinearGradient, RadialGradient, Rect, Stop } from "react-native-svg";

/** The background behind everything: near-black with a red glow from the top, like tail lights at dusk.
 *  Light mode keeps the dark glow at the top (header text stays white) and fades to warm off-white. */
export function Sky({ dark, deep }: { dark: boolean; deep?: boolean }) {
  const night = dark || deep;
  // Light mode: a dark band behind the cloud and road (white header text stays readable), then warm off-white behind the chat.
  const stops: [number, string][] = night
    ? [[0, "#151116"], [0.42, "#0E1014"], [1, "#0B0D10"]]
    : [[0, "#151116"], [0.36, "#1C181B"], [0.5, "#EFE9E3"], [1, "#F6F3EF"]];
  return (
    <Svg style={StyleSheet.absoluteFill} width="100%" height="100%" preserveAspectRatio="none">
      <Defs>
        <LinearGradient id="sky" x1="0" y1="0" x2="0" y2="1">
          {stops.map(([o, col]) => <Stop key={o} offset={String(o)} stopColor={col} />)}
        </LinearGradient>
        <RadialGradient id="glow" cx="50%" cy="0%" rx="80%" ry="45%">
          <Stop offset="0" stopColor="#FF5A4E" stopOpacity={0.32} />
          <Stop offset="1" stopColor="#FF5A4E" stopOpacity={0} />
        </RadialGradient>
      </Defs>
      <Rect x="0" y="0" width="100%" height="100%" fill="url(#sky)" />
      <Rect x="0" y="0" width="100%" height="100%" fill="url(#glow)" />
    </Svg>
  );
}
