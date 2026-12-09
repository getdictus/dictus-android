"""Prints the boolean preferences of a DataStore preferences_pb, and keyboard_language (#508). usage: python3 -I prefs.py FILE"""
import sys
b = open(sys.argv[1], 'rb').read()
def varint(b, i):
    r = s = 0
    while True:
        x = b[i]; i += 1; r |= (x & 0x7f) << s; s += 7
        if x < 0x80: return r, i
def fields(b):
    i = 0
    while i < len(b):
        k, i = varint(b, i); f, t = k >> 3, k & 7
        if t == 2:
            n, i = varint(b, i); yield f, t, b[i:i + n]; i += n
        elif t == 0:
            v, i = varint(b, i); yield f, t, v
        elif t == 5: yield f, t, b[i:i + 4]; i += 4
        elif t == 1: yield f, t, b[i:i + 8]; i += 8
for f, t, entry in fields(b):
    if f != 1: continue
    kv = {ff: v for ff, tt, v in fields(entry)}
    key = kv[1].decode(); val = dict((ff, v) for ff, tt, v in fields(kv[2]))
    if 1 in val: print(key, '=', bool(val[1]))
    elif key in ('keyboard_language', 'keyboard_layout', 'theme'): print(key, '=', val.get(5, b'').decode())
