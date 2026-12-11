# Proof for PR #521 (issue #520)

Models download screen: « Le téléchargement continue si vous quittez l'app. » / "The download continues if you leave the app." while downloading, as the onboarding says, because the download does continue in the background.

## Setup

- Emulator `dictus_api35` (Android 15, x86_64), started with `-memory 6144` (MemTotal 6072168 kB) so Parakeet 0.6B v3 is offered, headless, cold boot.
- Debug build with `-Pdictus.emulatorAbi=true`, playstore flavor, sherpa-onnx x86_64 libraries from `tools/fetch-sherpa-onnx-x86_64.sh`.
- develop: `bf08f926` (`versionName=1.5.0-338-gbf08f926`). This PR: `fab542f8` (`versionName=1.5.0-339-gfab542f8`).
- Logcat: `adb logcat -v threadtime -T <now>`, never cleared. The excerpts keep Dictus, WorkManager and activity lines.
- "Home" is the launcher's `NexusLauncherActivity` coming to front (`ActivityTaskManager: START ... category.HOME`); `dumpsys activity activities` showed it as `topResumedActivity` while Dictus was away.

## 1. develop: the download continues, the screen says the opposite

[logcat-develop-excerpt.txt](logcat-develop-excerpt.txt)

| Time | Event |
|---|---|
| 21:29:56.155 | `ModelInstallWorker: Model install started for parakeet-tdt-0.6b-v3` (tap « Télécharger » in Models) |
| 21:30:02 | [develop-fr-downloading-stay.png](develop-fr-downloading-stay.png): « Restez sur cette page, ne quittez pas l'application. » |
| 21:30:21.655 | `phase : downloading, percent : 16` |
| 21:30:22.173 | `START ... category.HOME ... NexusLauncherActivity` ([develop-launcher-after-home.png](develop-launcher-after-home.png)) |
| 21:30:41.990 | `percent : 40` |
| 21:31:07.920 | `percent : 68` |
| 21:31:35.943 | `Model install phase verifying` |
| 21:31:37.799 | `Model install succeeded for parakeet-tdt-0.6b-v3 in 101645 ms`, `Worker result SUCCESS` |

Dictus never came back to front in that window. QEMU's hang detector then killed the emulator under host load (21:32:34), before the return to the app could be captured; that return is shown on this PR's build below.

## 2. This PR, French: new line, leave, come back

[logcat-fix-excerpt.txt](logcat-fix-excerpt.txt)

| Time | Event |
|---|---|
| 21:59:21.694 | `Model install started for parakeet-tdt-0.6b-v3` (tap « Télécharger » in Models) |
| 21:59:35 | [fix-fr-downloading.png](fix-fr-downloading.png): 20 %, « Le téléchargement continue si vous quittez l'app. » |
| 21:59:36.975 | `START ... category.HOME` ([fix-fr-launcher-after-home.png](fix-fr-launcher-after-home.png)) |
| 21:59:48 → 22:00:15 | `percent : 28` … `percent : 76`, Dictus in the background |
| 22:00:17.354 | `START ... dev.pivisolutions.dictus/.MainActivity` (back to Dictus) |
| 22:00:20 | [fix-fr-after-return.png](fix-fr-after-return.png): 84 %, 562 Mo sur 670 Mo, same screen |
| 22:00:30.457 | `phase verifying`: [fix-fr-preparing-stay.png](fix-fr-preparing-stay.png) « Préparation pour ce téléphone » + « Restez sur cette page, ne quittez pas l'application. » (unchanged) |
| 22:00:33.207 | `Model install succeeded ... in 71514 ms`, `Worker result SUCCESS` |
| | [fix-fr-loading-stay.png](fix-fr-loading-stay.png): « Chargement du modèle » + « Restez sur cette page… » (unchanged) |

## 3. This PR, English

App language set to English (`cmd locale set-app-locales dev.pivisolutions.dictus --locales en`), Base from Models.

| Time | Event |
|---|---|
| 22:01:17 | `Model install started for base` |
| 22:01:21 | [fix-en-downloading.png](fix-en-downloading.png): 38 %, "The download continues if you leave the app." |
| 22:01:22.989 | `START ... category.HOME`; `percent : 45` |
| 22:01:24 → 22:01:31 | `percent : 50` … `percent : 85`, Dictus in the background |
| 22:01:31.413 | back to Dictus |
| 22:01:33.548 | `Model install succeeded for base in 15951 ms` |
| | [fix-en-after-return-loading-stay.png](fix-en-after-return-loading-stay.png): "Loading the model" + "Please stay on this page and do not leave the app." (unchanged) |

Afterwards the AVD was put back as found: app language French, Tiny active, Base and Parakeet 0.6B v3 deleted.
