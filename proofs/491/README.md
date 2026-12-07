# Proofs for #491 (#2, libre / playstore flavors)

Head 78a9ffc6 (develop dc7e6083 merged in). Gradle under flock /tmp/dictus-gradle.lock, exit codes checked.

- ci/: `./gradlew test`, `lint`, `assembleDebug` logs (exit 0) and CI's arm64 check on
  merged_native_libs/libreDebug/mergeLibreDebugNativeLibs (arm64.log, exit 0).
- release/: assembleLibreRelease (SIGNING_* on the local debug keystore) and
  bundlePlaystoreRelease (UPLOAD_* on the same debug keystore), VERSION_NAME=1.5.1
  VERSION_CODE=10501999; produced-files.txt = outputs after release.yml's mv step and
  play-release-notes.sh, run in a /tmp copy.
- libreRelease-deps.txt / playstoreRelease-deps.txt: runtime classpaths, no Google Play library.
- ci-dryrun.txt / release-dryrun.txt: which variant each global task runs (first round, base 43808b93).
- *-emu.names / *-emu.list: `unzip -Z1` / `unzip -l` of develop dc7e6083, libreDebug and
  playstoreDebug (-Pdictus.emulatorAbi=true): 738 same names; only classes17-28.dex sizes differ.
- bench/: keyboard bench fr + en on dictus_api35, develop-A, libre, develop-B in that order.
  commits.tsv, texts.tsv, keys.tsv and taps.tsv cut -f1-7,10: libre cmp-identical to A and B.
