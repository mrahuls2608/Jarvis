import { useRef } from "react";
import Svg, { Circle, Defs, Ellipse, G, Path, RadialGradient, Stop, Text as SvgText } from "react-native-svg";
import type { EngineState } from "../../modules/jarvis-engine";
import { useClock } from "./useClock";

const INK = "#14182B";

/**
 * Jarvis's face: the same puffy cloud as the original Android app.
 * Green and asleep when off, red when on. Blinks and looks up while listening,
 * opens its mouth when it hears you, looks around while thinking, talks while speaking.
 */
export function CloudFace({ state, level, height = 250, width = 360 }: {
  state: EngineState; level: number; height?: number; width?: number;
}) {
  const t = useClock();
  const smooth = useRef(0);
  smooth.current += (Math.max(0, Math.min(1, level)) - smooth.current) * 0.3;
  const lv = smooth.current;
  const blinkRef = useRef({ next: 2.5, start: -10 });

  const w = width, h = height;
  const r = Math.min(w, h) * 0.24;
  const sleeping = state === "OFF" || state === "STANDBY";
  const on = !sleeping;
  const bob = Math.sin(t * 1.6) * r * 0.06;
  const squash = 1 + lv * 0.06 + (state === "SPEAKING" ? Math.abs(Math.sin(t * 7)) * 0.03 : 0);
  const cx = w / 2;
  const cy = h * 0.46 + bob;

  const tint = on ? "#FF8A8A" : "#9BF0B4";
  const halo = sleeping ? 0.35 : state === "SPEAKING" ? 0.75 + 0.2 * Math.sin(t * 6) : 0.6 + lv * 0.3;
  const body = on ? ["#FFE3E3", "#FF8F8F", "#E5484D"] : ["#E6FFEE", "#8EE6AA", "#34B465"];

  // Where the eyes look, and blinking every few seconds.
  const [lookX, lookY] =
    state === "THINKING" ? [Math.sin(t * 3) * r * 0.06, -r * 0.05]
    : state === "LISTENING" || state === "HEARING" ? [0, -r * 0.04]
    : [Math.sin(t * 0.4) * r * 0.02, 0];
  const b = blinkRef.current;
  if (t > b.next) { b.start = t; b.next = t + 2.5 + ((t * 7.3) % 2.5); }
  const bp = Math.max(0, Math.min(1, (t - b.start) / 0.16));
  const blink = bp < 1 ? 1 - Math.sin(bp * Math.PI) * 0.9 : 1;

  const ex = r * 0.3, ey = cy - r * 0.08 + lookY, ew = r * 0.13, eh = r * 0.22;
  const my = cy + r * 0.28;
  const sq = `translate(${cx} ${cy + r}) scale(${squash} ${2 - squash}) translate(${-cx} ${-(cy + r)})`;

  // An arc along the bottom of an ellipse (a smile or a closed eye).
  const smile = (x: number, y: number, rx: number, ry: number) => {
    const a1 = (20 * Math.PI) / 180, a2 = (160 * Math.PI) / 180;
    return `M ${x + rx * Math.cos(a1)} ${y + ry * Math.sin(a1)} A ${rx} ${ry} 0 0 1 ${x + rx * Math.cos(a2)} ${y + ry * Math.sin(a2)}`;
  };

  const lobes = Array.from({ length: 6 }, (_, i) => {
    const a = ((i * 60 - 90 + Math.sin(t * 0.8) * 3) * Math.PI) / 180;
    const wobble = 1 + 0.03 * Math.sin(t * 2.2 + i);
    return { x: cx + Math.cos(a) * r * 0.62, y: cy + Math.sin(a) * r * 0.62, rr: r * 0.58 * wobble };
  });

  let mouth: React.ReactNode;
  if (state === "SPEAKING") {
    const open = 0.25 + 0.75 * Math.abs(Math.sin(t * 9) * Math.cos(t * 3.3));
    const mw = r * 0.2, mh = r * 0.04 + r * 0.16 * open;
    mouth = (
      <G>
        <Ellipse cx={cx} cy={my + (mh - mh * 0.4) / 2} rx={mw} ry={(mh * 1.4) / 2} fill="#2A1F3D" />
        <Ellipse cx={cx} cy={my + mh * 0.625} rx={mw * 0.55} ry={mh * 0.325} fill="#FF8FA3" />
      </G>
    );
  } else if (state === "HEARING") {
    mouth = <Ellipse cx={cx} cy={my} rx={r * 0.08} ry={r * (0.06 + lv * 0.08)} fill="#2A1F3D" />;
  } else {
    const swd = sleeping ? r * 0.14 : r * 0.2;
    mouth = <Path d={smile(cx, my - r * 0.03, swd, r * 0.11)} stroke={INK} strokeWidth={r * 0.06} strokeLinecap="round" fill="none" />;
  }

  const zp = (t * 0.5) % 1;

  return (
    <Svg width={w} height={h} viewBox={`0 0 ${w} ${h}`}>
      <Defs>
        <RadialGradient id="halo" cx={cx} cy={cy} r={r * 2.3} gradientUnits="userSpaceOnUse">
          <Stop offset="0" stopColor={tint} stopOpacity={(halo * 200) / 255} />
          <Stop offset="1" stopColor={tint} stopOpacity={0} />
        </RadialGradient>
        <RadialGradient id="body" cx={cx - r * 0.35} cy={cy - r * 0.45} r={r * 2.1} gradientUnits="userSpaceOnUse">
          <Stop offset="0" stopColor={body[0]} />
          <Stop offset="0.55" stopColor={body[1]} />
          <Stop offset="1" stopColor={body[2]} />
        </RadialGradient>
        <RadialGradient id="shine" cx={cx - r * 0.55} cy={cy - r * 0.75} r={r * 0.55} gradientUnits="userSpaceOnUse">
          <Stop offset="0" stopColor="#FFFFFF" stopOpacity={0.8} />
          <Stop offset="1" stopColor="#FFFFFF" stopOpacity={0} />
        </RadialGradient>
        <RadialGradient id="shadow" cx={cx} cy={h * 0.46 + r * 1.55} r={r * 1.3} gradientUnits="userSpaceOnUse">
          <Stop offset="0" stopColor="#103A6B" stopOpacity={0.28} />
          <Stop offset="1" stopColor="#103A6B" stopOpacity={0} />
        </RadialGradient>
      </Defs>

      <Ellipse cx={cx} cy={h * 0.46 + r * 1.55} rx={r * (1.25 - (bob / r) * 0.8)} ry={r * 0.16} fill="url(#shadow)" />
      <Circle cx={cx} cy={cy} r={r * 2.3} fill="url(#halo)" />

      <G transform={sq}>
        <G fill="url(#body)">
          <Circle cx={cx} cy={cy} r={r} />
          {lobes.map((l, i) => <Circle key={i} cx={l.x} cy={l.y} r={l.rr} />)}
        </G>
        <Circle cx={cx - r * 0.55} cy={cy - r * 0.75} r={r * 0.55} fill="url(#shine)" />

        {sleeping
          ? [-1, 1].map((s) => (
              <Path key={s} d={smile(cx + s * ex, ey + eh * 0.05, ew * 1.2, eh * 0.45)} stroke={INK} strokeWidth={r * 0.06} strokeLinecap="round" fill="none" />
            ))
          : [-1, 1].map((s) => {
              const x = cx + s * ex + lookX;
              return (
                <G key={s}>
                  <Ellipse cx={x} cy={ey} rx={ew} ry={eh * blink} fill={INK} />
                  {blink > 0.6 ? <Circle cx={x - ew * 0.3} cy={ey - eh * 0.45 * blink} r={ew * 0.38} fill="#FFFFFF" /> : null}
                </G>
              );
            })}

        {[-1, 1].map((s) => (
          <Ellipse key={s} cx={cx + s * r * 0.55} cy={cy + r * 0.195} rx={r * 0.13} ry={r * 0.055} fill="#FF9EB5" fillOpacity={0.33} />
        ))}
        {mouth}
      </G>

      {sleeping ? (
        <G>
          <SvgText x={cx + r * 1.05 + zp * r * 0.3} y={cy - r * 0.9 - zp * r * 0.6} fontSize={r * 0.32} fontWeight="bold" fill="#FFFFFF" fillOpacity={(1 - zp) * 0.86}>z</SvgText>
          <SvgText x={cx + r * 0.9 + zp * r * 0.2} y={cy - r * 0.6 - zp * r * 0.4} fontSize={r * 0.22} fontWeight="bold" fill="#FFFFFF" fillOpacity={(1 - zp) * 0.86}>z</SvgText>
        </G>
      ) : null}
    </Svg>
  );
}
