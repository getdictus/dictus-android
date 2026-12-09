#!/bin/bash
# dump the ui tree of the Pixel: text, desc, bounds, package
adb -s 99071FFAZ00EBN shell 'uiautomator dump /data/local/tmp/508/ui.xml >/dev/null; cat /data/local/tmp/508/ui.xml' | python3 -c "
import sys,re
x=sys.stdin.read()
for m in re.finditer(r'<node [^>]*>',x):
  n=m.group(0); g=lambda k: (re.search(k+r'=\"([^\"]*)\"',n) or [None,''])[1]
  t,d,b,p,c=g(' text'),g('content-desc'),g('bounds'),g('package'),g('class')
  if (t or d or 'EditText' in c) and len(t)<60: print(repr(t),repr(d),b,p.split('.')[-1],c.split('.')[-1])
"
