#!/bin/bash
# tests.sh <checkout under test> <develop checkout> <output folder>
# test_device_lock.py, one process per part, all at once (each test has a folder and locks of its own);
# "red": the new tests against the script of develop, which must fail.
new="$1" old="$2" out="$3"
mkdir -p "$out"
cp "$new/tools/tests/test_device_lock.py" "$old/tools/tests/test_red.py"
declare -A pids
part() { local name="$1" where="$2" file="$3"; shift 3; (cd "$where" && python3 -m unittest "$file" -v "$@") > "$out/$name.txt" 2>&1 & pids[$name]=$!; }
T=tools/tests/test_device_lock.py
part lock "$new" $T -k DeviceLock
part start "$new" $T -k EmulatorStart
part sync "$new" $T -k SyncBeforeStop
part limit "$new" $T -k SessionLimit -k Builds
part machine "$new" $T -k MachineLock
part red "$old" tools/tests/test_red.py -k SyncBeforeStop
for name in "${!pids[@]}"; do
  rc=0; wait "${pids[$name]}" || rc=$?
  echo "$name: exit $rc: $(tail -4 "$out/$name.txt" | tr '\n' ' ')"
done
rm -f "$old/tools/tests/test_red.py"
echo TESTS DONE
