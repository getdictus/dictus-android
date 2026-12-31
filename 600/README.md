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
| `stop-part-2.log` | `start`, `install`, `stop` after 45 min in the queue: emulator, virtual mic, virtual speaker and the session's `heavy.sh` are gone, the emulator lock is free, the machine lock is with the next in the queue. This session queued right behind the cancelled `start` of part 1, so that one's turn had passed: it never took a lock and booted nothing |

Processes in the lists that are not the session's: `zsh` and `timeout` ran the script of part 1, `python3` in part 2 waited for its log. `/proc/locks` names the `flock` that took the lock for `heavy.sh` (1491038), not `heavy.sh` itself (1490909).
