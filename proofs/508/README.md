# Proofs for #508: typing feel against Gboard, Pixel 4

Taken on 2026-12-09, 16:24 to 16:33, on Pierre's Pixel 4 (`99071FFAZ00EBN`, LineageOS, Android 13, 1080 x 2280 px, 440 dpi). Dictus is the batch build `1.5.0-315-g68f36279` that was already installed. Gboard is `18.6.5.1002251336`, with Pierre's own settings. The target field is the body of a new Google Keep note, which was emptied at the end so that Keep discarded it.

The report is `docs/research/508-typing-feel/README.md` on `docs/508-typing-feel-gboard`.

| Path | What |
|---|---|
| `captures/gboard-keep-pixel4.png`, `captures/dictus-keep-pixel4.png` | Full-resolution captures of each keyboard in the same Keep field. |
| `captures/side-by-side.png` | Both keyboards cropped side by side. Red lines mark the top and bottom of each row's drawn keys. |
| `traces/508_<keyboard>1.pftrace.gz` | Perfetto traces of 53 taps, about 0.6 s apart. |
| `traces/508_<keyboard>_fast.pftrace.gz` | The same 53 taps, about 0.12 s apart. |
| `traces/508_<keyboard>_hold.pftrace.gz` | A 1.5 s hold on `e`, then a 3 s hold on delete. |
| `tables/lat_*.tsv` | One row per tap, then the medians and p90s. Written by `scripts/lat.py`. |
| `tables/taps_*.txt` | Each tap's key and its start time (`/proc/uptime`). |
| `scripts/` | The trace config, the tap scripts, the key positions and the analysis scripts. Each script states its usage at the top. |

To decompress and rerun the analysis: `gunzip -k traces/508_dictus1.pftrace.gz`, then `python3 -I scripts/lat.py traces/508_dictus1.pftrace dev.pivisolutions.dictus com.google.android.keep tables/taps_dictus1.txt`. `lat.py` expects `trace_processor_shell` v59.1 at `/tmp/tp508/tps`.
