export S=/tmp/claude-1000/-home-pierre--t3-worktrees-dictus-android-feat-25-bt-audio-routin-d93f7a4945c7f08b/c22308ad-1d0e-4d4f-a38c-34caf2e2a60e/scratchpad
emu5584(){ /opt/android-sdk/platform-tools/adb -s emulator-5584 "$@"; }
dump(){ emu5584 shell 'rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml' >/dev/null 2>&1; emu5584 exec-out cat /sdcard/ui.xml; }
nodes(){ dump | python3 -I -c '
import sys,re
for n in re.findall(r"<node [^>]*>",sys.stdin.read()):
    t=re.search(r" text=\"([^\"]*)",n).group(1); d=re.search(r"content-desc=\"([^\"]*)",n).group(1); b=re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)",n).groups()
    if t or d: x0,y0,x1,y1=map(int,b); print((x0+x1)//2,(y0+y1)//2,repr(t or d))'; }
tapt(){ set -- $(nodes | grep -m1 -F -- "$1"); [ -n "$1" ] && emu5584 shell input swipe $1 $2 $1 $2 60; }
snap(){ emu5584 shell dumpsys audio > $S/proof/$1-audio.txt; emu5584 exec-out screencap -p > $S/proof/$1.png; focus $1; }
focus(){ echo "== $1"; sed -n '/Audio Focus stack entries/,/No external focus/p' $S/proof/$1-audio.txt | grep -o "pack: [^ ]*\|gain: [^ ]*\|loss: [^ ]*" | paste -sd' '; }
