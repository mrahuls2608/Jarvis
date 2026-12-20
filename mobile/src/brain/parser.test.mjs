// Run: node --experimental-strip-types --test src/brain/parser.test.mjs  (Node 22.18+ strips types itself)
import { test } from "node:test";
import assert from "node:assert/strict";
const p = await import("./parser.ts");

const t = (s) => p.parse(s)?.type ?? null;

test("music and volume", () => {
  assert.equal(t("next song"), "NextSong");
  assert.equal(t("can you play music now"), "Play");
  assert.equal(t("stop music"), "Pause");
  assert.equal(t("turn up the volume"), "VolumeUp");
  assert.equal(t("reduce the volume"), "VolumeDown");
  assert.deepEqual(p.parse("volume 50"), { type: "SetVolume", percent: 50 });
});

test("calls keep the name and SIM", () => {
  assert.deepEqual(p.parse("call amma"), { type: "Call", target: "amma", sim: null });
  assert.deepEqual(p.parse("calls amma on sim 2"), { type: "Call", target: "amma", sim: 2 });
  assert.deepEqual(p.parse("Jarvis please call Rahul"), { type: "Call", target: "rahul", sim: null });
  assert.equal(t("I'll call you back later"), null);
  assert.equal(p.simAnswer("go with SIM1"), 1);
  assert.equal(p.simAnswer("from sim one"), 1);
  assert.equal(p.simAnswer("the second one"), 2);
  assert.equal(p.nameFrom("calls amma please"), "amma");
});

test("time, date, calendar, navigation", () => {
  assert.equal(t("what time is it now"), "Time");
  assert.equal(t("which day is today"), "Date");
  assert.equal(t("how much time to reach"), "Eta");
  assert.deepEqual(p.parse("any meetings tomorrow"), { type: "Agenda", day: 1 });
  assert.deepEqual(p.parse("take me to phoenix mall"), { type: "Navigate", place: "phoenix mall" });
  assert.deepEqual(p.parse("navigate home"), { type: "Navigate", place: "home" });
  assert.equal(t("directions"), "NextTurn");
});

test("sleep, wake and wake word", () => {
  assert.equal(t("sleep"), "Standby");
  assert.equal(t("stop at the petrol pump"), null);
  assert.deepEqual(p.parse("change the wake up keyword to friday"), { type: "SetWakeWord", phrase: "friday" });
  p.setWakeWord("friday");
  assert.equal(p.wakesUp("friday"), true);
  assert.equal(p.isAddressed("friday what's the weather"), true);
  assert.equal(p.isAddressed("what's the weather"), false);
  p.setWakeWord("jarvis");
});
