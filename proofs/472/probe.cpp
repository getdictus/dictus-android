// Host probe: the Android trie scorer's candidates for a word, in its own order (no proximity map).
#include "dictus_trie.h"
#include "dictus_scorer.h"
#include <cstdio>
#include <cstring>
int main(int argc, char** argv) {
    dictus::Trie trie;
    if (!trie.loadMmap(argv[1])) { std::printf("load failed\n"); return 1; }
    dictus::Scorer scorer;
    for (int a = 2; a < argc; a++) {
        uint16_t buf[64]; int n = 0;
        for (const char* p = argv[a]; *p; p++) buf[n++] = (unsigned char)*p;
        auto cs = scorer.correct(trie, buf, n, 2.0f, 10);
        std::printf("%s:", argv[a]);
        for (auto& c : cs) std::printf(" %s(score %.3f cost %.2f freq %u)", c.word, c.score, c.cost, (unsigned)c.frequency);
        std::printf("\n");
    }
}
