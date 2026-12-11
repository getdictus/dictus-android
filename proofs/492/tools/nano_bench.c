// Study harness for #492, not app code: loads one sherpa-onnx offline model through the
// C API of the same release as develop (v2.0.1), decodes the corpus windows, and prints
// load time, decode time per clip and the process's peak RSS (VmHWM).
//
// Usage: nano_bench <nano|parakeet> <model_dir> <threads> <clips.tsv> <segs_dir> <passes> <seg|whole>
// clips.tsv: clip<TAB>lang<TAB>seg1.wav,seg2.wav,...
// seg:   each window decoded on a fresh stream, texts joined with a space (like ParakeetWindows).
// whole: the windows concatenated and decoded as one stream.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "sherpa-onnx/c-api/c-api.h"

static double now_s(void) {
  struct timespec ts;
  clock_gettime(CLOCK_MONOTONIC, &ts);
  return ts.tv_sec + ts.tv_nsec / 1e9;
}

static long status_kb(const char *key) {
  FILE *f = fopen("/proc/self/status", "r");
  char line[256];
  long v = -1;
  size_t n = strlen(key);
  while (f && fgets(line, sizeof line, f)) {
    if (strncmp(line, key, n) == 0) { v = atol(line + n + 1); break; }
  }
  if (f) fclose(f);
  return v;
}

static void join(char *dst, size_t cap, const char *a, const char *b) {
  snprintf(dst, cap, "%s/%s", a, b);
}

