"""Sentence-by-sentence diff of two bench result trees (texts.tsv under rows-*/*)."""
import csv
import glob
import sys


def load(root):
    out = {}
    for path in glob.glob(f"{root}/rows-*/*/texts.tsv"):
        for row in csv.DictReader(open(path, encoding="utf-8"), delimiter="\t"):
            out[(row["lang"], int(row["sentence"]))] = (row["intended"], row["final"])
    return out


before, after = load(sys.argv[1]), load(sys.argv[2])
same = changed = 0
for key in sorted(before):
    if key not in after:
        print("missing", key)
        continue
    if before[key][1] == after[key][1]:
        same += 1
        continue
    changed += 1
    print(f"{key[0]}#{key[1]}\n  meant : {before[key][0]}\n  before: {before[key][1]}\n  after : {after[key][1]}")
print("identical sentences", same, "changed", changed)
