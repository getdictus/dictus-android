# #154: Parakeet 0.6B v3 install time on develop `bf08f926`

Measured on 2026-12-11. No app code was changed.

## Result

**There is no extraction anymore.** Since #327, Parakeet 0.6B v3 is `ModelSource.Files` (`ModelManager.kt:241`). Its 4 files come from HuggingFace at a pinned revision and go through `installFiles` → `installStaged` (`ModelDownloader.kt`): download, then a size and SHA-256 check, then a rename. The tar.bz2 path (`installArchive`, `extractTarBz2`) is left only for Parakeet 110M. Across both takes the app logged 0 `Extract*` lines and no `extracting` phase. The worker's phases were `downloading` → `verifying` and nothing else.

| | Take 1: onboarding | Take 2: Modèles |
|---|---|---|
| Started by | « Continuer » on the language step | « Télécharger » on the Parakeet 0.6B v3 card |
| Download, 4 files, 670,478,772 B | **78.2 s** (encoder 76.3 s), ~8.6 MB/s | **67.3 s** (encoder 65.2 s), ~10.0 MB/s |
| SHA-256 check, 4 files | **2.0 s** (`2016 ms`) | **2.1 s** (`2083 ms`) |
| Extraction | **none** | **none** |
| Install, request → `Model install succeeded` | **80.3 s** (worker: `80200 ms`) | **69.4 s** (worker: `69418 ms`) |
| Load, `Active model changed` → `Engine prewarm complete` | 61.3 s (outlier, see below) | **8.8 s** |
| **Total, request → ready** | **141.7 s** | **78.2 s** |

**What the user waits for during onboarding is the install: 80 s in take 1.** The model step passes on as soon as the files are on disk. The load then runs in the background (`DictationService` prewarms on the change of active model), and the user is already on the microphone step. Before, on the Pixel 4, the extraction alone took 204.5 s on 2026-11-05 (log below), 211 s in #148 and 450.6 s in the field report in #154.

### Take 1 load is not representative
In take 1 the load took 61.3 s. During it, the whole app froze for about 40 s: `Choreographer: Skipped 2381 frames` at 21:03:33 and `Davey! duration=39733ms`. The guest's lowmemorykiller killed two WebView processes at 21:02:52 (`system-kills.log`), and the host's swap was full (8191 of 8191 MB used). The 6 GB guest that the RAM gate needs does not fit beside the other sessions on this 12 GB machine. Take 2 ran in the same emulator session, with no frame skipped and no kill, and loaded in 8.8 s. On the Pixel 4 the same load took 3.4 s (log below) and 5.35 s in #148.

## Pixel 4 estimate (not a measurement, the Pixel was not touched)
From Pierre's `dictus.log` of 2026-11-05 (`proofs/330/pierre-voice-20261111/dictus.log`, lines 7-41). That install still used the archive: 487,170,055 B downloaded in 35.8 s (13.6 MB/s), `Extraction took 204547 ms`, `Verification took 465 ms ... (4 files)`, prewarm 3.4 s, `Model install succeeded ... in 240954 ms`. The check was the same then: `ModelIntegrity` has not changed since `9eac524d` (2026-10-23).

- Download: 670.5 MB at 13-15 MB/s is about **45-50 s**. Measured on the Pixel 4 Wi-Fi in that log and in #304; it depends on the connection.
- SHA-256 check: about **0.5 s**. The same 4 files took 465 ms on the Pixel, right after they were written, as here.
- Extraction: **0 s**, against 204.5 s before.
- Load: **3.4-5.4 s**, in the background.
- **About 50 s of install in onboarding, against 241 s on the same phone before #327.**

## Method
- Worktree `docs-154-measure` fast-forwarded to `origin/develop` `bf08f926`. `flock /tmp/dictus-gradle.lock ./gradlew :app:assembleDebug -Pdictus.emulatorAbi=true`, with sherpa-onnx v2.0.1 x86_64 libraries from `tools/fetch-sherpa-onnx-x86_64.sh`. Installed APK: `playstore` debug, `versionName=1.5.0-338-gbf08f926`, `primaryCpuAbi=x86_64`, sha256 in `apk-sha256.txt`.
- AVD `dictus_api35` (android-35 google_apis x86_64, 1080x2280, 440 dpi), started with `-memory 6144 -no-snapshot-save -no-window -no-audio`. The AVD files were not modified. `MemTotal` is 6,072,180 kB, so the 6 GB rule recommends Parakeet with no override. The emulator was started under `flock /tmp/dictus-gradle.lock` and held it until `emu kill`, after the emulator lock (`lock.sh`).
- Take 1: `pm clear`, app locale `fr`, then onboarding: « Commencer », « Continuer » on the language step (the download starts here), notifications allowed, Dictus keyboard selected, model step, microphone step « Pas maintenant », « C'est prêt » screen, Home.
- Between the takes: Tiny downloaded from Modèles (it became active, so Parakeet could be deleted), then Parakeet 0.6B v3 deleted by swiping its card, « Supprimer », « Supprimer ». Its directory was gone from `files/models/`.
- Take 2: Modèles, « Télécharger » on Parakeet 0.6B v3, then Home.
- Times come from one `adb -s emulator-5554 logcat -v threadtime` capture of the whole session. Logcat was never cleared. The device clock was about 1 s behind the host (`taps.txt`).
- **This emulator is not a Pixel 4.** x86_64 on a shared host CPU, swiftshader, and a host short of memory. The download times depend on this machine's connection and on HuggingFace's CDN at that moment, not on the app.

## Files
- `take1-app.log`, `take2-app.log`: the app's lines for each take, with timestamps (install, downloader, worker, prewarm, frame stalls).
- `system-kills.log`: the guest's lowmemorykiller kills during take 1.
- `take1-1-onboarding-download.png`: onboarding model step at 91 %.
- `take1-2-onboarding-cest-pret.png`: « C'est prêt ».
- `take1-3-home-ready.png`, `take2-2-home-ready.png`: Home, active model « Parakeet 0.6B v3 » with the green check (the ready screen).
- `take2-1-models-download.png`: the same wait screen opened from Modèles, at 71 %.
- `taps.txt`: host and device times of the tap that started each take.

## Side observation (not part of #154)
The wait screen gives opposite advice depending on where it was opened. From onboarding: « Le téléchargement continue si vous quittez l'app. » From Modèles: « Restez sur cette page, ne quittez pas l'application. » Both installs run in the same WorkManager worker (`ModelInstallWorker`).
