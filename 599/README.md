# Proofs for #599: journal text older than 7 days is deleted (#597)

- Before: `develop` `8edb891fd974e1387659073095055ebb05d43c42`, APK sha256 `000564215e1969391ee2ae699f1855e4f0d9ffd500bf1c6ea69e228a9a44affc`
- After: the code of head `bd6ec74d843eb23440c493be8a56f4918edac819`, APK sha256 `1f03060b80ea20c540546f7c8017002f4d1b749994b7c955915be389602f1e84`. It was built just before that commit was made, from the same sources, so its version string may name the parent commit.

API 35 emulator (`dictus_api35`), Whisper Tiny, 2026-12-30. Both halves come from one emulator session, started at 16:41, develop then the fix, with the same scripts. An app of another project (`com.bigwave.campus`) was on this emulator during an earlier run. It was uninstalled first, and that earlier run is not used here.

| Step | develop | fix |
| --- | --- | --- |
| A. Dictation 1, an 8-day-old entry is added, dictation 2 in the same process | the old entry stays (PID 3188 throughout) | the old entry is gone, both dictations are kept (PID 4637 throughout) |
| B. Nothing past 7 days, dictation 3 | append only | append only: same inode, first 1411 bytes identical |
| B. Export dated 2 h back, dictation 3 | the exported copy stays | the exported copy is gone |
| C. Old entry, process stopped, app opened, no dictation | the old entry stays | the old entry is gone, the three recent ones are kept |
| D. Old entry, process stopped, Dictus keyboard shown in the Settings search field, app never opened | the old entry stays | the old entry is gone, the three recent ones are kept |

No `.tmp` file was left at any reading.

## How to read it

- Each `==` block in `develop.txt` and `fix.txt` is one reading of `files/polish_events.jsonl`: device time, Dictus PID, file inode and size, one line per entry, then the exported copies in the cache.
- A rewrite replaces the file, so the inode changes. An append keeps it.
- On develop, the old entry of step A is gone in step B because exporting goes through the debug screen, and reading the journal already purged it. That is the only purge develop runs after the first one in a process.
- `*-keyboard.png` is the screen at step D.

## How the old state was made

Nobody can wait 8 days, so two things are simulated:

- The old entry is an invented sentence in a JSON line whose `timestamp` is the device clock minus 8 days. It is appended with `run-as dev.pivisolutions.dictus sh -c 'cat >> files/polish_events.jsonl'`.
- The exported copy comes from the app's own export button, then its file date is moved 2 h back with `run-as … touch -d`.

The dictations are the repo's clip `fr-bonjour-test.wav` played into the emulator's virtual microphone. No real dictated text is in these files. Tiny mishears the clip, in both builds.

## Cost of writing the entry before the text is delivered

Gap between the logs "Transcription processed" and "Transcription outcome", three dictations each: develop 4, 2, 1 ms; fix 10, 6, 4 ms. It includes building the entry, not only the write. Three readings on an emulator give an order of size, not a comparison.

## Not covered

A physical phone, a dictation started from the keyboard, app start time, and a kill in the middle of a rewrite (unit tests cover the leftover `.tmp` and a failed rewrite).
