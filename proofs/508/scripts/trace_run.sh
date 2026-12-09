#!/bin/bash
# usage: trace_run.sh NAME  (trace + taps of /data/local/tmp/508/run.sh on the Pixel)
S=99071FFAZ00EBN; N=$1
PID=$(adb -s $S shell "cat /data/local/tmp/508/trace.cfg | perfetto --txt -c - -o /data/misc/perfetto-traces/508_$N.pftrace --background" | tr -d '\r' | tail -1)
echo "perfetto pid=$PID"; sleep 3
adb -s $S shell 'sh /data/local/tmp/508/run.sh' > /tmp/w508/taps_$N.txt
sleep 1; adb -s $S shell "kill -TERM $PID"; sleep 3
adb -s $S pull /data/misc/perfetto-traces/508_$N.pftrace /tmp/w508/ >/dev/null && ls -la /tmp/w508/508_$N.pftrace
