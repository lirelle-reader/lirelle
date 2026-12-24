#!/usr/bin/env bash
# Fails when JVM-only APIs that have already been migrated to Kotlin multiplatform stdlib/libraries
# are reintroduced in production sources. Extended as each Phase 1 KMP lot lands on main.
set -euo pipefail
cd "$(dirname "$0")/.."

failed=0

check_absent() {
  local label="$1"
  local pattern="$2"
  shift 2
  local dirs=()
  for d in "$@"; do
    if [ -d "$d" ]; then
      dirs+=("$d")
    fi
  done
  if [ "${#dirs[@]}" -eq 0 ]; then
    return
  fi
  if grep -rnE "$pattern" --include='*.kt' "${dirs[@]}"; then
    echo "error: forbidden JVM-only API ($label) found in migrated sources." >&2
    failed=1
  fi
}

# Lot 1A-1: UUID and Base64 migrated across all production sources; java.time migrated in core:session.
main_dirs=()
while IFS= read -r dir; do
  main_dirs+=("$dir")
done < <(find app core source feature -type d \( -path '*/src/main' -o -path '*/src/commonMain' \) -not -path 'core/testing/*' 2>/dev/null | sort)

check_absent "java.util.UUID -> use kotlin.uuid.Uuid" '^import java\.util\.UUID\b' "${main_dirs[@]}"
check_absent "java.util.Base64 -> use kotlin.io.encoding.Base64" '^import java\.util\.Base64\b' "${main_dirs[@]}"
check_absent "java.time.* in migrated core and source modules -> use kotlin.time / kotlinx.datetime" '^import java\.time\.' \
  core/session/src/commonMain \
  core/downloads/src/commonMain \
  core/watch/src/commonMain \
  core/reader/src/commonMain \
  core/audio/src/commonMain \
  core/library/src/commonMain \
  core/history/src/commonMain \
  source/audiobookshelf/src/commonMain \
  source/bookorbit/src/commonMain \
  source/kavita/src/commonMain \
  source/komga/src/commonMain \
  feature/login/src/commonMain \
  feature/home/src/commonMain \
  feature/library/src/commonMain \
  feature/book/src/commonMain \
  feature/reader/src/commonMain \
  feature/search/src/commonMain \
  feature/history/src/commonMain \
  feature/account/src/commonMain \
  feature/settings/src/commonMain \
  feature/downloads/src/commonMain \
  feature/player/src/commonMain \
  feature/comics/src/commonMain

check_absent_excluding_platform() {
  local label="$1"
  local pattern="$2"
  shift 2
  local files=()
  while IFS= read -r file; do
    files+=("$file")
  done < <(find "$@" -type f -name '*.kt' -not -path 'core/ids/src/main/kotlin/app/tfdn/lirelle/core/ids/platform/*' 2>/dev/null | sort)
  if [ "${#files[@]}" -eq 0 ]; then
    return
  fi
  if grep -HnE "$pattern" "${files[@]}"; then
    echo "error: forbidden JVM-only API ($label) found in migrated sources." >&2
    failed=1
  fi
}

# Lot 1A-4: atomics, ConcurrentHashMap/CopyOnWriteArrayList/Collections, MessageDigest/SecureRandom, Collator/Normalizer/NumberFormat/Locale
kmp_core_and_source_dirs=(
  core/audio/src/commonMain
  core/comics/src/commonMain
  core/designsystem/src/commonMain
  core/downloads/src/commonMain
  core/watch/src/commonMain
  core/history/src/commonMain
  core/ids/src/commonMain
  core/library/src/commonMain
  core/network/src/commonMain
  core/reader/src/commonMain
  core/session/src/commonMain
  core/testing/src/commonMain
  core/ui/src/commonMain
  source/audiobookshelf/src/commonMain
  source/bookorbit/src/commonMain
  source/kavita/src/commonMain
  source/komga/src/commonMain
  feature/login/src/commonMain
  feature/home/src/commonMain
  feature/library/src/commonMain
  feature/book/src/commonMain
  feature/reader/src/commonMain
  feature/search/src/commonMain
  feature/history/src/commonMain
  feature/account/src/commonMain
  feature/settings/src/commonMain
  feature/downloads/src/commonMain
  feature/player/src/commonMain
  feature/comics/src/commonMain
)