int main(int argc, char **argv) {
  if (argc != 8) {
    fprintf(stderr, "usage: %s <nano|parakeet> <model_dir> <threads> <clips.tsv> <segs_dir> <passes> <seg|whole>\n", argv[0]);
    return 2;
  }
  const char *kind = argv[1], *dir = argv[2], *tsv = argv[4], *segs = argv[5];
  int threads = atoi(argv[3]), passes = atoi(argv[6]);
  int whole = strcmp(argv[7], "whole") == 0;
  int nano = strcmp(kind, "nano") == 0;

  char enc[512], dec[512], joi[512], tok[512], cfg[512], provider[600];
  join(tok, sizeof tok, dir, "tokens.txt");
  // Same session option as ParakeetProvider.cpuProviderWithoutArena: no CPU memory arena.
  join(cfg, sizeof cfg, dir, "onnxruntime-session.cfg");
  FILE *cf = fopen(cfg, "w");
  if (cf) { fputs("EnableCpuMemArena=0\n", cf); fclose(cf); }
  snprintf(provider, sizeof provider, "cpu:%s", cfg);

  SherpaOnnxOfflineRecognizerConfig c;
  memset(&c, 0, sizeof c);
  c.feat_config.sample_rate = 16000;
  c.feat_config.feature_dim = nano ? 128 : 80;
  c.model_config.tokens = tok;
  c.model_config.num_threads = threads;
  c.model_config.provider = provider;
  c.decoding_method = "greedy_search";
  if (nano) {
    join(enc, sizeof enc, dir, "encoder.onnx");
    join(dec, sizeof dec, dir, "decoder.onnx");
    c.model_config.cohere_transcribe.encoder = enc;
    c.model_config.cohere_transcribe.decoder = dec;
    c.model_config.cohere_transcribe.language = "fr";  // set per clip below
    c.model_config.cohere_transcribe.use_punct = 1;
    c.model_config.cohere_transcribe.use_itn = 0;     // <|verbatim|> in this export
  } else {
    join(enc, sizeof enc, dir, "encoder.int8.onnx");
    join(dec, sizeof dec, dir, "decoder.int8.onnx");
    join(joi, sizeof joi, dir, "joiner.int8.onnx");
    c.model_config.transducer.encoder = enc;
    c.model_config.transducer.decoder = dec;
    c.model_config.transducer.joiner = joi;
    c.model_config.model_type = "nemo_transducer";
  }

  printf("#kind=%s threads=%d mode=%s rss_before_kb=%ld\n", kind, threads, argv[7], status_kb("VmRSS:"));
  double t0 = now_s();
  const SherpaOnnxOfflineRecognizer *rec = SherpaOnnxCreateOfflineRecognizer(&c);
  if (!rec) { fprintf(stderr, "recognizer creation failed\n"); return 1; }
  double load = now_s() - t0;
  printf("#load_s=%.3f rss_after_load_kb=%ld hwm_after_load_kb=%ld\n", load, status_kb("VmRSS:"), status_kb("VmHWM:"));
  fflush(stdout);
  const char *cur_lang = "fr";

  for (int pass = 1; pass <= passes; ++pass) {
    FILE *f = fopen(tsv, "r");
    if (!f) { perror(tsv); return 1; }
    char line[8192];
    while (fgets(line, sizeof line, f)) {
      line[strcspn(line, "\n")] = 0;
      char *clip = strtok(line, "\t"), *lang = strtok(NULL, "\t"), *list = strtok(NULL, "\t");
      if (!clip || !lang || !list) continue;
      if (nano && strcmp(lang, cur_lang) != 0) {
        // The language is part of the Cohere prompt; switch it like the app would per dictation.
        c.model_config.cohere_transcribe.language = strcmp(lang, "en") == 0 ? "en" : "fr";
        SherpaOnnxOfflineRecognizerSetConfig(rec, &c);
        cur_lang = c.model_config.cohere_transcribe.language;
      }
      char text[65536];
      text[0] = 0;
      double audio = 0, decode = 0;
      int nseg = 0;
      float *all = NULL;
      int all_n = 0;
      for (char *s = strtok(list, ","); s; s = strtok(NULL, ",")) {
        char path[1024];
        join(path, sizeof path, segs, s);
        const SherpaOnnxWave *w = SherpaOnnxReadWave(path);
        if (!w) { fprintf(stderr, "cannot read %s\n", path); return 1; }
        audio += (double)w->num_samples / w->sample_rate;
        ++nseg;
        if (whole) {
          all = realloc(all, sizeof(float) * (all_n + w->num_samples));
          memcpy(all + all_n, w->samples, sizeof(float) * w->num_samples);
          all_n += w->num_samples;
        } else {
          double a = now_s();
          const SherpaOnnxOfflineStream *st = SherpaOnnxCreateOfflineStream(rec);
          SherpaOnnxAcceptWaveformOffline(st, w->sample_rate, w->samples, w->num_samples);
          SherpaOnnxDecodeOfflineStream(rec, st);
          const SherpaOnnxOfflineRecognizerResult *r = SherpaOnnxGetOfflineStreamResult(st);
          decode += now_s() - a;
          if (r->text && r->text[0]) {
            if (text[0]) strncat(text, " ", sizeof text - strlen(text) - 1);
            strncat(text, r->text, sizeof text - strlen(text) - 1);
          }
          SherpaOnnxDestroyOfflineRecognizerResult(r);
          SherpaOnnxDestroyOfflineStream(st);
        }
        SherpaOnnxFreeWave(w);
      }
      if (whole) {
        double a = now_s();
        const SherpaOnnxOfflineStream *st = SherpaOnnxCreateOfflineStream(rec);
        SherpaOnnxAcceptWaveformOffline(st, 16000, all, all_n);
        SherpaOnnxDecodeOfflineStream(rec, st);
        const SherpaOnnxOfflineRecognizerResult *r = SherpaOnnxGetOfflineStreamResult(st);
        decode = now_s() - a;
        snprintf(text, sizeof text, "%s", r->text ? r->text : "");
        SherpaOnnxDestroyOfflineRecognizerResult(r);
        SherpaOnnxDestroyOfflineStream(st);
        free(all);
      }
      for (char *p = text; *p; ++p) if (*p == '\t' || *p == '\n') *p = ' ';
      printf("%d\t%s\t%s\t%d\t%.2f\t%.3f\t%ld\t%s\n", pass, clip, lang, nseg, audio, decode, status_kb("VmHWM:"), text);
      fflush(stdout);
    }
    fclose(f);
  }
  printf("#end hwm_kb=%ld rss_kb=%ld\n", status_kb("VmHWM:"), status_kb("VmRSS:"));
  SherpaOnnxDestroyOfflineRecognizer(rec);
  return 0;
}
