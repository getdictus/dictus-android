# Proofs for #492 (Cohere Transcribe 2 Nano study)

Raw logs of the emulator bench behind `docs/research/492-cohere-nano/report.md`. Not for merge.

- `logs/`: the run used in the report (2026-12-11, `dictus_api35`, x86_64, 4 vCPU, 2.5 GB guest RAM).
  - `session.log`, `run.out`: timeline of the one emulator session (taken under `/tmp/dictus-gradle.lock`, emulator killed at the end).
  - `device.txt`: build fingerprint, ABIs, cores, memory, model sizes on the device (`du -sk`, KiB).
  - `<run>.tsv`: one row per clip and pass: `pass clip lang windows audio_s decode_s VmHWM_kB words text_sha256[:16]`; `#` lines carry load time and RSS.
    Transcripts are replaced by their word count and a hash: the corpus (`getdictus/dictus-test-voices`) is private.
  - `score.md`: output of `tools/score.py` (WER per group and per clip, speed).
- `logs-failed-link/`: first attempt, which linked the harness against the termux build and failed (`libc++_shared` symbol missing). Kept for the record.
- `tools/`: the harness (`nano_bench.c`, built with NDK 27.2 against `libsherpa-onnx-c-api.so` from `sherpa-onnx-v2.0.1-android.tar.bz2`), the window cutter, the scorer, the session script.
- `clips.tsv`, `files.txt`, `clips.sha256`: the 13 clips (dictus-test-voices @83cc432) and their windows.
- `nano-files.txt`, `parakeet-files.txt`, `harness-binaries.sha256`: sizes and sha256 of everything pushed to the emulator.
