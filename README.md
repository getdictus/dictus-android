# Proofs for #516: keep 300 ms of audio after the stop tap

PR: https://github.com/getdictus/dictus-android/pull/519 (fix commit `a7cd0de1`).

Emulator `dictus_api35` (x86_64, API 35), Tiny, 2026-12-11. The clip is
`fr-bonjour-test.wav` from the skill's fixtures ("Bonjour, ceci est un test de dictée.", espeak,
speech from 0.51 s to 2.88 s, last word « dictée » from ~2.30 s). It is played into the emulator's
virtual microphone (`emulator-mic.sh`), and the app's stop button is tapped 2.55 s after the clip
starts, in the middle of « dictée ». The dictation is the app's (Home → « Nouvelle dictée » → stop).

- **before**: the same tree with the post-roll switched off for this test only (`stopAfterPostRoll()`
  stops at the tap, the develop behaviour; it logs `BEFORE-BUILD stop at the tap`). Never committed.
- **after**: the PR's code.

## Results

| Build | Take | Audio kept (`audioMs`) | Post-roll log | Text (Tiny) |
|---|---|---|---|---|
| (calibration, before) | stop long after the clip | 7216 | – | « Bonjour, ce c est un acte de victé. » |
| before | stop at clip + 2.55 s | 3456 | stop at the tap | « Bonjour, ça c'est un texte de vie. » |
| before | same, screen recorded | 3424 | stop at the tap | (« Aucun mot détecté »: the guest got no audio, emulator issue #156) |
| before | same, screen recorded (`before.mp4`) | 3456 | stop at the tap | « Bonjour, ceci est un test de déce. » |
| after | same, screen recorded (`after.mp4`) | 3696 | `keptAfterTapMs=375 buffers=6 samplesAfterTapMs=368 ended=deadline` | « Bonjour, ça s'est un test de victé. » |
| after | same | 3856 | `keptAfterTapMs=417 buffers=7 samplesAfterTapMs=443 ended=deadline` | (text not captured) |
| after | same | 3776 | `keptAfterTapMs=332 buffers=6 samplesAfterTapMs=363 ended=deadline` | « Bonjour, ça s'est étau test, publics-té. » |
| after | ✕ 1.5 s into the clip | – | none: `AudioRecord cancelled, samples discarded` 2.4 s after the start | nothing |

The after takes end ~300 to 400 ms later than the before takes for the same tap, and the post-roll log
gives the time actually kept after the tap. With Tiny and an espeak voice the text is noisy, and the
emulator's audio path damages some takes (#156), so the text here suggests the last word is kept
(the « -té » ending of « dictée » is back, as in the uncut take), but does not prove it. The audible
effect needs a real phone and a real voice.

## Files

- `emulator-dictus-log.txt`: the app log lines of every take above (from `files/dictus.log`).
- `before.mp4`, `after.mp4`: screen recordings of the before and after takes (the clip is not in
  the video: it goes into the virtual microphone).
- `unit-test-without-fix.txt`: `AudioCaptureManagerTest` with `stopAfterPostRoll()` switched to
  the develop behaviour (stop at the tap): 3 tests fail, among them "recorder stopped 0 ms after
  the tap, expected >= 300". With the fix all 10 pass.
