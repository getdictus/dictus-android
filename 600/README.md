# Proofs for #600

Logs of the real trial, emulator instance 2 (`emulator-5556`), 2026-12-30 and 31. Folders of the machine and of other projects are replaced by `<…>`; names, pids and times are as seen.

| File | What it shows | Version |
| --- | --- | --- |
| `trial-final-version.log` | two builds wait for a live session, `kill -9` of `heavy.sh`, then both builds run: exit 0 and exit 1 | `228f3a56` |
| `build-good.log`, `build-bad.log` | the full output of these two builds | `228f3a56` |
| `trial.log` | session, install, play, stop; `kill -9` of the emulator, of `heavy.sh`, of the session; the time limit set to 2 min | `54509862` |
| `start-waited-outside-the-queue.log` | the defect found on the way: `start` got the lock, gave it back for an idle Gradle daemon and waited outside the queue | `f54c2aa2` |

In `trial.log`, the line `[20:53:54] build exit 0` is wrong. That build failed (no `ANDROID_HOME`), and the trial script hid its exit code. That is why the builds were run again in `trial-final-version.log`.

## The last version of `stop` (`3bf6537c`)

| File | What it shows |
| --- | --- |
| `stop-part-1.log` | a `start` waits in the real queue, behind ten others, then `stop`: the `start` ends (exit 143), its place in `/proc/locks` is gone, nothing of the session is left, and the waiting `start` of another session keeps its place |

The two processes left in the last list (`zsh`, `timeout`) are the command that ran the trial script, not the `start`.
