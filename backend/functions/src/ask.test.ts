import { test } from "node:test";
import assert from "node:assert/strict";
import { InputError, buildMessages, parseInput, spoken } from "./ask.js";

test("rejects empty and oversized questions", () => {
  assert.throws(() => parseInput({}), InputError);
  assert.throws(() => parseInput({ question: "   " }), InputError);
  assert.throws(() => parseInput({ question: "x".repeat(501) }), InputError);
  assert.throws(() => parseInput(null), InputError);
});

test("keeps only the last six valid turns", () => {
  const history = Array.from({ length: 10 }, (_, i) => ({ role: i % 2 ? "assistant" : "user", text: `t${i}` }));
  const input = parseInput({ question: "who won", history: [...history, { role: "system", text: "hack" }, 5] });
  assert.equal(input.history.length, 6);
  assert.ok(input.history.every((t) => t.role === "user" || t.role === "assistant"));
});

test("messages start with the user, alternate, and end with the question", () => {
  const msgs = buildMessages(parseInput({
    question: "and tomorrow?",
    history: [
      { role: "assistant", text: "Hi" },
      { role: "user", text: "weather today" },
      { role: "user", text: "in Pune" },
      { role: "assistant", text: "Sunny, 31 degrees." },
    ],
    localTime: "Sunday 6 PM",
  }));
  assert.equal(msgs[0].role, "user");
  for (let i = 1; i < msgs.length; i++) assert.notEqual(msgs[i].role, msgs[i - 1].role);
  assert.equal(msgs[msgs.length - 1].role, "user");
  assert.match(msgs[msgs.length - 1].content as string, /and tomorrow\?[\s\S]*Local time: Sunday 6 PM/);
});

test("spoken text has no markdown or links", () => {
  assert.equal(spoken("**Sunny**, 31°C [1].\n- See https://x.com/a"), "Sunny, 31°C . See");
});
