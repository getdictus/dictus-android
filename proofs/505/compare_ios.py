"""Compare iOS en_frequency.json before/after #995 against removed-en.tsv."""
import csv
import json
import sys

before = json.load(open(sys.argv[1], encoding="utf-8"))
after = json.load(open(sys.argv[2], encoding="utf-8"))
rows = list(csv.DictReader(open(sys.argv[3], encoding="utf-8"), delimiter="\t"))
listed = [r["misspelling"] for r in rows]
removed = sorted(set(before) - set(after))
added = sorted(set(after) - set(before))
changed = sorted(w for w in set(before) & set(after) if before[w] != after[w])
print("listed", len(listed), "unique", len(set(listed)))
print("removed", len(removed), "added", added, "changed", len(changed), changed[:20])
print("removed == listed:", set(removed) == set(listed))
print("listed not in before:", sorted(set(listed) - set(before)))
print("targets missing from after:", sorted(r["target"] for r in rows if r["target"] not in after))
