#!/usr/bin/env bash
# setup-fold.sh <serial> <apk> <prefs.pb>: Dictus installed, French, onboarding done (prefs copied from dictus_api35)
set -uo pipefail
s=$1; apk=$2; prefs=$3; P=dev.pivisolutions.dictus
A="adb -s $s"
$A shell settings put secure show_ime_with_hard_keyboard 1
$A shell settings put global window_animation_scale 0
$A shell settings put global transition_animation_scale 0
$A install -r "$apk" | tail -1
$A shell cmd locale set-app-locales $P --locales fr
$A shell pm grant $P android.permission.POST_NOTIFICATIONS
$A shell pm grant $P android.permission.RECORD_AUDIO
# Create the app's data dirs once, then drop the preferences in.
$A shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 5
$A shell am force-stop $P
$A shell run-as $P mkdir -p files/datastore
$A exec-in run-as $P sh -c 'cat > files/datastore/dictus_prefs.preferences_pb' < "$prefs"
$A shell run-as $P ls -l files/datastore
$A shell ime enable $P/.ime.DictusImeService
$A shell ime set $P/.ime.DictusImeService
echo "ime=$($A shell settings get secure default_input_method) $($A shell wm size | tr '\n' ' ')"
