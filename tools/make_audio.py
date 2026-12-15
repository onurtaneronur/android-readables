"""Record chapters as MP3 with the Piper neural voice.

Usage:
  python make_audio.py <book_url> <chapters> <parts> <voices> <out_dir> [existing_dir] [shard/shards]

  book_url   e.g. https://adapted-classics.webloyt.cloud/dom-casmurro/
  chapters   "all" (every chapter in the book's contents) or numbers like "1 2 3"
  parts      "adapt", "orig" or "adapt orig"
  voices     a Piper model (.onnx) for every part, or one per part: "adapt=pt.onnx orig=en.onnx"
  existing_dir  optional folder or release download URL with .json files from an earlier run
                (the URL avoids the GitHub API and its rate limit); chapters whose text
                and recording settings have not changed since then are skipped
  shard/shards  e.g. 2/8: only handle every 8th chapter starting with the 3rd, so several
                machines can share a book

For each chapter and part, writes <chapter>-<part>.mp3 and a .json with each paragraph's
start and end time in seconds, so the app can highlight the paragraph being heard.
Chapters that are not published yet (HTTP 404) are skipped.
"""
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import wave

from bs4 import BeautifulSoup

SILENCE = 0.6  # seconds between paragraphs
BITRATE = "96k"
# Change this whenever the sound changes (bitrate, voice settings), so every chapter is recorded again.
AUDIO_VERSION = "2-96k"
HEADERS = {"User-Agent": "AdaptedClassicsAudio/1.0"}


def get(url):
    req = urllib.request.Request(url, headers=HEADERS)
    return urllib.request.urlopen(req, timeout=30).read().decode("utf-8")


def chapter_urls(book_url, chapters):
    if chapters.strip() != "all":
        return [urllib.parse.urljoin(book_url, f"chapter-{int(n):03d}.html") for n in chapters.split()]
    soup = BeautifulSoup(get(urllib.parse.urljoin(book_url, "index.html")), "html.parser")
    return [urllib.parse.urljoin(book_url, a["href"]) for a in soup.select("ol.toc a[href]")]


def paragraphs(soup, part):
    out = []
    for pair in soup.select(".parallel .pair"):
        p = pair.select_one("." + part)
        if p is None:
            out.append("")
            continue
        for tip in p.select(".tip"):
            tip.decompose()
        for br in p.select("br"):
            br.replace_with("\n")
        out.append(" ".join(p.get_text().split()))
    return out


def earlier(existing, name):
    """The timing file of an earlier recording, from a folder or a download URL; {} if none."""
    try:
        if existing.startswith("https://"):
            return json.loads(get(existing.rstrip("/") + "/" + name + ".json"))
        with open(os.path.join(existing, name + ".json")) as f:
            return json.load(f)
    except (OSError, ValueError, urllib.error.URLError):
        return {}


_voices = {}


def synthesize(text, model, path):
    """Writes one paragraph as WAV. Loads each voice once and keeps it for the next paragraph."""
    try:
        if model not in _voices:
            from piper.voice import PiperVoice
            _voices[model] = PiperVoice.load(model)
        with wave.open(path, "wb") as w:
            _voices[model].synthesize(text, w, length_scale=1.08, sentence_silence=0.35)
        return
    except (ImportError, TypeError, AttributeError) as e:
        print(f"(Piper Python API unavailable: {e}; using the command line)")
    subprocess.run(
        ["piper", "--model", model, "--output_file", path, "--length_scale", "1.08",
         "--sentence_silence", "0.35"],
        input=text.encode("utf-8"), check=True, capture_output=True,
    )


def record(texts, model, mp3):
    tmp = tempfile.mkdtemp()
    wavs, timings, t, rate = [], [], 0.0, 22050
    for i, text in enumerate(texts):
        if not text:
            timings.append(None)
            continue
        path = os.path.join(tmp, f"{i:04d}.wav")
        synthesize(text, model, path)
        with wave.open(path) as w:
            rate = w.getframerate()
            dur = w.getnframes() / rate
        timings.append({"start": round(t, 2), "end": round(t + dur, 2)})
        wavs.append(path)
        t += dur + SILENCE

    silence = os.path.join(tmp, "silence.wav")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i",
                    f"anullsrc=r={rate}:cl=mono", "-t", str(SILENCE), silence], check=True)
    listing = os.path.join(tmp, "list.txt")
    with open(listing, "w") as f:
        for k, path in enumerate(wavs):
            if k:
                f.write(f"file '{silence}'\n")
            f.write(f"file '{path}'\n")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", listing,
                    "-ac", "1", "-codec:a", "libmp3lame", "-b:a", BITRATE, mp3], check=True)
    return timings, round(t - SILENCE, 2)


def main():
    book_url, chapters, parts, voices, out_dir = sys.argv[1:6]
    models = dict(v.split("=", 1) for v in voices.split() if "=" in v)
    default_model = next((v for v in voices.split() if "=" not in v), None)
    existing = sys.argv[6] if len(sys.argv) > 6 and sys.argv[6] else None
    shard, shards = map(int, (sys.argv[7] if len(sys.argv) > 7 else "0/1").split("/"))
    if not book_url.endswith("/"):
        book_url += "/"
    os.makedirs(out_dir, exist_ok=True)
    total_bytes = total_secs = 0

    for url in chapter_urls(book_url, chapters)[shard::shards]:
        try:
            soup = BeautifulSoup(get(url), "html.parser")
        except urllib.error.HTTPError as e:
            if e.code == 404:
                print(f"skip {url}: not published")
                continue
            raise
        for part in parts.split():
            name = os.path.splitext(os.path.basename(url))[0] + "-" + part
            texts = paragraphs(soup, part)
            if not any(texts):
                print(f"skip {name}: no text")
                continue
            digest = hashlib.sha256("\n".join(texts).encode("utf-8")).hexdigest()[:16]
            if existing:
                old = earlier(existing, name)
                if old.get("text_hash") == digest and old.get("audio_version") == AUDIO_VERSION:
                    print(f"skip {name}: unchanged")
                    continue
            model = models.get(part, default_model)
            if model is None:
                sys.exit(f"No voice given for part {part!r}")
            mp3 = os.path.join(out_dir, name + ".mp3")
            timings, duration = record(texts, model, mp3)
            with open(os.path.join(out_dir, name + ".json"), "w") as f:
                json.dump({"source": url, "part": part, "text_hash": digest,
                           "audio_version": AUDIO_VERSION, "duration": duration,
                           "paragraphs": timings}, f, ensure_ascii=False, indent=1)
            size = os.path.getsize(mp3)
            total_bytes += size
            total_secs += duration
            print(f"{name}: {len(timings)} paragraphs, {duration / 60:.1f} min, {size / 1024:.0f} KB")

    print(f"TOTAL recorded: {total_secs / 3600:.2f} h, {total_bytes / 1048576:.1f} MB")


if __name__ == "__main__":
    main()
