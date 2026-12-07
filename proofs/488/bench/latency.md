| lang | run | taps | down→text p50 (ms) | p95 (ms) | up→text p50 (ms) | p95 (ms) | down→up p50 (ms) |
|---|---|---:|---:|---:|---:|---:|---:|
| fr | developA | 820 | 57.62 | 65.77 | 1.96 | 3.55 | 55.45 |
| fr | branch be662847 | 820 | 58.03 | 66.21 | 1.98 | 3.55 | 55.92 |
| fr | developB | 820 | 58.58 | 67.54 | 1.99 | 5.08 | 56.26 |
| en | developA | 780 | 57.67 | 66.00 | 1.94 | 3.53 | 55.58 |
| en | branch be662847 | 781 | 62.06 | 164.86 | 2.49 | 60.07 | 58.94 |
| en | developB | 780 | 57.30 | 65.65 | 1.90 | 2.56 | 55.39 |

English replayed after the first branch run, which hit a host load spike (81 taps over 100 ms, sentences 9 to 18), alternating:

| lang | run | taps | down→text p50 (ms) | p95 (ms) | up→text p50 (ms) | p95 (ms) | down→up p50 (ms) |
|---|---|---:|---:|---:|---:|---:|---:|
| en | branch be662847, 2nd | 780 | 57.40 | 65.51 | 1.94 | 2.95 | 55.38 |
| en | develop, 3rd | 780 | 57.28 | 65.64 | 1.94 | 2.54 | 55.26 |
| en | branch be662847, 3rd | 780 | 57.18 | 65.51 | 1.92 | 2.73 | 55.26 |
