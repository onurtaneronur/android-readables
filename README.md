# Adapted Classics for Android

A native Android reader for [adapted-classics.webloyt.cloud](https://adapted-classics.webloyt.cloud):
public-domain books shown next to a modern adaptation for language learners.

The app reads the website directly, so new books and chapters appear without an app update.

## Features

- Library of books (from the site's front page), with level and language tags
- Book page with "Continue reading", the edition notes and spelling guide, and the full contents
- Reader with **Original / Adaptation / Both** switch; side-by-side columns on tablets and in landscape
- Tap an underlined word to see its explanation; the chapter's word list is at the end
- Adjustable text size, light and dark themes
- Read aloud with the phone's text-to-speech: play/pause, skip paragraphs, speed 0.6×–1.2×, follows and highlights the paragraph being read; long-press a paragraph to start there. The voice language comes from the page's `<html lang>`.
- Reading progress, read-chapter ticks, and "Download for offline reading"
- Every page opened is saved on the device and works offline

## Recorded audio

The **Make chapter audio** workflow (Actions → Make chapter audio → Run workflow) records chapters with the
free [Piper](https://github.com/rhasspy/piper) neural voices (96 kbps MP3), on 16 machines in parallel, and publishes them to the release `audio-<book>`:
`chapter-001-adapt.mp3` plus `chapter-001-adapt.json` with each paragraph's start and end time.

- `chapters`: `all` or numbers like `1 2 3`. Unpublished chapters are skipped, and so are chapters whose
  text has not changed since they were last recorded, so re-running `all` after editing the site only
  records what changed.
- `parts`: `adapt`, `orig` or both. `adapt_voice` / `orig_voice`: any voice from huggingface.co/rhasspy/piper-voices; left empty, each book gets a default (Portuguese, Russian, or English for the War of the Worlds original) set in `audio.yml`. Raising `AUDIO_VERSION` in `tools/make_audio.py` re-records everything on the next run.

Run it again after changing the site; it records only new and edited chapters.

Each timing file carries `text_hash`, a fingerprint of the text it was recorded from. The app plays a
recording only when that fingerprint matches the text on the site right now, and uses the phone's
text-to-speech otherwise, so an edited chapter is never read with stale audio. Recordings are downloaded from `Recordings.AUDIO_BASE_URL` on first play
and kept on the device.

## Build

Every push runs **Build APK** in GitHub Actions. Download `adapted-classics-debug-apk`
from the run's Artifacts and install it on your phone (allow installs from unknown sources).

Locally, with Android Studio or the Android SDK installed:

```
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## How the site is read

`SiteParser` turns the site's HTML into models:

| Page | Selectors |
|---|---|
| `index.html` | `article.card` → `h3`, `.author`, `.tags li`, link |
| `<book>/index.html` | `header.book-head`, `section.about`, `table.spelling`, `ol.toc a` |
| `<book>/chapter-NNN.html` | `.pair` → `.orig` / `.adapt`; `.w` + `.tip` glosses; `aside.words .word` |

Keep these class names when adding books to the site and the app will pick them up.
A chapter that returns 404 is shown as "Not published yet".
