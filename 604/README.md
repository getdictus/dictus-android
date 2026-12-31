# #604: stop has Android write its files to disk first

Measured on 2026-12-31, commit 17b4dc8b against develop 467da754, throwaway AVD (API 35).

- `measure.py`: the script; `measure.log`: every step with its time; `results.json`: the six passes.
- `logs/boot<n>-packages.txt`: what Android's package manager says of the app at boot n, which reads pass n-1. Boots 2, 4 and 6 read the passes of `develop`.
- `logs/frozen-stop.txt`: `stop` with a frozen guest.
- `tests/`: the unit tests in parts; `red.txt` runs the new ones against the script of develop, where they must fail. `tests.sh` runs them.
