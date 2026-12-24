# PR #581: device layout audit (#339)

App: debug build of `develop` `9824ed37a0c7883365212a0a238fa8bc8f57d40b`. Captured on 2026-12-24 on the emulator, French UI. Report: [`docs/audit/339-device-layout-audit.md`](https://github.com/getdictus/dictus-android/blob/audit/339-layout-audit/docs/audit/339-device-layout-audit.md).

| Profile | Contact sheet | Captures and `metrics.jsonl` |
| --- | --- | --- |
| `petit55` | [petit55.jpg](petit55.jpg) | [petit55/](petit55) |
| `budget65` | [budget65.jpg](budget65.jpg) | [budget65/](budget65) |
| `std61` | [std61.jpg](std61.jpg) | [std61/](std61) |
| `grand67` | [grand67.jpg](grand67.jpg) | [grand67/](grand67) |
| `ratio21` | [ratio21.jpg](ratio21.jpg) | [ratio21/](ratio21) |
| `police` | [police.jpg](police.jpg) | [police/](police) |
| `fold-ferme` | [fold-ferme.jpg](fold-ferme.jpg) | [fold-ferme/](fold-ferme) |
| `fold-ouvert` | [fold-ouvert.jpg](fold-ouvert.jpg) | [fold-ouvert/](fold-ouvert) |
| `tab8` | [tab8.jpg](tab8.jpg) | [tab8/](tab8) |
| `tab11` | [tab11.jpg](tab11.jpg) | [tab11/](tab11) |

File names: theme (`sombre` dark, `clair` light), number, screen, orientation (`paysage` landscape). `defile` is the same screen scrolled. In `metrics.jsonl`, the lines with `pitch` hold the keyboard's measurements in dp.

Dates and times on the captures are the emulator's. The conversation « 5554 » is a test number.

`std61` has no landscape capture of the wait for the model: the download ended first.

« BOnj » check on `std61`, five runs per pause between the first two letters: 0 s gave 2 wrong capitals, 0.3 s, 1 s and 3 s gave none.
