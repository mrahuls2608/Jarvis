import Anthropic from "@anthropic-ai/sdk";
import { initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { defineSecret, defineString } from "firebase-functions/params";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { logger } from "firebase-functions/v2";
import { InputError, answer, parseInput } from "./ask.js";

initializeApp();

/** Stored in Google Secret Manager, never in the app. */
const anthropicKey = defineSecret("ANTHROPIC_API_KEY");

/**
 * Who may use AI answers: comma-separated Google emails (set in backend/functions/.env as
 * ALLOWED_EMAILS=you@gmail.com). Empty = anyone who signs in to your Firebase project.
 */
const allowedEmails = defineString("ALLOWED_EMAILS", { default: "" });

/** Questions per person per day: keeps a runaway loop from running up the bill. */
const DAILY_LIMIT = 300;

/**
 * "Jarvis, <question>" when no command matches. Needs a signed-in user.
 * Nothing is stored: not the question, not the answer. Only a daily count per user.
 */
export const ask = onCall(
  { secrets: [anthropicKey], region: "asia-south1", timeoutSeconds: 60, memory: "256MiB", maxInstances: 5 },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) throw new HttpsError("unauthenticated", "Sign in to use AI answers.");
    const allow = allowedEmails.value().split(",").map((e) => e.trim().toLowerCase()).filter(Boolean);
    const email = (request.auth?.token.email ?? "").toLowerCase();
    if (allow.length && (!request.auth?.token.email_verified || !allow.includes(email))) {
      throw new HttpsError("permission-denied", "AI answers are turned off for this account.");
    }

    let input;
    try {
      input = parseInput(request.data);
    } catch (e) {
      if (e instanceof InputError) throw new HttpsError("invalid-argument", e.message);
      throw e;
    }

    const day = new Date().toISOString().slice(0, 10);
    const counter = getFirestore().doc(`usage/${uid}/days/${day}`);
    const used = await getFirestore().runTransaction(async (tx) => {
      const snap = await tx.get(counter);
      const n = (snap.get("questions") as number | undefined) ?? 0;
      if (n < DAILY_LIMIT) tx.set(counter, { questions: FieldValue.increment(1) }, { merge: true });
      return n;
    });
    if (used >= DAILY_LIMIT) throw new HttpsError("resource-exhausted", "That's the limit of AI answers for today.");

    const client = new Anthropic({ apiKey: anthropicKey.value(), timeout: 45_000, maxRetries: 1 });
    try {
      return { answer: await answer(client, input) };
    } catch (e) {
      if (e instanceof Anthropic.RateLimitError) {
        throw new HttpsError("resource-exhausted", "The AI is busy. Try again in a minute.");
      } else if (e instanceof Anthropic.AuthenticationError) {
        logger.error("Anthropic key rejected; check the ANTHROPIC_API_KEY secret.");
        throw new HttpsError("failed-precondition", "AI answers aren't set up yet.");
      } else if (e instanceof Anthropic.APIError) {
        logger.error("Anthropic API error", { status: e.status });
        throw new HttpsError("unavailable", "The AI didn't answer. Try again.");
      }
      logger.error("ask failed", { error: String(e) });
      throw new HttpsError("internal", "Something went wrong.");
    }
  },
);
