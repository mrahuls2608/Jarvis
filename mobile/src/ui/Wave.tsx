import { useRef } from "react";
import Svg, { Line } from "react-native-svg";
import type { EngineState } from "../../modules/jarvis-engine";
import { useClock } from "./useClock";

const BARS = 29;

/**
 * The live sound wave under the cloud, as in the original app: bars jump with your voice
 * while Jarvis listens, ripple while it speaks, and lie flat when it is off.
 */
export function Wave({ state, level, width = 220, height = 44 }: {
  state: EngineState; level: number; width?: number; height?: number;
}) {
  const t = useClock();
  const s = useRef({ level: 0, history: new Array<number>(BARS).fill(0), lastT: 0 });
  const st = s.current;
  if (t !== st.lastT) {
    st.lastT = t;
    st.level += (Math.max(0, Math.min(1, level)) - st.level) * 0.35;
    const mid = Math.floor(BARS / 2);
    for (let i = 0; i < mid; i++) st.history[i] = st.history[i + 1];
    for (let i = BARS - 1; i > mid; i--) st.history[i] = st.history[i - 1];
    st.history[mid] = st.level;
  }

  const gap = width / (BARS + 1);
  const stroke = gap * 0.55;
  const mid = height / 2;
  const listening = state === "LISTENING" || state === "HEARING";
  const speaking = state === "SPEAKING";
  const color = listening ? "#FF5A4E" : speaking ? "#9CD4FF" : state === "THINKING" ? "#FFB38A" : "rgba(255,255,255,0.33)";

  return (
    <Svg width={width} height={height}>
      {st.history.map((hv, i) => {
        const x = gap * (i + 1);
        const edge = 1 - (Math.abs(i - BARS / 2) / (BARS / 2)) * 0.6;
        const amp = listening ? 0.08 + hv * 0.92 + 0.04 * Math.sin(t * 6 + i * 0.7)
          : speaking ? (0.25 + 0.35 * Math.abs(Math.sin(t * 9 + i * 0.55))) * edge
          : state === "THINKING" ? 0.12 + 0.1 * Math.abs(Math.sin(t * 5 + i * 0.4))
          : 0.04;
        const half = Math.max(stroke / 2, amp * edge * (height / 2 - stroke));
        return <Line key={i} x1={x} y1={mid - half} x2={x} y2={mid + half} stroke={color} strokeWidth={stroke} strokeLinecap="round" />;
      })}
    </Svg>
  );
}
