"""Record a chapter's text as an MP3 with the Piper neural voice.

Usage: python make_audio.py <chapter_url> <piper_model.onnx> <out_dir> [orig|adapt]

Writes <out_dir>/<chapter>-<part>.mp3 and a .json with each paragraph's start and end
time in seconds, so the app can highlight the paragraph being heard.
"""
import json
import os
import subprocess
import sys
import tempfile
import urllib.request
import wave

from bs4 import BeautifulSoup

SILENCE = 0.6  # seconds between paragraphs


def paragraphs(url, part):
    req = urllib.request.Request(url, headers={"User-Agent": "AdaptedClassicsAudio/1.0"})
    html = urllib.request.urlopen(req, timeout=30).read().decode("utf-8")
    soup = BeautifulSoup(html, "html.parser")
    out = []
    for pair in soup.select(".parallel .pair"):
        p = pair.select_one("." + part)
        if p is None:
            out.append("")
            continue
        for tip in p.select(".tip"):
            tip.decompose()
        out.append(" ".join(p.get_text().split()))
    return out


def main():
    url, model, out_dir = sys.argv[1:4]
    part = sys.argv[4] if len(sys.argv) > 4 else "adapt"
    name = os.path.splitext(os.path.basename(url))[0] + "-" + part
    os.makedirs(out_dir, exist_ok=True)
    texts = paragraphs(url, part)

    tmp = tempfile.mkdtemp()
    wavs, timings, t = [], [], 0.0
    rate = None
    for i, text in enumerate(texts):
        if not text:
            timings.append(None)
            continue
        path = os.path.join(tmp, f"{i:04d}.wav")
        subprocess.run(
            ["piper", "--model", model, "--output_file", path, "--length_scale", "1.08",
             "--sentence_silence", "0.35"],
            input=text.encode("utf-8"), check=True, capture_output=True,
        )
        with wave.open(path) as w:
            rate = w.getframerate()
            dur = w.getnframes() / rate
        timings.append({"start": round(t, 2), "end": round(t + dur, 2)})
        wavs.append(path)
        t += dur + SILENCE

    # Join with silence between paragraphs, then encode as compact mono MP3.
    silence = os.path.join(tmp, "silence.wav")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i",
                    f"anullsrc=r={rate}:cl=mono", "-t", str(SILENCE), silence], check=True)
    listing = os.path.join(tmp, "list.txt")
    with open(listing, "w") as f:
        for k, path in enumerate(wavs):
            if k:
                f.write(f"file '{silence}'\n")
            f.write(f"file '{path}'\n")
    mp3 = os.path.join(out_dir, name + ".mp3")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", listing,
                    "-ac", "1", "-codec:a", "libmp3lame", "-b:a", "48k", mp3], check=True)

    with open(os.path.join(out_dir, name + ".json"), "w") as f:
        json.dump({"source": url, "part": part, "duration": round(t - SILENCE, 2),
                   "paragraphs": timings}, f, ensure_ascii=False, indent=1)
    chars = sum(len(x) for x in texts)
    print(f"{name}: {len(wavs)} paragraphs, {chars} characters, "
          f"{(t - SILENCE) / 60:.1f} min, {os.path.getsize(mp3) / 1024:.0f} KB")


if __name__ == "__main__":
    main()
