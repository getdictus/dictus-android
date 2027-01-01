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
