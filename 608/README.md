# PR #608: the learned words screen

Emulator, API 35, 1080x2280 at 440 dpi, debug builds. develop `d65b3611` against the branch.

| Sheet | Shows |
| --- | --- |
| `keyboard-run.png` | Words learned with real touches on develop, the update, the deletion of « maeche », then the keyboard in the same process, after the process was killed and after a restart |
| `with-doubts.png`, `without-doubt.png`, `empty.png` | iOS beside Android, French and English, light and dark |
| `deletion-swipe.png`, `deletion-edit-mode.png` | The two ways to delete |

An empty frame is a capture that does not exist on iOS. The iOS pictures come from `proofs/1291` of dictus-ios. In the sheets of the list, the words were written in the store.

## The store, `personal_dictionary`

| When | Words |
| --- | --- |
| develop | bonjoux, maeche, rayan, troce, vraimant |
| after the update | the same (preferences file identical, 238 bytes) |
| after the deletion | bonjoux, rayan, troce, vraimant |
| after the process was killed | the same |
| after the restart | the same (file identical) |

The captures and tables above were made on `fcc59206`.

## Second run, on `e09632d1`

Deletion and reset again, after the fixes of the review. Same emulator, real touches, same keyboard process unless said. `second-run.png` shows four of the steps. "One use" is the word as typed, tapped in the suggestion bar.

| Step | Stored | Keyboard |
| --- | --- | --- |
| Nothing learned, « maeche » used once | nothing | |
| Full reset (« Oublier 0 mot appris »), then used once | nothing | « maeche » → « Marche » |
| Used a second time after the reset (control) | maeche | |
| troce, bonjoux and vraimant learned with ↶ | bonjoux, maeche, troce, vraimant | |
| maeche swiped away, then used once | bonjoux, troce, vraimant | « maeche » → « Marche », « troce » stays |
| Process killed, keyboard reopened | bonjoux, troce, vraimant | the same |
| Full reset (« Oublier 3 mots appris ») | nothing | « troce » → « Trace » |
