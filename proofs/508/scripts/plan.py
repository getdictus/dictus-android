"""Builds the device script for one keyboard: one `input swipe x y x y 70` (a 70 ms press) per tap.
usage: python3 -I plan.py OUTFILE KEYMAP_JSON TEXT GAP_S"""
import json, sys
out, keymap, text, gap = sys.argv[1], json.loads(open(sys.argv[2]).read()), sys.argv[3], sys.argv[4]
lines = ['#!/system/bin/sh']
for n, ch in enumerate(text):
    k = 'space' if ch == ' ' else ch
    x, y = keymap[k]
    lines += [f'echo "tap {n} {k} $(cat /proc/uptime)"', f'input swipe {x} {y} {x} {y} 70', f'sleep {gap}']
open(out, 'w').write('\n'.join(lines) + '\n')
print(len(text), 'taps')
