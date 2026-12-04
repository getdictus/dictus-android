# Proofs for #466 (issue #463)

Emulator `dictus_api35`, 2026-12-04, debug x86_64 builds (`-Pdictus.emulatorAbi=true`), French AZERTY, keys tapped on the Dictus keyboard (60 ms swipes) in the bench's `FieldActivity`.

## Captures: `J'aime bie`, the accent key, Space

| file | build | shows |
|---|---|---|
| `develop-1-bie.png` | develop `2e33ec2d` | `J'aime bie`, bar `bie / bien / bientôt` |
| `develop-2-after-accent.png` | develop `2e33ec2d` | `J'aime bié`, bar still `bie / bien / bientôt` (stale) |
| `develop-3-after-space.png` | develop `2e33ec2d` | `J'aime bié` written unchanged |
| `branch-1-bie.png` | fix on `2e33ec2d` | `J'aime bie`, bar `bie / bien / bientôt` |
| `branch-2-after-accent.png` | fix on `2e33ec2d` | `J'aime bié`, bar `bié / blé / nié` |
| `branch-3-after-space.png` | fix on `2e33ec2d` | `J'aime blé`, undo chip `↶ bié` |
| `rebased-2-after-accent.png`, `rebased-3-after-space.png` | PR head `36f71bca` (on develop `16e29913`) | same as the branch captures |

## Bench

- `bench-fr-en-before.md` / `bench-fr-en-after.md`: fr and en, before = develop `2e33ec2d`, after = the fix on `2e33ec2d`. Both reports print `commit: 8d31225c` because `run.sh` reads the worktree's HEAD; the APKs were built from the commits named here. `rows-fr-en-*/{fr,en}/{commits,texts}.tsv` are byte-identical between before and after.
- `bench-fr-1109-before.md` / `-after.md`: #438's corpus, before = develop `16e29913`, after = PR head `36f71bca`, spatial autocorrect off. `-spatial-on` variants: spatial autocorrect and `debug_spatial_context` on, same outcome. `j'aime bien` ends as `J'aime bié` before and `J'aime blé` after.

## Unit test

- `unit-test-develop-behaviour.txt`: `FrenchAdaptiveSuggestionRefreshTest` with the one refresh line removed (develop's behaviour): fails, `expected:<J'aime b[l]é > but was:<J'aime b[i]é >`.
- `unit-test-branch.txt`: the full local suite (`:core:testDebugUnitTest :ime:testDebugUnitTest :app:testDebugUnitTest lint assembleDebug`) exit 0, and the test's 3 cases pass.
