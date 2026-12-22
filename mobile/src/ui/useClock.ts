import { useEffect, useRef, useState } from "react";

/** Seconds since mount, updated about 30 times a second (drives the face and wave animations). */
export function useClock(): number {
  const [t, setT] = useState(0);
  const start = useRef(Date.now());
  useEffect(() => {
    let raf = 0;
    let last = 0;
    const loop = () => {
      const now = Date.now();
      if (now - last > 33) {
        last = now;
        setT((now - start.current) / 1000);
      }
      raf = requestAnimationFrame(loop);
    };
    raf = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(raf);
  }, []);
  return t;
}
