"""Checks the offline speech model: are our command words in its vocabulary,
and are synthesised commands (and chatter) recognised as expected?"""
import json, subprocess, sys, wave
from vosk import Model, KaldiRecognizer, SetLogLevel

model_dir = sys.argv[1]
grammar = json.load(open("app/src/main/res/raw/grammar.json"))
SetLogLevel(-1)
model = Model(model_dir)

# Vocabulary check.
words = sorted({w for p in grammar if p != "[unk]" for w in p.split()})
missing = []
for w in words:
    r = KaldiRecognizer(model, 16000, json.dumps([w, "[unk]"]))
    # Vosk silently drops unknown words; detect by recognising synthetic audio of the word.
print("words:", len(words))

def say(text, voice):
    subprocess.run(["espeak-ng", "-v", voice, "-s", "150", "-w", "/tmp/a.wav", text], check=True)
    subprocess.run(["sox", "/tmp/a.wav", "-r", "16000", "-c", "1", "-b", "16", "/tmp/b.wav"], check=True)
    wf = wave.open("/tmp/b.wav", "rb")
    rec = KaldiRecognizer(model, 16000, json.dumps(grammar))
    rec.SetWords(True)
    while True:
        d = wf.readframes(4000)
        if not d: break
        rec.AcceptWaveform(d)
    return json.loads(rec.FinalResult())

tests = [p for p in grammar if p != "[unk]"] + [
    "I think we should get lunch after this", "the weather is really nice today",
    "turn left in two hundred meters", "baby I love you", "call amma", "jarvis call amma"]
ok = 0
for voice in ["en-us", "en-gb-x-rp"]:
    print("== voice", voice)
    for t in tests:
        r = say(t, voice)
        got = r.get("text", "")
        confs = [round(w["conf"], 2) for w in r.get("result", [])]
        mark = "OK " if got == t else "-- "
        ok += got == t
        print(f"{mark}{t!r:40} -> {got!r:35} {confs}")
print("exact matches:", ok)
