"""Render the X-60 interior sounds. Requires Python 3 and ffmpeg with libvorbis."""
import math
import random
import shutil
import struct
import subprocess
from pathlib import Path

DEST = Path(__file__).resolve().parents[1] / 'forge/src/main/resources/assets/immersiveastra/sounds/elevator'
RATE = 44100
TAU = 2*math.pi


def render(name, duration, synth):
    rng = random.Random(600)
    noise = 0.0
    buf = bytearray()
    for i in range(int(duration*RATE)):
        noise = .945 * noise + .055 * rng.uniform(-1, 1)
        sample = synth(i/RATE, noise)
        buf.extend(struct.pack('<h', round(30000*max(-1., min(1., sample)))))
    DEST.mkdir(exist_ok=True, parents=True)
    subprocess.run([shutil.which('ffmpeg') or 'ffmpeg', '-v', 'error', '-y', '-f', 's16le',
                    '-ar', str(RATE), '-ac', '1', '-i', 'pipe:0', '-c:a', 'libvorbis',
                    '-q:a', '5', str(DEST/(name+'.ogg'))], input=buf, check=True)


def motor(t, noise):
    # Four seconds contain whole cycles of the hum, speed ripple and passing support frames.
    pulse = (.5 + .5*math.cos(TAU*4*t))**6
    phase = .15*math.sin(TAU*.75*t)
    return (.15*math.sin(TAU*54*t) + .12*math.sin(TAU*108*t + phase)
            + .052*math.sin(TAU*219*t + phase) + .036*math.sin(TAU*436*t + phase)
            + .034*math.sin(TAU*441*t))*(.84 + .16*pulse) + noise*(.14 + .45*pulse)


def latch(t, noise):
    if t < 0:
        return 0.
    return (1-math.exp(-700*t)) * (math.exp(-20*t)*(.35*math.sin(TAU*84*t)
            + .18*math.sin(TAU*137*t)) + math.exp(-48*t)*(noise + .18*math.sin(TAU*980*t)))


def bell(t, f):
    if t < 0:
        return 0.
    return (1-math.exp(-145*t))*math.exp(-4.6*t)*(.34*math.sin(TAU*f*t) + .055*math.sin(TAU*f*2.01*t))


if __name__ == '__main__':
    render('traction', 4, motor)
    render('lock', .75, lambda t,n: latch(t,n) + .72*latch(t-.16,n))
    render('arrival', 1.9, lambda t,n: .55*latch(t,n) + bell(t-.1,659.25) + bell(t-.34,987.77))
