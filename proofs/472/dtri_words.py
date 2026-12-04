"""Lists the words of a DTRI v1 dictionary (tools/build_spellcheck_assets.py's format) with their stored score."""
import struct
import sys

data = open(sys.argv[1], "rb").read()
root_count = data[20]
words = {}


def read_list(offset, count, prefix):
    for _ in range(count):
        flags = data[offset]
        offset += 1
        if flags & 0x20:
            n = data[offset]
            offset += 1
        else:
            n = 1
        chars = "".join(chr(int.from_bytes(data[offset + 2 * i:offset + 2 * i + 2], "little")) for i in range(n))
        offset += 2 * n
        word = prefix + chars
        if flags & 0x10:
            words[word] = int.from_bytes(data[offset:offset + 2], "little")
            offset += 2
        size = (0, 2, 3, 4)[flags >> 6]
        if size:
            count_children = data[offset]
            offset += 1
            child = int.from_bytes(data[offset:offset + size], "little")
            offset += size
            read_list(child, count_children, word)


read_list(32, root_count, "")
for w in sys.argv[2:]:
    print(w, words.get(w))
print("words:", len(words), "with an apostrophe:", sum(1 for w in words if "'" in w or "’" in w))
print("sample:", sorted(w for w in words if "'" in w)[:15])
