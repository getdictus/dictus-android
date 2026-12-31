# Proofs for #601 (issue #598): failed voice notes

Emulator, API 35, Whisper Tiny. Every sentence and every audio is invented or synthesized. The failure is
forced by putting a file of zeroes, of the same length, in place of the Tiny model.

| File | What it shows | Build |
| --- | --- | --- |
| `develop.txt` | the steps on develop | `8edb891f` |
| `fix.txt` | the same steps with the fix | `690d1e18` |
| `card.txt` | the card, retry, delete, 7 days, no Pro, switch off, clear during a retry | `ab5fc3ab` |
| `with-599.txt` | one clear, with #599 merged locally | `fd3d0974` and `1ac15d5e` |
| `before-after.png` | develop on top, the fix below | |
| `card-fr.png`, `card-en.png`, `delete-question.png`, `clear-question.png` | the texts, light and dark | |
| `retry.png`, `rules.png`, `with-599.png` | the other rules | |

The iOS images come from the branch `proofs/1369` of getdictus/dictus-ios.
