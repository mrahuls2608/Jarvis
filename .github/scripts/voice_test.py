"""Checks the offline speech model.

1. Vocabulary: every word in our phrase list must be known to the model. Vosk silently drops
   unknown words, which turns a phrase into something else, so this fails the job.
2. Commands: synthesised commands should come back exactly; chatter should not become a command.
3. Names: free-form recognition of a few contact names (what the offline name fallback sees).
"""
import json, os, subprocess, sys, tempfile, wave
from vosk import Model, KaldiRecognizer, SetLogLevel

model_dir = sys.argv[1]
grammar = json.load(open("app/src/main/res/raw/grammar.json"))

# --- 1. Vocabulary: capture Vosk's own warnings about missing words.
SetLogLevel(0)
log = tempfile.TemporaryFile(mode="w+b")
saved = os.dup(2)
os.dup2(log.fileno(), 2)
model = Model(model_dir)
KaldiRecognizer(model, 16000, json.dumps(grammar))
os.dup2(saved, 2)
log.seek(0)
text = log.read().decode("utf-8", "replace")
missing = sorted({l.split("'")[1] for l in text.splitlines() if "missing" in l.lower() and "'" in l})
SetLogLevel(-1)
print("phrases:", len(grammar), "missing words:", missing)


def audio(text, voice):
    subprocess.run(["espeak-ng", "-v", voice, "-s", "150", "-w", "/tmp/a.wav", text], check=True)
    subprocess.run(["sox", "/tmp/a.wav", "-r", "16000", "-c", "1", "-b", "16", "/tmp/b.wav"], check=True)
    return wave.open("/tmp/b.wav", "rb")


def recognise(text, voice, g):
    wf = audio(text, voice)
    rec = KaldiRecognizer(model, 16000, json.dumps(g)) if g else KaldiRecognizer(model, 16000)
    rec.SetWords(True)
    while True:
        d = wf.readframes(4000)
        if not d:
            break
        rec.AcceptWaveform(d)
    return json.loads(rec.FinalResult())


# --- 2. Commands and chatter.
must = ["from sim one", "sim one", "use sim two", "go with sim one", "how much time to reach",
        "how long to reach", "read my messages", "turn up the volume", "reduce volume", "go to sleep",
        "jarvis wake up", "what's the time", "what is the date", "next song", "play music", "stop music"]
chatter = ["I think we should get lunch after this", "the weather is really nice today", "baby I love you"]
ok = 0
for voice in ["en-us", "en-gb-x-rp"]:
    print("== voice", voice)
    for t in must + chatter:
        r = recognise(t, voice, grammar)
        got = r.get("text", "")
        good = got == t if t in must else got.replace("[unk]", "").strip() == ""
        ok += good
        print(("OK " if good else "-- ") + f"{t!r:40} -> {got!r}")
print("good:", ok, "of", 2 * len(must + chatter))

# --- 3. Names, free-form (no phrase list).
for name in ["amma", "rahul", "papa", "suresh", "priya"]:
    print(f"name {name!r:10} -> {recognise(name, 'en-us', None).get('text', '')!r}")

if missing:
    sys.exit("Words not in the model's vocabulary: " + ", ".join(missing))
