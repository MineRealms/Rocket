"""Build mono Ogg Vorbis rocket audio from NASA STS-131 audio and original synthesis."""

import json
import math
import random
import struct
import subprocess
import tempfile
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FFMPEG = Path("H:/MinecraftMods/tools/ffmpeg-9.0.2-full_build/bin/ffmpeg.exe")
FFPROBE = FFMPEG.with_name("ffprobe.exe")
SOURCE = ROOT / ".local-cache/audio-sources/nasa-sts131-launch-original.mp3"
OUTPUT = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/sounds/rocket"
SAMPLE_RATE = 44100
CROSSFADE = 0.2


def run(args):
    return subprocess.run(args, capture_output=True, text=True, check=True)


def with_suffix(graph, suffix):
    return graph.replace("[out]", f"{suffix}[out]")


def decode_pcm(source, graph):
    result = subprocess.run([str(FFMPEG), "-hide_banner", "-loglevel", "error", "-i", str(source),
                             "-filter_complex", graph, "-map", "[out]", "-f", "s16le",
                             "-acodec", "pcm_s16le", "-"], capture_output=True, check=True)
    return struct.unpack(f"<{len(result.stdout) // 2}h", result.stdout)


def pcm_peak_db(samples):
    peak = max((abs(value) for value in samples), default=0)
    return 20.0 * math.log10(peak / 32768.0) if peak else -math.inf


def measure_peak(source, graph):
    samples = decode_pcm(source, with_suffix(graph, ",volume=0dB"))
    return pcm_peak_db(samples)


