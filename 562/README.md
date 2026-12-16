# PR #562 — #544: a voice note deleted from History stays deleted

Unit tests only: nothing changes on screen, and the failure needs a queue write to fail
(storage full) right after History saved the note, which only a test can stage.

Code under test: branch `fix/544-voice-note-delete-durable`, commit 013780c6.

## Before (fix logic disabled)

`VoiceNoteQueueStore.forget` turned into `return true` (develop's behaviour: the queue is
untouched) and the processor's "still queued?" check turned off, so the new test still compiles.

`./gradlew --max-workers=1 :app:testPlaystoreDebugUnitTest --tests '…VoiceNoteDeletionTest'`

```
6 tests completed, 5 failed
FAILED  a voice note deleted from History after a failed queue write does not come back after a restart
        the deleted note came back in History expected:<[]> but was:<[a7bea202-…]>
FAILED  a voice note removed by Clear history after a failed queue write does not come back after a restart
        the deleted note came back in History expected:<[]> but was:<[9ed1e4c9-…]>
FAILED  a voice note removed by the Settings clear row after a failed queue write does not come back after a restart
        the deleted note came back in History expected:<[]> but was:<[3981aa27-…]>
FAILED  a note whose row is deleted while it is transcribed again is not saved
        the deleted note came back in History expected:<[]> but was:<[661ac213-…]>
FAILED  when the queue still cannot be written the row stays and the deletion reports a failure
        expected:<DELETE> but was:<null>
passed  saving the same voice note to History twice keeps a single row   (dedupe already on develop, #513)
```

Full report: `before-VoiceNoteDeletionTest.xml`, Gradle summary: `before-gradle.txt`.

## After (the fix)

`./gradlew --max-workers=1 :app:testPlaystoreDebugUnitTest --tests 'dev.pivisolutions.dictus.voicenotes.*' --tests 'dev.pivisolutions.dictus.history.*' :core:testDebugUnitTest --tests 'dev.pivisolutions.dictus.core.voicenotes.*'`

```
BUILD SUCCESSFUL
VoiceNoteDeletionTest          6 tests, 0 failures
VoiceNoteProcessorTest        19 tests, 0 failures
VoiceNoteHistoryRecorderTest   9 tests, 0 failures
HistoryViewModelTest          14 tests, 0 failures
HistoryClearViewModelTest      6 tests, 0 failures
VoiceNoteQueueStoreTest        5 tests, 0 failures
(+ the other history / voicenotes / core.voicenotes suites, all green)
```

Full report: `after-VoiceNoteDeletionTest.xml`. CI runs the whole `./gradlew test` and `lint`.
