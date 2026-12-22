import { StyleSheet } from "react-native";
import Svg, { Defs, LinearGradient, Rect, Stop } from "react-native-svg";

/** The sky behind everything, as in the original app (night sky in dark mode). */
export function Sky({ dark, deep }: { dark: boolean; deep?: boolean }) {
  const [a, b, c] = dark ? ["#0B2545", "#0D1B33", "#070D18"] : deep ? ["#1B8FEA", "#2F7BE6", "#2E5FD0"] : ["#1E9BF0", "#7FCBFF", "#F3F9FF"];
  return (
    <Svg style={StyleSheet.absoluteFill} width="100%" height="100%" preserveAspectRatio="none">
      <Defs>
        <LinearGradient id="sky" x1="0" y1="0" x2="0" y2="1">
          <Stop offset="0" stopColor={a} />
          <Stop offset="0.42" stopColor={b} />
          <Stop offset="1" stopColor={c} />
        </LinearGradient>
      </Defs>
      <Rect x="0" y="0" width="100%" height="100%" fill="url(#sky)" />
    </Svg>
  );
}