def encode(source, graph, gain, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    run([str(FFMPEG), "-hide_banner", "-loglevel", "error", "-y", "-i", str(source),
         "-filter_complex", with_suffix(graph, f",volume={gain:.2f}dB"),
         "-map", "[out]", "-c:a", "libvorbis", "-q:a", "4", str(target)])


def ignition_graph():
    return (
        "[0:a]atrim=start=0:end=3,asetpts=PTS-STARTPTS,"
        f"aformat=sample_rates={SAMPLE_RATE}:channel_layouts=mono,"
        "afade=t=in:st=0:d=0.04,afade=t=out:st=2.8:d=0.2[out]"
    )


def loop_graph(lowpass=False):
    start, end = 6.0, 14.0
    body_end = end - CROSSFADE
    head_end = start + CROSSFADE
    graph = (
        "[0:a]asplit=3[body][tail][head];"
        f"[body]atrim=start={head_end}:end={body_end},asetpts=PTS-STARTPTS[body_trim];"
        f"[tail]atrim=start={body_end}:end={end},asetpts=PTS-STARTPTS[tail_trim];"
        f"[head]atrim=start={start}:end={head_end},asetpts=PTS-STARTPTS[head_trim];"
        f"[tail_trim][head_trim]acrossfade=d={CROSSFADE}:c1=tri:c2=tri[seam];"
        "[body_trim][seam]concat=n=2:v=0:a=1[mixed];"
        f"[mixed]aformat=sample_rates={SAMPLE_RATE}:channel_layouts=mono"
    )
    if lowpass:
        graph += ",lowpass=f=600"
    return graph + "[out]"


def write_wav(path, samples, target_db):
    peak = max(abs(value) for value in samples)
    scale = 10 ** (target_db / 20) / peak
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(SAMPLE_RATE)
        handle.writeframes(b"".join(
            struct.pack("<h", max(-32767, min(32767, round(value * scale * 32767))))
            for value in samples
        ))


def damped_metal(seed, partials, decay, click_decay, click_level, duration):
    rng = random.Random(seed)
    count = round(duration * SAMPLE_RATE)
    samples = []
    for index in range(count):
        time = index / SAMPLE_RATE
        attack = min(1.0, time / 0.0012)
        tail = min(1.0, (duration - time) / 0.04)
        value = 0.0
        for frequency, amplitude in partials:
            value += (amplitude * math.sin(math.tau * frequency * time + frequency * 0.0004)
                      * math.exp(-time / decay))
        value += click_level * rng.uniform(-1.0, 1.0) * math.exp(-time / click_decay)
        samples.append(value * attack * tail)
    return samples


def separation_samples():
    partials = ((313.0, 1.0), (469.0, 0.62), (727.0, 0.38),
                (1193.0, 0.24), (1681.0, 0.13))
    return damped_metal(131, partials, 0.09, 0.004, 0.22, 0.5)


def rcs_samples():
    rng = random.Random(707)
    duration = 0.2
    alpha = 1.0 - math.exp(-math.tau * 900 / SAMPLE_RATE)
    filtered = 0.0
    samples = []
    for index in range(round(duration * SAMPLE_RATE)):
        time = index / SAMPLE_RATE
        filtered += alpha * (rng.uniform(-1.0, 1.0) - filtered)
        puff = filtered * math.exp(-time / 0.045)
        click = rng.uniform(-1.0, 1.0) * math.exp(-time / 0.0016)
        valve = 0.25 * math.sin(math.tau * 1750 * time) * math.exp(-time / 0.006)
        tail = min(1.0, (duration - time) / 0.02)
        samples.append((0.85 * puff + 0.7 * click + valve) * tail)
    return samples


SYNTH_GRAPH = f"[0:a]aformat=sample_rates={SAMPLE_RATE}:channel_layouts=mono[out]"
IDENTITY_GRAPH = "[0:a]anull[out]"


def verify(target, duration, ceiling):
    result = run([str(FFPROBE), "-v", "error", "-count_frames",
                  "-show_entries", "stream=codec_name,channels,sample_rate,nb_read_frames:"
                  "format=duration", "-of", "json", str(target)])
    if result.stderr.strip():
        raise RuntimeError(f"decode errors for {target.name}: {result.stderr.strip()}")
    info = json.loads(result.stdout)
    stream = info["streams"][0]
    if stream["codec_name"] != "vorbis" or stream["channels"] != 1:
        raise RuntimeError(f"{target.name} is not mono Vorbis")
    if int(stream["sample_rate"]) != SAMPLE_RATE:
        raise RuntimeError(f"{target.name} sample rate is not {SAMPLE_RATE}")
    if int(stream.get("nb_read_frames", 0)) <= 0:
        raise RuntimeError(f"{target.name} decoded no frames")
    actual_duration = float(info["format"]["duration"])
    if abs(actual_duration - duration) > 0.12:
        raise RuntimeError(f"{target.name} duration {actual_duration:.3f}s, expected {duration}s")
    decoded_peak = pcm_peak_db(decode_pcm(target, IDENTITY_GRAPH))
    if decoded_peak > ceiling:
        raise RuntimeError(f"{target.name} decoded peak {decoded_peak:.1f} dBFS exceeds {ceiling}")
    print(f"Verified {target.name}: {actual_duration:.3f}s, {decoded_peak:.1f} dBFS, <= {ceiling} dBFS")


def build_derived(name, graph, target_db, duration, ceiling):
    peak = measure_peak(SOURCE, graph)
    gain = max(-30.0, min(30.0, target_db - peak))
    target = OUTPUT / name
    encode(SOURCE, graph, gain, target)
    verify(target, duration, ceiling)


def build_synth(name, samples, target_db, duration, ceiling):
    with tempfile.TemporaryDirectory() as directory:
        source = Path(directory) / f"{name}.wav"
        write_wav(source, samples, target_db)
        encode(source, SYNTH_GRAPH, 0.0, OUTPUT / name)
    verify(OUTPUT / name, duration, ceiling)


def build():
    if not SOURCE.is_file():
        raise FileNotFoundError(f"missing source: {SOURCE}")
    for ffmpeg in (FFMPEG, FFPROBE):
        if not ffmpeg.is_file():
            raise FileNotFoundError(f"missing tool: {ffmpeg}")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    build_derived("ignition.ogg", ignition_graph(), -6.5, 3.0, -6.0)
    loop_duration = 8.0 - CROSSFADE
    build_derived("burn.ogg", loop_graph(), -6.5, loop_duration, -6.0)
    build_derived("cabin.ogg", loop_graph(lowpass=True), -11.0, loop_duration, -10.0)
    build_synth("separation.ogg", separation_samples(), -10.5, 0.5, -10.0)
    build_synth("rcs.ogg", rcs_samples(), -12.5, 0.2, -12.0)


if __name__ == "__main__":
    build()
