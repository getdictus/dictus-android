---
name: verify-dictus-android
description: Verify the Dictus Android app (dev.pivisolutions.dictus — the app, its Dictus keyboard IME and the dictation service) on Pierre's physical Pixel 4 over USB, driven with Argent — build and install the debug APK without losing data, check the device is worth driving, drive a mapped feature by its French labels, capture evidence outside the repo, clean up. Use when a change to app/, ime/ or core/ has to be seen working on the real phone rather than in unit tests, when a feature of features/README.md must be exercised, or when the screen map needs new captures.
---

# Verify Dictus on the Pixel

Five steps, always in this order: **Launch → Doctor → Drive → Evidence → Cleanup**. Helpers live in `helpers/` and run from the repository root. The phone is Pierre's own Pixel 4 (serial `99071FFAZ00EBN`, LineageOS, French): it holds his models, settings and notes. There is no second device and no way to run two instances side by side, so the run is serialized by a lock and **never** wipes or uninstalls anything.

Read first: `features/README.md` maps every user feature to its recipe, `features/screens.md` every screen. A pass here proves the debug build on this phone, nothing more.

**One driver at a time.** Argent (the `mcp__argent__*` tools, or `argent run <tool>` on the CLI) is the only UI driver. Its `describe` runs `uiautomator dump`, which needs UiAutomation for itself: never run mobile-mcp, Maestro, Appium or a hand-made `uiautomator dump` alongside it. mobile-mcp is removed from this machine; do not reinstall it.

## Test tiers

Pick the lowest tier that can prove the change. Each tier proves what the one above it cannot. The PR body names the tier used and what was left to the next one.

| Tier | Who and where | Proves | Does not prove |
| --- | --- | --- | --- |
| 1. Emulator | An agent on the AVD `dictus_api35` | UI, navigation, keyboard and IME, lifecycle, rotation, dictation from a WAV clip through the virtual microphone | A real microphone, real timings |
| 2. Pixel 4, Andy | Andy with this skill on `99071FFAZ00EBN` | Real microphone, permissions, notifications, transcription time with Tiny, Base, Small Q5 and Parakeet 0.6B v3 | A real voice, text quality, keyboard feel |
| 3. Pixel 4, Pierre | Pierre, in a batch device test | Real voice, text quality, keyboard feel in real apps | Phones faster than the Pixel 4 |
| 4. Out of reach | Nobody | Nothing | Whisper models larger than Small Q5 |

