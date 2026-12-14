# Proofs for PR #531 (#524): start sound before the microphone opens

- Device: emulator `dictus_api35` (API 35, x86_64), debug build of head 91530f5f.
- Steps: Réglages → Sons → « Activer les sons » on; Accueil → « Nouvelle dictée »; « Fermer ».
- `emulator/start-sound-before-mic-logcat.txt`: logcat of the app's pid. `Dictation start sound played` (08:21:14.405) comes before `AudioRecord started` (08:21:14.492).
- Real-phone check of the take (beep at its start or not, before and after) is planned on the Pixel 4 with Andy (P6 of #25).
