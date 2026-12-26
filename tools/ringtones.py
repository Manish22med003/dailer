"""Makes Git Dailer's own ringtones. Every sound is computed here from plain maths (no samples, nothing
borrowed), so the tones belong to the app. Run: python3 tools/ringtones.py  (needs numpy and ffmpeg)."""
import os, subprocess, sys, wave
import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "core", "ui", "src", "main", "res", "raw")

def hz(m): return 440.0 * 2 ** ((m - 69) / 12)
def env(n, a, d): 
    t = np.arange(n) / SR
    return np.minimum(1, t / max(a, 1e-4)) * np.exp(-t / d)

def marimba(f, dur=1.2):
    n = int(dur * SR); t = np.arange(n) / SR
    return (np.sin(2*np.pi*f*t) * env(n, .002, .28) + .35*np.sin(2*np.pi*4*f*t) * env(n, .001, .06) + .1*np.sin(2*np.pi*10*f*t) * env(n, .001, .02))

def bell(f, dur=2.6):
    n = int(dur * SR); t = np.arange(n) / SR
    out = np.zeros(n)
    for ratio, amp, dec in ((1, 1, .9), (2.0, .5, .7), (2.76, .35, .5), (5.4, .2, .25), (8.93, .1, .12)):
        out += amp * np.sin(2*np.pi*f*ratio*t) * env(n, .002, dec)
    return out

def epiano(f, dur=1.8):
    n = int(dur * SR); t = np.arange(n) / SR
    idx = 2.2 * np.exp(-t / .25) + .3
    return np.sin(2*np.pi*f*t + idx*np.sin(2*np.pi*f*t)) * env(n, .003, .6)

def pluck(f, dur=1.6):
    n = int(dur * SR); p = max(2, int(SR / f))
    rng = np.random.default_rng(int(f)); buf = rng.uniform(-1, 1, p); out = np.empty(n)
    for i in range(n):
        out[i] = buf[i % p]; buf[i % p] = .996 * .5 * (buf[i % p] + buf[(i + 1) % p])
    return out * env(n, .001, .9)

def pad(f, dur=2.5):
    n = int(dur * SR); t = np.arange(n) / SR
    e = np.minimum(1, t / .35) * np.minimum(1, (dur - t) / .6)
    return sum(np.sin(2*np.pi*f*d*t) for d in (.997, 1, 1.003)) / 3 * e + .2*np.sin(2*np.pi*2*f*t) * e

def glass(f, dur=2.0):
    n = int(dur * SR); t = np.arange(n) / SR
    return (np.sin(2*np.pi*f*t) + .4*np.sin(2*np.pi*3.01*f*t) * np.exp(-t/.15)) * env(n, .004, .7)

INS = dict(marimba=marimba, bell=bell, epiano=epiano, pluck=pluck, pad=pad, glass=glass)

def render(bpm, length_beats, tracks):
    """tracks: (instrument, gain, [(beat, midi), ...]). Returns stereo float array with a soft echo."""
    beat = 60 / bpm; total = int((length_beats * beat + 2.5) * SR); mix = np.zeros(total)
    for name, gain, notes in tracks:
        for b, m in notes:
            s = INS[name](hz(m)); i = int(b * beat * SR); e = min(total, i + len(s)); mix[i:e] += gain * s[:e - i]
    d = int(beat * .75 * SR); left = mix.copy(); right = mix.copy()
    left[d:] += .28 * mix[:-d]; right[2*d:] += .22 * mix[:-2*d]; left[3*d:] += .1 * mix[:-3*d]
    st = np.stack([left, right], 1); st = np.tanh(st / np.abs(st).max() * 1.4); st /= np.abs(st).max() / .89
    fade = int(.4 * SR); st[-fade:] *= np.linspace(1, 0, fade)[:, None]
    return st

def seq(notes, step=.5, start=0): return [(start + i * step, m) for i, m in enumerate(notes) if m]
def twice(notes, gap): return notes + [(b + gap, m) for b, m in notes]

TONES = {
 "tone_sunrise": (104, 16, [("marimba", .9, twice(seq([64,67,71,72,71,67,64,0, 62,66,69,71,69,66,62,0]), 8)[:32]), ("pad", .35, [(0,52),(4,50),(8,52),(12,50)])]),
 "tone_dewdrop": (96, 16, [("glass", .8, twice(seq([76,0,79,83,0,81,79,0], .5), 4) + seq([74,0,78,81,0,79,78,0], .5, 8) + seq([76,79,83,88], 1, 12))]),
 "tone_lantern": (88, 16, [("epiano", .8, seq([57,64,69,72, 55,62,67,71, 53,60,65,69, 55,62,67,74], 1)), ("epiano", .5, seq([76,0,0,74,0,0,72,0,0,71,0,0,72,0,74,0], 1))]),
 "tone_monsoon": (112, 16, [("pluck", .9, twice(seq([62,65,69,70,69,65,62,0,60,65,67,69,67,65,60,0], .5), 8)[:32]), ("pad", .3, [(0,50),(8,48)])]),
 "tone_pebble": (120, 16, [("marimba", .9, twice(seq([72,0,72,79,0,76,0,74, 72,0,69,0,71,72,0,0], .5), 8)), ("marimba", .5, seq([48,0,55,0,53,0,55,0]*2, 1))]),
 "tone_aurora": (80, 16, [("bell", .7, seq([69,76,81,0,74,78,81,0, 66,73,78,0,71,76,80,0], 1)), ("pad", .4, [(0,57),(4,50),(8,54),(12,52)])]),
 "tone_velvet": (92, 16, [("epiano", .85, seq([60,63,67,70,72,70,67,63, 58,62,65,69,70,69,65,62], .5) + seq([56,60,63,67,68,67,63,60, 58,62,65,68,70,74,77,0], .5, 8))]),
 "tone_kite": (126, 16, [("pluck", .85, twice(seq([67,71,74,79,74,71,76,0, 69,72,76,81,76,72,74,0], .5), 8)), ("glass", .4, [(3.5,91),(7.5,93),(11.5,91),(15.5,95)])]),
 "tone_chime": (72, 12, [("bell", .8, [(0,79),(1,76),(2,72),(3,67),(4.5,74),(5.5,79),(6.5,76),(7.5,72),(9,84)])]),
 "tone_pulse": (128, 16, [("glass", .8, twice([(0,69),(.5,69),(1.5,72),(2,76),(3,74),(4,69),(4.5,69),(5.5,72),(6,79),(7,76)], 8)), ("marimba", .6, seq([45,0,45,0,48,0,43,0]*2, 1))]),
}

for name, (bpm, beats, tracks) in TONES.items():
    pcm = (render(bpm, beats, tracks) * 32767).astype("<i2")
    wav = f"/tmp/{name}.wav"
    with wave.open(wav, "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4", os.path.join(OUT, name + ".ogg")], check=True)
    os.remove(wav); print(name, round(len(pcm) / SR, 1), "s")
