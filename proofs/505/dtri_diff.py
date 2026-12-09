"""Word-by-word diff of two DTRI v1 tries, and the 56-word check against removed-en.tsv."""
import csv
import hashlib
import struct
import sys


def read_dtri(data):
    result = {}

    def read_list(offset, count, prefix):
        for _ in range(count):
            flags = data[offset]; offset += 1
            length = 1
            if flags & 0x20:
                length = data[offset]; offset += 1
            word = prefix
            for _ in range(length):
                word += chr(struct.unpack_from("<H", data, offset)[0]); offset += 2
            if flags & 0x10:
                result[word] = struct.unpack_from("<H", data, offset)[0]; offset += 2
            size = (0, 2, 3, 4)[flags >> 6]
            if size:
                children = data[offset]; offset += 1
                child = int.from_bytes(data[offset:offset + size], "little"); offset += size
                read_list(child, children, word)
        return offset

    read_list(32, data[20], "")
    return result


before = read_dtri(open(sys.argv[1], "rb").read())
after = read_dtri(open(sys.argv[2], "rb").read())
listed = [r["misspelling"] for r in csv.DictReader(open(sys.argv[3], encoding="utf-8"), delimiter="\t")]
removed = sorted(set(before) - set(after))
added = sorted(set(after) - set(before))
changed = sorted(w for w in set(before) & set(after) if before[w] != after[w])
print(f"before {len(before)} -> after {len(after)}; removed {len(removed)}, added {len(added)}, score changed {len(changed)}")
print("removed == the 56:", set(removed) == set(listed))
print("the 56 absent from the Android asset before:", sorted(set(listed) - set(before)))
lines = "".join(f"{w}\t{after[w]}\n" for w in sorted(after, key=lambda w: w.encode("utf-16-be")))
print("digest of after (word\\tscore, UTF-16 order):", hashlib.sha256(lines.encode()).hexdigest())
for w in ["the", "receive", "received", "definitely", "believe", "their", "which", "separate",
          "until", "and", "then", "there", "really", "weird", "heroes", "hero", "etc"]:
    print(w, before.get(w), after.get(w))
print("scores of the 56 before:", {w: before.get(w) for w in listed})
