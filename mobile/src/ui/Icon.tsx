import Svg, { Circle, Line, Path, Polygon, Polyline, Rect } from "react-native-svg";

export type IconName =
  | "clock" | "phone" | "music" | "navigation" | "calendar" | "shield" | "mic" | "sliders" | "home"
  | "help" | "send" | "back" | "volume" | "user" | "wifiOff" | "play" | "stop" | "sparkles";

/** Line icons (Feather-style, 24×24 grid). */
export function Icon({ name, size = 20, color = "#FFFFFF", width = 2 }: { name: IconName; size?: number; color?: string; width?: number }) {
  const p = { stroke: color, strokeWidth: width, strokeLinecap: "round" as const, strokeLinejoin: "round" as const, fill: "none" };
  const parts: Record<IconName, React.ReactNode> = {
    clock: <><Circle cx={12} cy={12} r={10} {...p} /><Polyline points="12 6 12 12 16 14" {...p} /></>,
    phone: <Path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z" {...p} />,
    music: <><Path d="M9 18V5l12-2v13" {...p} /><Circle cx={6} cy={18} r={3} {...p} /><Circle cx={18} cy={16} r={3} {...p} /></>,
    navigation: <Polygon points="3 11 22 2 13 21 11 13 3 11" {...p} />,
    calendar: <><Rect x={3} y={4} width={18} height={18} rx={2} {...p} /><Line x1={16} y1={2} x2={16} y2={6} {...p} /><Line x1={8} y1={2} x2={8} y2={6} {...p} /><Line x1={3} y1={10} x2={21} y2={10} {...p} /></>,
    shield: <Path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" {...p} />,
    mic: <><Path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z" {...p} /><Path d="M19 10v2a7 7 0 0 1-14 0v-2" {...p} /><Line x1={12} y1={19} x2={12} y2={23} {...p} /><Line x1={8} y1={23} x2={16} y2={23} {...p} /></>,
    sliders: <>{[[4, 21, 4, 14], [4, 10, 4, 3], [12, 21, 12, 12], [12, 8, 12, 3], [20, 21, 20, 16], [20, 12, 20, 3], [1, 14, 7, 14], [9, 8, 15, 8], [17, 16, 23, 16]].map(([a, b, c, d], i) => <Line key={i} x1={a} y1={b} x2={c} y2={d} {...p} />)}</>,
    home: <><Path d="M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z" {...p} /><Polyline points="9 22 9 12 15 12 15 22" {...p} /></>,
    help: <><Circle cx={12} cy={12} r={10} {...p} /><Path d="M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3" {...p} /><Line x1={12} y1={17} x2={12.01} y2={17} {...p} /></>,
    send: <><Line x1={12} y1={19} x2={12} y2={5} {...p} /><Polyline points="5 12 12 5 19 12" {...p} /></>,
    back: <Polyline points="15 18 9 12 15 6" {...p} />,
    volume: <><Polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5" {...p} /><Path d="M19.07 4.93a10 10 0 0 1 0 14.14M15.54 8.46a5 5 0 0 1 0 7.07" {...p} /></>,
    user: <><Path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" {...p} /><Circle cx={12} cy={7} r={4} {...p} /></>,
    wifiOff: <><Line x1={1} y1={1} x2={23} y2={23} {...p} /><Path d="M16.72 11.06A10.94 10.94 0 0 1 19 12.55M5 12.55a10.94 10.94 0 0 1 5.17-2.39M10.71 5.05A16 16 0 0 1 22.58 9M1.42 9a15.91 15.91 0 0 1 4.7-2.88M8.53 16.11a6 6 0 0 1 6.95 0" {...p} /><Line x1={12} y1={20} x2={12.01} y2={20} {...p} /></>,
    play: <Polygon points="6 4 20 12 6 20 6 4" {...p} fill={color} />,
    stop: <Rect x={5} y={5} width={14} height={14} rx={2} {...p} fill={color} />,
    sparkles: <Path d="M12 3l1.8 4.7L18.5 9.5l-4.7 1.8L12 16l-1.8-4.7L5.5 9.5l4.7-1.8z M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z" {...p} />,
  };
  return <Svg width={size} height={size} viewBox="0 0 24 24">{parts[name]}</Svg>;
}