**1. Emulator.** This is the default tier for every PR and for ship-issue agents. One emulator runs at a time, and the agent that drives it holds a lock, as on the Pixel. It covers the UI, navigation, the Dictus keyboard in a real text field, activity and service lifecycle, rotation, and dictation fed by a WAV clip instead of the microphone. The x86_64 debug build (opt-in, #147), the virtual microphone that plays the clip and the emulator lock (#149) are in place: see Emulator tier below.

**2. Pixel 4, driven by Andy.** Use the steps below: Launch, Doctor, Drive, Evidence, Cleanup. This tier proves what needs the real hardware:

- the microphone opens and closes: `DictationService started foreground with ACTION_START`, then `Recording cancelled, samples discarded` or `Dictation inserted: d=…, length=…, committed=true` (see Drive);
- `RECORD_AUDIO` is granted (Doctor) and the service runs in the foreground; notifications are denied for Dictus on this Pixel, so the proof is « 1 appli est active » in Quick Settings, not the notification;
- transcription time with Tiny, Base, Small Q5 and Parakeet 0.6B v3: `Transcription finished: engine=…, durationMs=N` is the engine call alone, and the `t+=` of `Dictation inserted` is the whole path from the mic tap (#112). The Pixel 4 is the performance floor: a model too slow on it is too slow for Dictus.

Andy's voice is not a test input. The room noise proves that the chain runs, not that the text is right.

**3. Pixel 4, Pierre.** Pierre checks what only a person can judge: dictation with his own voice in French and in other languages, the quality of the text, and how the keyboard feels in his own apps. A PR that touches this tier carries the `needs-physical-test` label (see `docs/agents/physical-test-label.md`: the label is added by path, and only Titus removes it after Pierre validates). It is not merged before Pierre has tested it in a batch device test.

Batch device tests follow the shared `batch-device-test` skill (proposed in Pivii/skills#20, not merged yet). Pierre replies per PR with `#<num> OK` or `#<num> KO: <what failed>`.

Before each batch, once the phone is connected and before the first install, enlarge the logcat ring buffer so the Dictus lines survive the whole batch (the default buffer was too small during the #144 + #147 batch and the app's logs were lost):

```bash
adb -s 99071FFAZ00EBN logcat -G 16M     # per buffer; check with: adb -s 99071FFAZ00EBN logcat -g
```

The size holds until the phone reboots: run it again after a reboot.

**4. Out of reach.** Pierre has no phone more recent than the Pixel 4. `small` and `medium-q5_0` cannot be validated on the phones they are meant for. A PR that changes them says "not tested on a recent phone". `parakeet-tdt-0.6b-v3` is not in this tier: it is gated at 6 GB of RAM, like iOS (#148), so it runs on the 6 GB Pixel 4 and is measured in tier 2. Onboarding installs Parakeet v3 from 6 GB of RAM (so on the Pixel 4) and, below 6 GB, Base, or Tiny on a CPU without ARMv8.2 `fphp` (`ModelCatalog.recommendedModelKey`, `SocClass`, #309); a phone below 6 GB sees `Nécessite 6 Go de RAM ou plus` on Parakeet 0.6B in Modèles; `DEFAULT_KEY` (`tiny`) is only a fallback when no model is active.

## Launch

Take the Pixel lock first. Other threads install APKs on the same phone; the lock is the only thing that keeps two of them from installing over each other.

**The lock belongs to a session, not to a name.** `lock.sh acquire` enters only when `/home/pierre/Dev/dictus-proofs/.pixel-lock` does not exist (atomic `mkdir`), and writes a token unique to this session (pid + epoch ms + random) both in the lock's `owner` file and in the session directory `…/verify-dictus-android/sessions/<session>/token`. The session is this checkout (its basename plus a hash of its full path); two agents sharing one checkout must each export a distinct `DICTUS_VERIFY_SESSION`. `launch.sh` and `doctor.sh` refuse a lock whose token is not this session's; `lock.sh release` (and `cleanup.sh`) release only that token's lock and print the owner otherwise. The optional label after `acquire` is informative only.

```bash
H=.claude/skills/verify-dictus-android/helpers
$H/lock.sh acquire                # waits (takes it 1 to 2 s after its release, max 30 min) while another session holds it
$H/lock.sh status                 # free / held by this session / held by another session: token=… session=…
$H/launch.sh                      # build + install -r + IME + launch
$H/launch.sh --no-build           # same, reusing app/build/outputs/apk/libre/debug/app-libre-debug.apk
```

**A lock left by an interrupted acquire.** `acquire` gives the lock back when it cannot write its owner or its token. Killed between `mkdir` and those writes, it leaves a lock no session can release. An emulator lock is then taken over by the stale rule. A Pixel lock is never removed automatically: do it by hand, only when all of this holds.

1. The lock is orphaned: `owner` is missing or empty, or the `token` file of the session it names (`…/verify-dictus-android/sessions/<session>/token`) does not hold its token. Any other lock belongs to a live session: leave it.
2. That state has lasted for several minutes (`ls -la --time-style=full-iso /home/pierre/Dev/dictus-proofs/.pixel-lock`) and note which folder you are looking at: `stat -c %i:%Y /home/pierre/Dev/dictus-proofs/.pixel-lock`. Nobody is inside the guard: `flock -n /home/pierre/Dev/dictus-proofs/.pixel-lock.flock true` succeeds.
3. The owning session is idle. With an owner line, ask that session. Without one, ask the sessions whose folder under `sessions/` changed at about the lock's time, and Pierre.
4. The phone is idle: twice, one minute apart, `adb -s 99071FFAZ00EBN shell dumpsys activity activities | grep topResumedActivity` shows the same screen, and `adb -s 99071FFAZ00EBN shell dumpsys package dev.pivisolutions.dictus | grep lastUpdateTime` is older than the lock.

Then remove it under the guard. The command looks again: it only removes the state you checked, never a lock taken meanwhile.

```bash
cd /home/pierre/Dev/dictus-proofs
# no owner, or an empty one (put the inode:time you noted in step 2):
flock -w 30 .pixel-lock.flock sh -c '[ "$(stat -c %i:%Y .pixel-lock)" = "$1" ] && [ ! -s .pixel-lock/owner ] && rm -f .pixel-lock/owner && rmdir .pixel-lock' _ '<inode:time>'
# an owner whose session never got its token (put the token you read in step 1):
flock -w 30 .pixel-lock.flock sh -c 'grep -qx "token=$1" .pixel-lock/owner && rm .pixel-lock/owner && rmdir .pixel-lock' _ '<token>'
```

`launch.sh`, in order:

1. Refuses to run without **this session's** lock, without the phone (`adb devices`), or if the phone is locked (`dumpsys window`: `isKeyguardShowing=true` or `mDreamingLockscreen=true`). **Never unlock the phone**: run `cleanup.sh` (it releases the lock even without a run), stop, report.
2. Creates the run directory `/home/pierre/Dev/dictus-proofs/verify-dictus-android/<YYYYMMDD-HHMMSS>-<sha>/`, writes the session token in its `run.env` and points the session's `run` file at it (`<token> <run-dir>`): helpers resolve only a run carrying the current token, so they never touch another session's run or an older one.
3. `tools/init-submodules.sh` (whisper.cpp from the main clone's objects, or the normal fetch) then `scripts/heavy.sh ./gradlew assembleLibreDebug`, the GitHub flavor (#2) (it waits for the machine lock, which is free again before the install; log in `build.log`; ~1 min warm, longer cold: whisper.cpp is compiled by CMake).
4. `adb install -r app-libre-debug.apk` — **`-r` keeps the data. Never `adb uninstall`, never `pm clear`.** The debug keystore is shared with hermesbot, so the install updates in place.
5. Saves the settings snapshot as `prefs-before.digest`: key names and the sha256 of each value, never a value; volatile keys (last transcription, timestamps) are skipped.
6. Makes `dev.pivisolutions.dictus/.ime.DictusImeService` the default IME (`ime enable` + `ime set`) only if it is not already, and writes the previous IME to `run.env` for Cleanup.
7. `am start -W -n dev.pivisolutions.dictus/.MainActivity`.

**Ready means** the process is alive (`pidof`), `MainActivity` is the resumed activity, and the pid is unchanged 3 s later (an app that crashes on start fails here). Last line on success, the only one to rely on:

```
READY serial=99071FFAZ00EBN run=/home/pierre/Dev/dictus-proofs/verify-dictus-android/<run-id> pid=<pid> version=1.2.0-17-g44a3cd6 apk_sha=<16 hex>
```

Then confirm with Argent that the first screen is usable: `mcp__argent__describe` (udid `99071FFAZ00EBN`) lists the bottom tabs `Accueil`, `Modèles`, `Réglages` (onboarding completed) or `Commencer` (fresh install, onboarding step 1).

## Doctor

```bash
.claude/skills/verify-dictus-android/helpers/doctor.sh             # this worktree's run
.claude/skills/verify-dictus-android/helpers/doctor.sh <run-dir>   # a given run
```

Read-only: installs, taps and changes nothing. One `OK` / `WARN` / `FAIL` line per check, then `DOCTOR OK` or `DOCTOR FAIL <n>` (exit 1):

- `adb` and `argent` present; Pixel connected; **unlocked**; locale `fr-FR` (the labels below are French).
- The `.pixel-lock` is held **by this session** (FAIL if free or held by another session's token).
- `settings:` the harmless ones only (`active_model`, `transcription_language`, `keyboard_language`, `keyboard_layout`, `keyboard_mode`, `theme`): what the run must leave as it found them. Never the last transcription.
- Dictus installed (`versionName`, `lastUpdateTime`) and **the installed APK is this run's build** (sha256 of the on-device `base.apk` against `apk_sha` in `run.env`; reading 170 MB takes ~20 s).
- Dictus is the default IME; `RECORD_AUDIO` granted; the process runs; `files/dictus.log` readable with `run-as` (debug build only); which models are in `files/models` (none = the keyboard mic opens « Modèles », the app's recorder answers « Aucun modèle vocal »).
- No other UI driver: no long-lived `uiautomator`/Appium/Maestro on the phone, no `mobile-mcp`/Maestro/Appium on the host.

Run it after Launch and again before Evidence. A `FAIL` stops the run: fix it or report it, never drive past it.

## Drive with Argent

Device id for every call: `99071FFAZ00EBN`. Coordinates are normalized 0–1, taken from the tree that each interaction returns (`describe` when no fresh tree is at hand). Never guess them from pixels.

```text
mcp__argent__describe        { udid }                                  # tree with labels + frames
mcp__argent__gesture-tap     { udid, x, y }                            # centre of a frame from that tree
mcp__argent__await-ui-element{ udid, condition: "visible", selector: { text: "Réglages" }, timeoutMs: 8000 }
mcp__argent__keyboard        { udid, text: "…" }                       # types through adb, NOT through the Dictus keys
mcp__argent__screenshot      { udid }                                  # may show the previous frame: prove with evidence.sh
```

CLI equivalent: `argent run describe --udid 99071FFAZ00EBN`.

**Handles.** The app sets no `resource-id` (Compose without `testTagsAsResourceId`), so the stable handles are the French texts and content descriptions below, as Argent's tree shows them on the Pixel (seen 2026-10-20). Select by `text` (case-insensitive substring); prefer the longest unique label. A settings row is one node whose label joins title and value with ` / `.

| Where | Handles (FR device, as listed by `describe`) |
| --- | --- |
| Bottom tabs | `Accueil`, `Modèles`, `Réglages` |
| Accueil | `Modèle actif`, the model name (`Small Q5`), `Nouvelle dictée`; `Dernière transcription` + `Copier` only after a dictation |
| In-app recording | `Retour`, the timer `0:06`, `Arrêter`, `Toucher pour arrêter`; then `Transcription en cours…`, its timer `0:12`, past the threshold `Modèle lent : essayez un modèle plus léger dans Modèles` (log `Slow transcription hint shown`, #309), `Résultat` + `Copier` |
| Modèles | `Téléchargés`, `Disponibles`, card names `Tiny` `Base` `Small` `Small Q5` `Medium` `Parakeet 110M` `Parakeet 0.6B`, badges `WK` / `NV`, `Actif`, `Télécharger`, `Anglais uniquement`, `Nécessite 6 Go de RAM ou plus` (below 6 GB only), `Stockage utilisé : …` |
| Réglages | `Réglages` (title), `Transcription`, `Langue / Automatique`, `Clavier`, `Langue du clavier / …`, `ABC` / `123` (segment), `Retour haptique`, `Sons du clavier`, `Sons`, `Suggestions`, `Correction automatique`, `Voir les mots appris`, `Réinitialiser les mots appris`, `Apparence`, `Thème / Sombre`, `Langue de l'interface / Automatique`, `À propos`, `Version`, `GitHub`, `Politique de confidentialité`, `Conditions d’utilisation`, `Licences`, `Debug Logs`, `Exporter les logs de débogage` |
| Picker menus | options anchored to the row, the current one with ✓; system back dismisses without choosing |
| Sons | `Retour`, `GÉNÉRAL`, `Activer les sons`, `Volume`, `Les sons respectent le mode silencieux du téléphone.`, `SONS PAR ÉVÉNEMENT`, `Début / Electronic 01F`, `Fin / …`, `Annuler / …` (`[disabled]` while « Activer les sons » is off); in a list `Electronic 01F / Sélectionné` |
| Onboarding (code only, not seen) | `Commencer`, `Autoriser le micro`, `Pas maintenant`, `Continuer`, `Ouvrir les paramètres`, `Sélectionner Dictus`, `ABC` / `123`, `Télécharger`, `Réessayer` |

**The Dictus keyboard is fully in Argent's tree** (its own `ComposeView` at the bottom of the screen, above the app's nodes): each key is a `StaticText` with its label (`a`…`m`, `⇧`, `'`, `⌫`, `123`, `😊`, `espace`, `retour` (an ↵ icon on screen, the word is its label, #280); `Leertaste` / `Eingabe` when the keyboard language is DE), the single top bar (#139) holds ☰ `Menu du clavier` on the left (tap cycles the keyboard language FR→EN→ES→DE, which the space bar shows; long-press opens Dictus Réglages without tabs) and the mic `Microphone` on the right (always enabled, #247); in between, by priority, a grey notice, the undo pill `Annuler l’insertion de la dictée`, or the suggestions as three `View`s labelled with the words, each of which takes ☰'s place. While recording: `Annuler la dictée` (✕, cancel), `Terminer la dictée` (✓, insert), glass pills with icons (#239), the timer `00:05`, `En écoute…`, `Réglages` (opens the system keyboard picker). The emoji page (#192) shows the category name in capitals, the emoji as `View "😀"`, and the bar `ABC`, `Rechercher un emoji`, the category buttons by name (`Récents`, `Smileys`, `Personnes`…) and `Effacer`; its search mode adds `Effacer la recherche` and the mini keys (`a`…`z`, `⌫`, `espace`). Tap the centre of a key's frame.

**The tree can lag.** `describe` returned with an action sometimes shows the screen *before* the action (seen after taps on Sons, after scrolling Modèles, after a sub-screen's back). Give the step `delayMs: 1000` in `run-sequence`, or call `describe` again, and compare with the screenshot before tapping. Returning from a sub-screen can restore Réglages at a different scroll offset: re-read the frames, never reuse old ones.

**Text fields to type into.** The notes app on the Pixel is Simple Notes (`dev.dettmer.simplenotes`). Create a scratch note (`Nouvelle note` → `Note textuelle`), type in `Titre`, never open one of Pierre's notes (keep the « bonjour » notes untouched). Delete it at the end: `Plus d'options` → `Supprimer` moves it to the bin; then `Paramètres` → `Corbeille` → `Supprimer la note définitivement` on **your** note only (other threads' test notes may be there too) → `Supprimer définitivement`.

**Logs that prove an action** (Timber, logcat lines of the Dictus app selected by its uid, so they survive a restart; `helpers/log.sh`):

| Action | Line (regex) |
| --- | --- |
| Recording started (keyboard mic or Nouvelle dictée) | `DictationService started foreground with ACTION_START` |
| ✕ in the keyboard | `Recording cancelled, samples discarded` (service), between `AudioRecord cancelled, samples discarded` and the IME's `Recording cancelled` |
| ✓ in the keyboard | `Recording stopped: samples=\d+`, then `Transcription finished: engine=`, then `Dictation inserted: d=\w+, length=\d+, committed=true` (never the text) |
| Undo pill (« Annuler ») | `Dictation undone: length=\d+` or `Dictation undo refused` |
| Model warm-up | `Engine prewarm complete for model=…` / `Engine prewarm skipped` |

```bash
H=.claude/skills/verify-dictus-android/helpers
M=$($H/log.sh mark)                          # device epoch with ms (e.g. 1792525951.295): assert only on what follows
$H/log.sh wait 'Recording cancelled' 15 "$M" # prints the line, exit 1 after 15 s
$H/log.sh since "$M"                         # everything Dictus logged since the mark
```

**The recipe this skill is proven on** — `dictation.cancel` from the keyboard, 2026-10-20, runs `20261020-215152-0f15824` and, with the session lock and value-free settings check, `20261020-223327-b2ecc45`:

```bash
H=.claude/skills/verify-dictus-android/helpers
$H/lock.sh acquire && $H/launch.sh && $H/doctor.sh
# Argent: launch-app dev.dettmer.simplenotes → tap « Nouvelle note » → « Note textuelle » (Titre focused, keyboard up)
$H/evidence.sh 01-dictation.cancel-keyboard-before
M=$($H/log.sh mark)
# Argent: tap the centre of « Microphone »
$H/log.sh wait 'ACTION_START' 15 "$M"
$H/evidence.sh 02-dictation.cancel-recording "$M"
# Argent: tap the centre of « Annuler la dictée » (✕)
$H/log.sh wait 'Recording cancelled, samples discarded' 10 "$M"
$H/evidence.sh 03-dictation.cancel-after "$M"
# Argent: describe → TextField "Titre" has no value; then delete the scratch note
$H/cleanup.sh                   # then mcp__argent__stop-all-simulator-servers {devices:["99071FFAZ00EBN"]}
```

Every other feature's recipe is in `features/<id>.md`, under "Driving it with Argent".

Rules that hold for every feature:

- **Do not change Pierre's settings**, or put them back exactly: transcription `Langue` stays `Automatique`, the active model stays the one Doctor reported, theme, keyboard language and layout unchanged. Open a picker only to capture it, then close it without choosing (system back).
- **Never download a model** unless the task needs one (Tiny is 75 MB; Medium and Parakeet 0.6B are over 500 MB). Never delete one.
- A dictation records the room through the phone's microphone. Cancel (`✕`) proves the chain without a transcript; a `✓` inserts whatever was heard.
- The keyboard only appears over a focused text field of another app; it is never in Dictus's own tree.
- **Never tap the nav bar's keyboard button** (`Changer le mode de saisie`, bottom right while a keyboard is up): a tap switches straight to the next keyboard (AOSP) and changes Pierre's default IME. Long-press it (`gesture-custom` Down, 900 ms, Up) to get the picker; if it happened, `adb -s 99071FFAZ00EBN shell ime set dev.pivisolutions.dictus/.ime.DictusImeService`.
- **« Nouvelle dictée » starts recording at once**, and `Retour` leaves the screen without stopping it (the service keeps the mic; seen 2026-10-20). Stop it with `Arrêter` (that transcribes the room and writes « Dernière transcription ») or, to discard, Quick Settings (swipe down twice) → `1 appli est active` → Dictus `Arrêter`, which stops the app process.
- Notifications are **denied** for Dictus on this Pixel: the recording notification never shows; the running service appears only as « 1 appli est active » in Quick Settings.
- Before changing the keyboard language, read it: Doctor's `settings:` line (`keyboard_language=…`) or Réglages → `Langue du clavier / …`. On 2026-10-20 it was DE. Cycle a full turn (4 taps) when you change it for a capture, and check Doctor's line again afterwards.

## Evidence

```bash
H=.claude/skills/verify-dictus-android/helpers
$H/evidence.sh 01-before            # screenshot only
$H/evidence.sh 02-after "$M"        # screenshot + every Dictus log line since the mark
$H/screen.sh kbd.recording          # a screen for the map: screens/kbd.recording.png in this skill
```

Everything for a run lands in `/home/pierre/Dev/dictus-proofs/verify-dictus-android/<run-id>/`, **never in the repository**:

| File | Written by | Content |
| --- | --- | --- |
| `report.txt` | all helpers | commit, branch, install, `READY`, each capture, `CLEANUP OK` |
| `run.env` | `launch.sh` | `PREV_IME`, `SERIAL`, `PID`, `APK_SHA`, `VERSION` |
| `build.log`, `install.log`, `am-start.log`, `00-launch.png` | `launch.sh` | build, install, first screen |
| `<name>.png` | `evidence.sh` | `adb exec-out screencap -p`, 1080×2280 |
| `<name>.log` | `evidence.sh` (with a mark) | Dictus logcat lines since the mark |
| `prefs-before.digest` / `prefs-after.digest` | `launch.sh` / `cleanup.sh` | per setting: key name + sha256 of its value (no value, volatile keys skipped), to prove settings were put back |
| `dictus.full.log` | `cleanup.sh` | the app's own `files/dictus.log` (privacy-safe: lengths, never text) |

Proof standards: drive the real user path (keys, buttons, the keyboard over a real app), not an internal setter or `am broadcast`; capture the screen **before** and **after** the action and the log line that proves it happened; check the side effect too (for a cancel: the field is unchanged; for an insert: the field holds the text). A screenshot without its log line is a picture, not a proof. Argent's `screenshot` can lag one frame: use `evidence.sh` (adb screencap) for the file you keep. Only screen-map captures (`screen.sh`, resized to 1140 px high and quantized with python3 PIL, < 300 KB) go in the repository, under `screens/`.

## Cleanup

```bash
.claude/skills/verify-dictus-android/helpers/cleanup.sh             # this session's run (if any), then its lock
.claude/skills/verify-dictus-android/helpers/cleanup.sh <run-dir>   # a run of this session (refused if its token is not ours)
```

Then stop Argent's services **for the Pixel only**: `mcp__argent__stop-all-simulator-servers { devices: ["99071FFAZ00EBN"] }` (CLI: `argent run stop-all-simulator-servers --devices 99071FFAZ00EBN`). Never call it without `devices`: one tool-server serves every agent on this machine.

With a run of this session, `cleanup.sh` copies `files/dictus.log` into it, writes `prefs-after.digest` and prints only `PREFS same` or `PREFS differ: <key names>` (never a value), and restores the IME that Launch replaced (if it replaced one). Then, run or no run (e.g. Launch refused because the phone was locked), it releases the lock **only if this session's token holds it**, ends with `CLEANUP OK run=…` and a `NEXT:` line reminding to stop Argent for the Pixel. It never uninstalls, never clears data, never kills a process by name, never deletes anything under `dictus-proofs/`. Delete your scratch note yourself before Cleanup. Run Cleanup after a failed run too, then check the evidence survived: `ls -la <run-dir>`.

## Emulator tier (x86_64 AVD)

For checks that do not need the real phone: the AVD `dictus_api35` (x86_64, API 35). The helpers above target the Pixel; on the emulator pass `-s emulator-5554` yourself. One emulator at a time on this 12 GB machine, and no build beside it: `emulator-mic.sh start` takes the machine lock of `scripts/heavy.sh` (`/tmp/dictus-gradle.lock`), then the emulator lock, always in that order, and holds both until the emulator has stopped.

**An emulator left running blocks every build of every project on this machine.** Build first, start, check, and stop as soon as the check is done, also when the install or the check failed. A session is cut after 30 min (below). A build that waits names the holder: `held by emulator-mic.sh (pid …, in <worktree>, since …)`. To rebuild, stop the emulator first.

The default debug build has **no x86_64 whisper/trie libs** (it compiles ARM only, like CI): the emulator installs it as x86_64 because AndroidX ships x86_64 libs, then whisper fails to load. `emulator-mic.sh build` adds the opt-in property (`-Pdictus.emulatorAbi=true`):

```bash
H=.claude/skills/verify-dictus-android/helpers
tools/init-submodules.sh        # fresh worktree: whisper.cpp, without downloading it again
$H/emulator-mic.sh build        # under heavy.sh by itself; stops Gradle also after a failed build
$H/emulator-mic.sh start 1      # never under heavy.sh or flock: it refuses. DICTUS_AVD=<name> for another AVD
$H/emulator-mic.sh install 1
# ... drive with Argent (udid emulator-5554), then at once:
$H/emulator-mic.sh stop 1
```

Always boot this way, also for a check without sound: an emulator started by hand (`emulator -avd …`, Argent's `boot-device`) holds no lock, and a build would start beside it. Gradle tasks that need the emulator (`connectedDebugAndroidTest`) would wait for the lock that the emulator holds: build the test APKs first, then run them with `adb shell am instrument`. Never remove another session's lock.

Release never contains x86_64 whisper/trie, with or without the property.

- **Use Tiny.** whisper on x86_64 is built for SSE4.2 only (the emulator CPU lacks AVX2/FMA): Tiny takes ~12 s for 3 s of audio; Small Q5 ~75 s.
- **Parakeet on the emulator needs `tools/fetch-sherpa-onnx-x86_64.sh` first** (#338). It puts sherpa-onnx's x86_64 libraries in `asr/src/emulator/jniLibs/` (not in git, sha256-checked), which the `-Pdictus.emulatorAbi=true` build then packages. Without them the build warns, and activating a Parakeet model ends in a failed engine (log `ParakeetProvider: sherpa-onnx native library unavailable on x86_64`), never in a crash. The 2 GB emulator is below Parakeet's RAM gate: add `-Pdictus.parakeetMinRamGb=1` (debug only). Transcription time, real voice and memory are still for the Pixel.

### Dictation from a WAV clip (virtual microphone)

A dictation can be checked on the emulator without the Pixel and without anyone speaking: `helpers/emulator-mic.sh` creates a PipeWire virtual microphone (`pw-loopback`: a sink `dictus_feed_N` whose sound comes out of a source `dictus_mic_N`), boots the AVD on it and plays a WAV clip into the sink.

```bash
H=.claude/skills/verify-dictus-android/helpers
A=.claude/skills/verify-dictus-android/fixtures/audio
$H/emulator-mic.sh build                       # ./gradlew assembleLibreDebug -Pdictus.emulatorAbi=true, then --stop
$H/emulator-mic.sh start 1                     # both locks, virtual mic, boot; last line: SERIAL emulator-5554
$H/emulator-mic.sh install 1                   # install -r, Dictus as IME, RECORD_AUDIO granted
# Argent on emulator-5554: Home → « Nouvelle dictée » (recording starts), then AT ONCE (< 1 s):
$H/emulator-mic.sh play $A/fr-bonjour-test.wav 1
# Argent: Stop → compare the text with $A/fr-bonjour-test.txt
$H/emulator-mic.sh stop 1                      # sync, emulator, virtual mic, both locks; safe to run twice
                                               # refused if another session holds the lock (--force)
$H/emulator-mic.sh status
```

- **Play the clip within a second of starting the recording.** Seen 2026-10-21 (#151), with `fr-bonjour-test.wav` among others: a clip played 5 s or more after « Nouvelle dictée » reached the host side of the virtual mic (`pw-record` on `dictus_mic_N` heard it) but the guest recorded silence: flat waveform, Tiny wrote « (musique) ». Played right after the tap, the same clip was transcribed. Cause not found yet: #156. A flat waveform while the clip plays means the take is lost: stop it and start again.
- Set Réglages → Transcription → Language to **Français** first. On `Automatic`, Tiny takes the synthetic voice for Japanese.
- `start` boots without `-no-window`: that flag selects `qemu-system-x86_64-headless`, whose PulseAudio driver is a stub in emulator 37.1.11 (« Could not init `pa' audio driver », the guest records silence). It uses the Qt binary with a hidden window (`-qt-hide-window`, `QT_QPA_PLATFORM=offscreen`), `PULSE_SOURCE=dictus_mic_N`, `-allow-host-audio`, the guest's speaker on a sink linked to nothing (`dictus_spk_N`, so its sounds do not loop into the mic through the default sink), gRPC with a token (Argent needs it), then `adb emu avd hostmicon`. It refuses to finish if `pa` failed.
- The Gradle property is named once, in `env.sh` (`DICTUS_EMULATOR_GRADLE_PROP`); `install` refuses an APK without `lib/x86_64`.
- **Offline fallback:** the clips in `fixtures/audio/` are synthesized French sentences (libespeak-ng, see its README), 16 kHz mono, each with its expected text in a `.txt` beside it.

**Clip source: `getdictus/dictus-test-voices`.** The real test clips live in that private repo, shared with iOS and desktop: `elevenlabs/<lang>/<lang>-NN-<slug>.wav` (16 kHz mono 16-bit PCM, 3 to 8 s; `-long-` clips 60 to 120 s) and `manifest.json`, whose `text` field is the expected text of each clip. Its `NOTICE` restricts them to internal Dictus testing and forbids redistribution outside that repo, so **never commit them here**. Fetch the clips you need with `gh` (needs read access to the private repo) into a directory outside the repository, read-only (no clone, no push):

```bash
# From the repository root. The function body is a subshell, so its `exit` never closes your
# shell. It downloads each path to a temp file and moves it into place only on success; on the
# first failure it removes the temp file, says so on stderr and returns 1. On success it prints
# the directory: $DICTUS_PROOFS/test-voices (env.sh), outside the repo, never committed.
fetch_test_voices() (
  source .claude/skills/verify-dictus-android/helpers/env.sh || exit 1
  V="$DICTUS_PROOFS/test-voices"
  for f in "$@"; do
    mkdir -p "$(dirname "$V/$f")" || exit 1
    tmp="$(mktemp "$V/$f.XXXXXX")" || exit 1
    if ! gh api -H 'Accept: application/vnd.github.raw' "repos/getdictus/dictus-test-voices/contents/$f" > "$tmp"; then
      rm -f "$tmp"
      echo "no access to getdictus/dictus-test-voices: use the espeak clips" >&2
      exit 1
    fi
    mv "$tmp" "$V/$f"
  done
  echo "$V"
)
V="$(fetch_test_voices NOTICE manifest.json elevenlabs/fr/fr-03-shopping.wav)"   # status 1: play $A/fr-bonjour-test.wav instead
jq -r '.clips[] | select(.file == "elevenlabs/fr/fr-03-shopping.wav") | .text' "$V/manifest.json"   # expected text
$H/emulator-mic.sh play "$V/elevenlabs/fr/fr-03-shopping.wav" 1
```

Without access to that repo (no `gh` login, offline), use the espeak clips above. The French short clips are `fr-01` (spoken punctuation: « virgule », « point »), `fr-02` (numbers), `fr-03` (plain sentence) and `fr-04` (« point d'interrogation »); start with `fr-03`. Unlike the espeak clips, they have no leading silence. Seen 2026-10-21 with Tiny on the emulator (#151): two takes of `fr-03` both stopped after « … des tomates et » (WER 50% and 71%), and the start was damaged too. Tiny on the clean clip gives the whole sentence, so the guest receives truncated audio: #156. Until it is fixed, an emulator dictation proves the chain (capture, waveform, a transcription comes back), not the text, and the long clips cannot be used.

**The emulator lock** is the Pixel lock's code (`lock.sh` with `DICTUS_LOCK_NAME=emulator`): atomic `mkdir`, a token unique to the session in `owner` and in the session's `token.emulator`, release by the owner only; `DICTUS_LOCK_NAME=emulator $H/lock.sh status` shows the owner. `start` adds these rules:

- It queues for the machine lock and for 4 GB of free memory, like any `heavy.sh` command (the message names the holder and since when). If a `qemu-system` that is not its own still runs, or another session holds the emulator lock, it gives the machine lock back and looks every 2 s; it queues again when they are gone, or as soon as someone else takes the machine lock. A Gradle daemon does not stop it: with the lock held no build runs, and the free memory was counted with the daemon there. 90 min in all; `DICTUS_EMU_WAIT_MIN=0` refuses at once. **Run `start` in the background: its wait blocks nobody**, as it holds neither lock meanwhile (one exception, in `heavy.sh`: when memory is short at the moment the machine lock comes, it is kept for 60 s at most).
- **A session lasts 30 min at most**, from the start of the emulator (`start` prints until when). Then it stops its own emulator and its virtual mic, gives back the emulator lock, then the machine lock. The next `install`, `play`, `status` or `stop` of that checkout says `session ended after 30 min: …`, and `emulator-mic/<N>/session.log` too. A check cut in the middle is lost: screenshots and logs already pulled stay on the host, an unfinished recording or replay does not. Run `start` again (it queues) and redo the check from its start. For a longer one, ask before: `DICTUS_EMU_MAX_MIN=60 … start 1`, 120 at most. Basis (2026-12-30, names and times under `dictus-proofs/`): 12 dated emulator logs span 1 to 8 min; bursts of evidence files (a new one after 20 min without a file, phone runs included) have a median of 2 min, 25 min at the 95th percentile, and 4 of 177 are over 30 min.
- The machine lock is held by `heavy.sh`, which runs `emulator-mic.sh session`, the parent of the emulator. When the emulator ends, stopped, crashed or killed, the session removes the virtual mic and the emulator lock, and the kernel frees the machine lock: no file to clean. The same happens when `start` is killed before the end of the boot. If the holder alone is killed, the machine lock is free at once and the kernel sends TERM to the emulator, which is gone a few seconds later. If the session alone was killed, run `stop`: only the emulator lock is left.
- A lock older than 45 min while no `qemu-system` and no `pw-loopback` runs is stale: `start` passes `DICTUS_LOCK_STALE_MIN=45` to `lock.sh acquire`, which removes it and prints its owner (age from the owner's `since=`, else the directory's mtime). Stale recovery, `mkdir` and the owner write run under one `flock` on `.emulator-lock.flock`, and the owner token is read again just before removal, so two sessions never take the lock at once and none removes a lock just taken. The Pixel lock has no stale rule.
- Every adb call of the boot loop and of `stop` has a time limit, so a stalled adb cannot keep the lock. When a process survives `stop`, it says so, exits 1 and keeps the lock and the pids: run it again.
- **Before it ends the emulator, `stop` runs `adb shell sync`**, 10 s at most. For Android the end of the emulator is a power cut: without the sync, an app installed or a file copied just before can be gone or empty at the next boot. If the sync fails or takes longer, `stop` goes on and prints `warn: 'adb shell sync' failed…`: at the next boot, compare the sha256 of what you installed or copied, not only its name. A session cut at its time limit does the same; its warning comes with the `session ended after …` line. An emulator that crashes or is killed gets no sync.
- `stop N` also cancels a `start N` of the same checkout that still waits or boots.
- `stop` refuses while another session holds the lock: it prints the owner and exits 1. `stop N --force` stops the instance anyway (only when that session is gone); its holder then gives both locks back. If the holder was gone too, the emulator lock stays until it is stale.
- A failed `start` undoes itself (emulator, virtual mic, both locks); the details are in `emulator-mic/<N>/session.log` under `$DICTUS_PROOFS`. Hold the locks only while the emulator is in use: `stop` as soon as the check is done, then `mcp__argent__stop-all-simulator-servers { devices: ["emulator-5554"] }`.

## Helpers

All executable, run from the repository root; all read `helpers/env.sh` (overrides: `DICTUS_SERIAL`, `DICTUS_PROOFS`, `DICTUS_EVIDENCE_ROOT`, `DICTUS_VERIFY_RUN`, `DICTUS_VERIFY_SESSION`).

| Script | Invocation | Ends with |
| --- | --- | --- |
| `helpers/lock.sh` | `lock.sh acquire [label]` · `lock.sh release [token]` · `lock.sh status` | `LOCK ACQUIRED token=… session=…` / `LOCK RELEASED token=…` / `LOCK REFUSED: held by […]` / `free` |
| `helpers/emulator-mic.sh` | `emulator-mic.sh build` · `start [N]` · `install [N]` · `play <wav> [N]` · `stop [N] [--force]` · `status` | `BUILT …` / `SERIAL emulator-5554` / `INSTALLED on …` / `PLAYED <clip>` / `STOPPED <N>` |
| `helpers/launch.sh` | `launch.sh [--no-build]` | `READY serial=… run=… pid=… version=… apk_sha=…` |
| `helpers/doctor.sh` | `doctor.sh [run-dir]` | `DOCTOR OK` / `DOCTOR FAIL <n>` |
| `helpers/log.sh` | `log.sh mark` · `log.sh wait '<regex>' [secs] [mark]` · `log.sh since <mark>` | `found: <line>` / `error: Dictus is running but logged no line …` / `error: no Dictus process running …` |
| `helpers/evidence.sh` | `evidence.sh <name> [mark] [run-dir]` | `evidence <name>: <path>.png` |
| `helpers/screen.sh` | `screen.sh <screen-id>` | `screen <id>: <path> (<n> KB)` |
| `helpers/cleanup.sh` | `cleanup.sh [run-dir]` | `PREFS same` / `PREFS differ: <keys>`, `CLEANUP OK run=…`, `NEXT: stop Argent…` |
| `helpers/env.sh` | sourced, not run | `adbs`, `pixel_locked`, `device_mark`, `lock_is_mine`, `session_token`, `resolve_run`, `report`, `prefs_tool digest\|show`, `pull_prefs` |

## Keeping the map current

**A PR that adds or changes a screen or a user-facing feature MUST update `features/` and `features/screens.md` in the same PR.** Reuse the IDs of the iOS map (`getdictus/dictus-ios`, `.claude/skills/verify-dictus-ios/features/`) for the same feature or screen, and set the Android status (present, partial, absent, iOS-only). A feature that exists only on Android gets a new ID marked *Android-only*. Run `/maintain-verification-skill` from pstack (see `CLAUDE.md`) for a full pass over the map; a user has to invoke it.

TODO sync after dictus-ios #762 merges: it adds four screen IDs, `kbd.transcribing`, `kbd.dictation-undo`, `kbd.numbers` and `kbd.symbols`; the last two are in the map since #264. Add the other two to the "All IDs" table of `features/README.md` and to `features/screens.md` with their Android status, then update the totals.
