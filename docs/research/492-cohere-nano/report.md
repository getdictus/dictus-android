# Cohere Transcribe 2 Nano on Android: study (#492)

Study only: no app code, no model in the app. Date: 2026-12-11. Raw logs, harness and scorer: branch [`proofs/492`](https://github.com/getdictus/dictus-android/tree/proofs/492/proofs/492) (commit `f3ea702c`).

iOS counterpart: getdictus/dictus-ios#1164, PR getdictus/dictus-ios#1201 (merged as `768c86b6`). It ships Nano as a Core ML q8 build (529,794,507 bytes) behind an Experiments switch, and measured on a Mac: French WER 4.2 % for Nano against 28.5 % for Parakeet v3, English 1.4 % against 1.1 %.

## Summary

- **No official sherpa-onnx build yet.** Support is in progress upstream (issue k2-fsa/sherpa-onnx#4418, PR k2-fsa/sherpa-onnx#4481, open). Community builds exist. One of them, [`Sporer/sherpa-onnx-cohere-transcribe-2.0-nano-int8`](https://huggingface.co/Sporer/sherpa-onnx-cohere-transcribe-2.0-nano-int8), **loads and runs on the sherpa-onnx v2.0.1 that develop already ships**, with no runtime change.
- **Download size: 518 MB for Nano against 670 MB for Parakeet 0.6B v3** (−23 %).
- **On the emulator, on the 13 FR/EN clips of the iOS bench, in windows of at most 15 s:**
  - French WER 5.0 % for Nano against 36.6 % for Parakeet.
  - English WER 1.8 % for Nano against 1.1 % for Parakeet.
  - Peak RSS 671 MB for Nano against 843 MB for Parakeet.
  - Nano is about 1.8× slower: 3.7× real time against 6.5×.
- **Two blockers for the app.** The v2.0.1 runtime caps Cohere decoding at 6 tokens per second, which already cuts the end of one 5 s French clip. And Nano decoded on a whole 60 to 85 s clip drops content and loops, so it needs windowing like Parakeet.
- **Recommendation: wait, then add Nano as an option.** Do not replace Parakeet.

## 1. Is there a sherpa-onnx build?

| What | State on 2026-12-11 | Source |
|---|---|---|
| Official model archive (`asr-models` release) | Only the first Cohere Transcribe (`sherpa-onnx-cohere-transcribe-14-lang-int8-2026-04-01`, 1.7 GB). No Transcribe 2 or Nano | `gh release view asr-models --repo k2-fsa/sherpa-onnx --json assets` |
| Official runtime support | Issue k2-fsa/sherpa-onnx#4418 (opened 2026-12-07 by the maintainer). PR k2-fsa/sherpa-onnx#4481 (open, head `fd8a98b2`) adds `scripts/cohere_transcribe/v2/` and changes the C++ runtime: GQA `head_dim`, the 6-token v2 prompt, and a token budget of `max(32, frames/100*12)` | `gh pr view 4481 --repo k2-fsa/sherpa-onnx` |
| Latest sherpa-onnx release | v2.0.4 (2026-12-09). Its release notes do not mention Cohere | `gh release view v2.0.4 --repo k2-fsa/sherpa-onnx` |
| sherpa-onnx in develop | **v2.0.1** (ONNX Runtime 1.28.2) | [`docs/sherpa-onnx-provenance.md`](../../sherpa-onnx-provenance.md) |
| Community sherpa-onnx builds of Nano | `Sporer/...-nano-int8` (rev `9bff1a12`), `Sporer/...-nano-int4`, `Norixp/choppli-cohere-transcribe-2-nano-sherpa`, plus many plain-ONNX exports | `curl https://huggingface.co/api/models?search=sherpa-onnx-cohere` |

The Sporer int8 build is the one measured here. Its README and NOTICE describe the export chain:

- The weights are the int8 ONNX export by [`investguy`](https://huggingface.co/investguy/cohere-transcribe-2.0-nano-int8-onnx), and Sporer did not re-quantize them.
- Sporer only wrapped the graphs into the `cohere_transcribe` interface of sherpa-onnx. The decoder ignores the 9-token v1 prompt that sherpa-onnx sends and rebuilds the 6-token v2 prompt itself.
- The self-attention cache is static, with 384 positions.
- The license is Apache 2.0 at every step: Cohere, then investguy, then Sporer.

Sporer's README says it was tested on sherpa-onnx 1.13.8. **This study shows it runs unchanged on v2.0.1**, the libraries develop vendors. It loads, decodes, and gives the text measured below.

What this build cannot do on v2.0.1:

- **Token cap.** v2.0.1 allows at most `num_feature_frames / 100 * 6` tokens per decode (`offline-cohere-transcribe-greedy-search-decoder.cc:66` at tag v2.0.1). That is 6 tokens per second of audio. On `fr-04-question-mark` (5.1 s), Nano stops at « Point d'interrog ». PR #4481 raises the cap to 12 tokens per second.
- **Language.** The language must be given; there is no automatic detection (Sporer README). Dictus already forces a language per dictation, but bilingual auto-detect mode would get no help from Nano.
- **Length.** The model's chunk is about 35 s and the cache holds 384 positions, so a long dictation must be windowed (section 3).

## 2. Size

| | Cohere Nano int8 (Sporer, rev `9bff1a12`) | Parakeet 0.6B v3 int8 (catalog, rev `2bda32ec`) |
|---|---:|---:|
| Files the app would download | 5 (`encoder.onnx` + `.data`, `decoder.onnx` + `.data`, `tokens.txt`) | 4 (`encoder`, `decoder`, `joiner`, `tokens.txt`) |
| Download, bytes | **517,940,087** | **670,478,772** |
| On disk on the emulator (`du -sk`) | 505,844 KiB | 654,796 KiB |
| Archive to unpack | none, plain files | none, plain files |

Sources:

- Nano: `ls -l` and `sha256sum` of the downloaded files, `sha256sum -c SHA256SUMS` passes (`proofs/492/nano-files.txt`).
- Parakeet: the sizes and sha256 in `ModelManager.kt`, matched by the downloaded files (`proofs/492/parakeet-files.txt`).
- On disk: `proofs/492/logs/device.txt`.

For comparison, iOS downloads 529,794,507 bytes for Nano q8 in Core ML (dictus-ios#1201).

## 3. Memory and latency on the emulator

**This is the emulator, not a Pixel 4.** The guest is `dictus_api35`: Android 15, x86_64, 4 vCPUs on KVM, 2.5 GB of guest RAM (`MemTotal 2531952 kB`, 0.9 GB available at start). The x86_64 code paths and the host CPU are not the Pixel's arm64 Snapdragon 855, so speed and memory figures are relative between the two models, not absolute.

### How it was measured

The harness runs outside the app: `nano_bench.c` on [`proofs/492`](https://github.com/getdictus/dictus-android/tree/proofs/492/proofs/492/tools).

- **Build.** It is a C program built with NDK 27.2 against the x86_64 `libsherpa-onnx-c-api.so` of `sherpa-onnx-v2.0.1-android.tar.bz2`. Its `libonnxruntime.so` has sha256 `087e8429…`, the same file the provenance doc lists for develop's emulator build. It was pushed with `adb -s emulator-5594`.
- **Settings, as in `ParakeetProvider`.** Same settings as the app: 2 threads, `cpu` provider with `EnableCpuMemArena=0`, greedy search. Nano gets the clip's language (`fr` or `en`), `use_itn=0`. One process per model, so peak memory is that model's.
- **Corpus.** The 13 FR/EN clips with a reference transcript in `getdictus/dictus-test-voices` @`83cc432` (unchanged for FR/EN since `331b535`, the commit iOS used). That is 446 s of audio, split as follows:
  - French, 9 clips: 4 short TTS, 1 long TTS code-switch, and 4 readings by Pierre on a real mic.
  - English, 4 clips: 3 short TTS and 1 long TTS.
- **Windows.** Each clip is cut into windows of at most 15 s, at the quietest 100 ms near even targets. This follows `ParakeetWindows.kt` without its 1 s margins and its stitching, and both models get the same windows. Each window is decoded on a fresh stream and the texts are joined.
- **Passes.** Two passes per model; the tables use the second (warm) pass. One more pass decodes each clip whole, in a single stream.
- **Scoring.** Same normalization as the iOS bench (`tokens()` from dictus-ios `tools/closing-phrase-bench/score.py`): lowercase, punctuation stripped, numbers not normalized. WER is pooled over a group of clips.
- **Peak memory.** Peak memory is the process's `VmHWM` (peak RSS, mapped model pages included).

Command: `flock -w 5 /tmp/dictus-gradle.lock tools/run-emulator-bench.sh`. Timeline in `logs/session.log`.

### Results, windows of at most 15 s (what the app would do)

| | Cohere Nano | Parakeet v3 |
|---|---:|---:|
| Load (recognizer creation) | 1.2 s | 2.3 s |
| RSS after load | 97 MB | 744 MB |
| **Peak RSS over the run** | **671 MB** | **843 MB** |
| Short clip (3.8 to 5.1 s), warm | 1.0 to 1.7 s | 0.6 to 0.8 s |
| 85 s clip (`pierre-fr-01`), warm | 22.5 s | 13.0 s |
| **Speed over 446 s, warm** | **3.7× real time** (121 s) | **6.5× real time** (68 s) |
| **WER French, 9 clips (924 words)** | **5.0 %** (46) | **36.6 %** (338) |
| — short TTS (4) | 12.0 % (6/50) | 8.0 % (4/50) |
| — long TTS code-switch (1) | 2.6 % (6/228) | 86.0 % (196/228) |
| — Pierre, real mic (4) | 5.3 % (34/646) | 21.4 % (138/646) |
| **WER English, 4 clips (281 words)** | **1.8 %** (5) | **1.1 %** (3) |

Sources: `logs/nano-seg.tsv`, `logs/parakeet-seg.tsv` and `logs/score.md` on the proofs branch, which also has the per-clip table.

What the numbers say:

- **French: same picture as iOS.** Nano 5.0 % here against 4.2 % on the Mac, Parakeet 36.6 % against 28.5 %.
  - On the long code-switched clip, Parakeet drifts into English (« Petit point sur my journey. This matin, I've reprised… »), and Nano does not.
  - On Pierre's four readings, which are the real-voice evidence, Nano makes 4× fewer errors.
- **Short French clips are slightly worse with Nano**, for two reasons:
  - Nano turns spoken punctuation into symbols. On `fr-01`, « virgule » and « point » become « , » and « . », and the reference, which writes them as words, counts both as errors. Parakeet writes « Point. » out.
  - The v2.0.1 token cap cuts `fr-04` (section 1).
- **English is a tie** within 2 words out of 281.
- **Memory: Nano is lighter.** Its peak RSS is 171 MB below Parakeet's, and right after load it holds only 97 MB, because its weights page in on the first decode.
- **Speed: Nano costs about 1.8× more CPU time** than Parakeet. On the Pixel 4, Parakeet runs at about 0.12 to 0.13 s per second of audio on short clips (`files/dictus.log` on the Pixel 4, 2026-10-23, batch branch `test/batch-170-179`). If the emulator ratio held there, Nano would run at about 0.25 s per second of audio, so about 20 s for an 85 s dictation. **That is an extrapolation, not a Pixel measurement.**

### Whole clips, without windows

| | Cohere Nano | Parakeet v3 |
|---|---:|---:|
| WER French, 9 clips | 30.0 % | 77.9 % |
| WER English, 4 clips | 22.1 % | 1.4 % |
| Peak RSS | 1,114 MB | 1,310 MB |

Source: `logs/nano-whole.tsv` and `logs/parakeet-whole.tsv`.

On a 60 to 85 s clip in one stream, Nano returns only part of the text: 151 words out of 230 on `fr-long-01`, 185 out of 243 on `en-long-01`. It also loops on the end of `pierre-fr-01`. Peak memory goes up by about 450 MB for both models. **Nano must be windowed like Parakeet (`ParakeetWindows`).** The ≤ 15 s windows the app already uses fix it: 2.6 % WER on `fr-long-01` and 0.8 % on `en-long-01`. A 15 s window allows 90 tokens under the v2.0.1 cap. Pierre reads at about 2.5 words per second, which fits, but faster dense speech could still hit the cap until PR #4481 lands. The harness does not log per-window truncation.

## 4. Producing a build ourselves (not done)

A usable community build exists, so no build was produced. If Dictus wanted its own build, for a pinned source it controls or for the official runtime path, it would take three steps:

1. **Export the model.** Run `scripts/cohere_transcribe/v2/export_onnx.py` from PR #4481 (or Sporer's `export_sherpa.py`) on [`CohereLabs/cohere-transcribe-2.0-nano`](https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano), rev `bb5db01c` (912 MB of safetensors).
   - It needs Python with a `transformers` version that knows `cohere_asr_v2`, about 4 GB of RAM, then dynamic int8 quantization of the `MatMul` nodes.
   - Estimate: half a day of a person's time, including checking the output against the reference, and under an hour of CPU on this machine.
2. **Get the runtime.** Without PR #4481, only a graph-level wrapper like Sporer's works, and the token cap stays at 6 tokens per second.
   - The clean path is a sherpa-onnx release that contains #4481. Then upgrade `:asr` following the provenance doc: the Android libraries and the Kotlin API from the same release, plus a Parakeet regression check on the shared corpus, as #338 did. That is about a day.
   - Building sherpa-onnx ourselves would break the rule that `:asr` vendors upstream releases unchanged, so it is not recommended.
3. **Host the files.** A community Hugging Face repo can vanish or change. Either pin a revision with sha256 (as the catalog does for Parakeet), or wait for the official `asr-models` archive that #4481's workflow is set up to publish.

## 5. Recommendation

**Wait, then add Nano as an option. Do not replace Parakeet.**

Why it is worth it:

- Nano fixes the French failure that matters most to Dictus. Parakeet drifts into English on long or code-switched French, and Nano reaches 5 % WER where Parakeet gets 37 %.
- Nano is smaller (518 MB against 670 MB) and has a lower peak memory.

Why not now, and not as a replacement:

- **Runtime.** The v2.0.1 runtime truncates Cohere output at 6 tokens per second. The fix is in an unmerged upstream PR (k2-fsa/sherpa-onnx#4481).
- **Model source.** The only build that runs today is a community repo, not the official k2-fsa archive.
- **Speed.** Nano is about 1.8× slower than Parakeet on the emulator, and it is not measured on a Pixel 4.
- **English.** It gives no English gain, and it needs a forced language.

Next step, once sherpa-onnx publishes a release with #4481 and an official Nano archive:

- Upgrade sherpa-onnx in `:asr`.
- Add Nano as a new catalog model in a separate PR, offered on devices with at least 6 GB of RAM (as for Parakeet), windowed with `ParakeetWindows`, with the language forced.
- Pierre tests it on the Pixel 4 before merge: speed, French text quality, keyboard round trip.