check_absent_excluding_platform "java.util.concurrent.atomic.* -> use kotlin.concurrent.atomics.*" '^import java\.util\.concurrent\.atomic\.' "${kmp_core_and_source_dirs[@]}"
check_absent_excluding_platform "ConcurrentHashMap/CopyOnWriteArrayList/Collections -> use PlatformConcurrentMap or stdlib" '^import java\.util\.(concurrent\.(ConcurrentHashMap|CopyOnWriteArrayList)|Collections)\b' "${kmp_core_and_source_dirs[@]}"
check_absent_excluding_platform "MessageDigest/SecureRandom -> use core.ids.platform.PlatformCrypto" '^import java\.security\.(MessageDigest|SecureRandom)\b' "${kmp_core_and_source_dirs[@]}"
check_absent_excluding_platform "Collator/Normalizer/NumberFormat/Locale -> use core.ids.platform.PlatformText or stdlib" '^import java\.(text\.(Collator|Normalizer|NumberFormat)|util\.Locale)\b' "${kmp_core_and_source_dirs[@]}"

# Lot 1B (complete): Okio file I/O migrated across all core/* (except core:ui) and source/*.
okio_migrated_dirs=(
  core/ids/src/commonMain
  core/designsystem/src/commonMain
  core/session/src/commonMain
  core/network/src/commonMain
  core/history/src/commonMain
  core/library/src/commonMain
  core/reader/src/commonMain
  core/audio/src/commonMain
  core/comics/src/commonMain
  core/downloads/src/commonMain
  core/watch/src/commonMain
  core/testing/src/commonMain
  core/ui/src/commonMain
  source/audiobookshelf/src/commonMain
  source/bookorbit/src/commonMain
  source/kavita/src/commonMain
  source/komga/src/commonMain
  feature/login/src/commonMain
  feature/home/src/commonMain
  feature/library/src/commonMain
  feature/book/src/commonMain
  feature/reader/src/commonMain
  feature/search/src/commonMain
  feature/history/src/commonMain
  feature/account/src/commonMain
  feature/settings/src/commonMain
  feature/downloads/src/commonMain
  feature/player/src/commonMain
  feature/comics/src/commonMain
)

check_absent "java.io.File* / RandomAccessFile / java.io.* / java.nio.file.* -> use okio.Path / okio.FileSystem" '^import java\.(io\.(\*|File[A-Za-z]*|RandomAccessFile)|nio\.file\.)' "${okio_migrated_dirs[@]}"
check_absent "java.io.IOException -> use okio.IOException" '^import java\.io\.IOException\b' "${okio_migrated_dirs[@]}"

# Lot 1C (complete): Retrofit removed repo-wide in favour of Ktor Client.
check_absent "retrofit2.* -> use Ktor HttpClient" '^import retrofit2\.' "${main_dirs[@]}"

# Lot 1D (complete): Hilt / Dagger / javax.inject removed repo-wide in favour of Metro.
check_absent "dagger.* / javax.inject.* / androidx.hilt.* -> use dev.zacsweers.metro.*" '^import (dagger|javax\.inject|androidx\.hilt)\.' "${main_dirs[@]}"

# iOS Kotlin/Native safety: variadic NSLog("%@", kotlinString) can SIGTRAP in objc_opt_respondsToSelector.
ios_main_dirs=()
for dir in core/*/src/iosMain source/*/src/iosMain feature/*/src/iosMain ios-shell/src/iosMain; do
  if [ -d "$dir" ]; then
    ios_main_dirs+=("$dir")
  fi
done
if [ "${#ios_main_dirs[@]}" -gt 0 ]; then
  check_absent "NSLog(...) in Kotlin/Native -> use println(...)" '\bNSLog\s*\(' "${ios_main_dirs[@]}"
fi

if [ "$failed" -ne 0 ]; then
  exit 1
fi
echo "KMP readiness checks passed."
