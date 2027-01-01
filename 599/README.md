# Proofs for #599: journal text older than 7 days is deleted (#597)

PR head: `ae8ccd16e6a900168c9a26054b164a9f96afbe79`, with develop `1ff9dacf` (#601, #606) merged into it.

- Section 1 was run on that exact head.
- Section 2 was run before the merge, on the code of `1ac15d5e`. It compares develop with this PR and was not run again.

## 1. With #601: the journal and the failed voice notes together

API 35 emulator (`dictus_api35`), debug build of the head, APK sha256 `523d8063ec6f4f9c930f7220cf14e93e52eb60ca33b705f963cfca3dcd58e965`, Whisper Tiny, 2027-01-01, 13:50 to 13:54, one session. Full readings: `with-601.txt`.

| What is on disk | 1. Dictus stopped, data in place | 2. after a process start | 3. after « Effacer l'historique » | 4. after another process start | 5. after one dictation |
| --- | --- | --- | --- | --- | --- |
| Journal entry, 8 days old | 1 | **0** | 0 | 0 | 0 |
| Journal entry, 1 day old | 1 | 1 | **0** | 0 | 0 |
| Failed voice note and its audio, 8 days old | 1 | **0** | 0 | 0 | 0 |
| Failed voice note and its audio, 1 day old | 1 | 1 | **0** | 0 | 0 |
| Exported copy, 2 h old | 1 | **0** | 0 | 0 | 0 |
| Exported copy, recent | 1 | 1 | **0** | 0 | 0 |
| History rows | 1 | 1 | **0** | 0 | **1, the dictation** |
| Journal entry of the dictation | | | | | **1** |
| Texts kept for the keyboard | 1 | 1 | **0** | 0 | 0 |

No temporary file at any reading, no crash of Dictus. After the clear, the Dictus keyboard offers nothing (`with-601-keyboard-after-clear.png`).

**One line of `with-601.txt` says FAIL, and the expectation was wrong, not the app.** The script expected the « Effacer l'historique » row to leave Réglages after the clear. With Dictus Pro, which this run forces on, the row always stays and is only disabled when nothing is left (`HistoryAvailability.clearRowIsVisible`, #202). That it is disabled was not tapped here. The unit test of the clear checks that nothing is left to delete.

How the data was made: the failed notes are the repo's synthesized clip, shared through Android's share sheet while the Tiny model's file was replaced by zeroes, so the engine fails. Their share date was then moved back in `queue.json`. The two journal entries are invented sentences written into the file. The exported copy comes from « Exporter le JSON… », and the 2 h one is a copy of it with its date moved back. The history row and the keyboard's text come from the same clip, shared with the real model. The dictation is that clip in the virtual microphone.

## 2. Develop and this PR, before the merge

- Before: `develop` `8edb891fd974e1387659073095055ebb05d43c42`, APK sha256 `000564215e1969391ee2ae699f1855e4f0d9ffd500bf1c6ea69e228a9a44affc`
- After: built from `c932dc7f`, APK sha256 `755f26396bdb1c2af93d368c7ed49771d2843070b9e0b23a8d52ea1bb80917fc`. The app code of `1ac15d5e417a9f918a218b180a6eb8f369ff8774`, the head before the merge, is the same: only one test file differs.

API 35 emulator (`dictus_api35`), debug builds, Whisper Tiny, 2026-12-30, 23:05 to 23:08. Both halves come from one emulator session, develop then the fix, with the same script.

| Step | develop | fix |
| --- | --- | --- |
| A. Dictation 1, an 8-day-old entry is added, dictation 2 in the same process | the old entry stays | the old entry is gone, both dictations are kept |
| E. Another 8-day-old entry, then a take that fails, same process | the old entry stays | the old entry is gone, both dictations are kept |
| B. Nothing past 7 days, dictation 3 | append only | append only: same inode, first 1417 bytes identical |
| B. Export dated 2 h back, dictation 3 | the exported copy stays | the exported copy is gone |
| C. Old entry, process stopped, app opened, no dictation | the old entry stays | the old entry is gone, the three recent ones are kept |
| D. Old entry, process stopped, Dictus keyboard shown in the Settings search field, app never opened | the old entry stays | the old entry is gone, the three recent ones are kept |

Steps A, E and B run in one process per build: PID 4763 on develop, 6702 on the fix. No `.tmp` file was left at any reading.

### How to read it

- Each `==` block in `develop.txt` and `fix.txt` is one reading of `files/polish_events.jsonl`: device time, Dictus PID, file inode and size, one line per entry, then the exported copies in the cache.
- A rewrite replaces the file, so the inode changes. An append keeps it.
- On develop, the old entries of steps A and E are gone in step B because exporting goes through the debug screen, and reading the journal there already purged it.
- `*-failed.png` is the screen after the failed take, `*-keyboard.png` the screen at step D.

### How the old state was made

Nobody can wait 8 days, so three things are simulated:

- The old entry is an invented sentence in a JSON line whose `timestamp` is the device clock minus 8 days. It is appended with `run-as dev.pivisolutions.dictus sh -c 'cat >> files/polish_events.jsonl'`.
- The exported copy comes from the app's own export button, then its file date is moved 2 h back with `run-as … touch -d`.
- The failed take has no model: the emulator is offline and the models folder is moved aside for that take, then put back. The log says "Model not available, cannot transcribe".

The dictations are the repo's clip `fr-bonjour-test.wav` played into the emulator's virtual microphone. No real dictated text is in these files. Tiny mishears the clip, in both builds.

### How long a purge holds the journal's lock

`purge-times.txt`. 1,000 invented entries spread over 7 days, 707 KB. The build is the fix plus a throwaway timer, never committed (APK sha256 `004306570e963db47b29cc44f481dea8e4b70993ba3325492980ced215dff67d`). In ms; the first pass of each row is the purge of a cold process start.

| | 1 (cold) | 2 | 3 | 4 | 5 |
| --- | --- | --- | --- | --- | --- |
| Without a rewrite | 2079.5 | 47.7 | 47.8 | 46.3 | 44.8 |
| With a rewrite | 1107.4 | 60.3 | 62.0 | 53.0 | 51.0 |

Not measured on a real phone or in a release build. An old device can take more than 2 s.

### Cost of writing the entry before the text is delivered

Gap between the logs "Transcription processed" and "Transcription outcome", three dictations each: develop 8, 4, 18 ms; fix 9, 15, 10 ms. It includes building the entry, not only the write. An order of size, not a comparison.

### The start guard test, run many times

CI failed once on `DictationServiceStartGuardTest` with the earlier head `35919a7f`: its fake microphone ended after about 30 ms, which a slow machine takes for a microphone failure. The new test's microphone waits for the stop. One cold JVM per run, playstore variant, develop `8edb891f` and this PR.

| | develop | PR |
| --- | --- | --- |
| Old test, light slowdown (4 JVMs on 2 cores) | 0 of 20 failed | 0 of 20 failed |
| Old test, strong slowdown (4 JVMs and 4 busy loops on 1 core) | 0 of 80 failed | 3 of 80 failed |
| Old test, 200 ms delay forced before the stop | 4 of 4 failed | 4 of 4 failed |
| New test, strong slowdown | 0 of 80 failed | 0 of 80 failed |
| New test, 200 ms delay forced before the stop | 0 of 4 failed | 0 of 4 failed |

3 of 80 against 0 of 80 is written as measured. It is not put down to chance.

The new test fails when the stop is broken: "the service left the microphone on for 30000 ms" if the recorder is never stopped, "expected:<Idle> but was:<Transcribing>" if the take never ends. The whole class passes (8 tests).

### Not covered

A physical phone, a release build, a dictation started from the keyboard, app start time, and a kill in the middle of a rewrite (unit tests cover the leftover `.tmp` and a failed rewrite).
