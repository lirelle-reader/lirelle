#!/usr/bin/env bash
# Publishes the signed APK built by release.yml / alpha.yml (#1, #297):
# - CHANNEL=stable: attached to the release release-please has just made.
# - CHANNEL=beta:   published as a beta-<versionName> GitHub pre-release (newest 10 kept).
# - CHANNEL=alpha:  published as an alpha-<versionName> GitHub pre-release (newest 10 kept).
# Runs in CI only.
set -euo pipefail
: "${GH_TOKEN:?}" "${GITHUB_SHA:?}" "${RUNNER_TEMP:?}" "${ANDROID_HOME:?}"

APK=app/build/outputs/apk/release/app-release.apk
WEAR_APK=wear/build/outputs/apk/release/wear-release.apk
AAPT2=$(printf '%s\n' "$ANDROID_HOME"/build-tools/*/aapt2 | sort -V | tail -1)
NAME=$("$AAPT2" dump badging "$APK" | sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p")
FILE="$RUNNER_TEMP/lirelle-$NAME.apk"
cp "$APK" "$FILE"
ASSETS=("$FILE")
if [[ -f $WEAR_APK ]]; then
  WEAR_FILE="$RUNNER_TEMP/lirelle-wear-$NAME.apk"
  cp "$WEAR_APK" "$WEAR_FILE"
  ASSETS+=("$WEAR_FILE")
fi

CHANNEL=${CHANNEL:-}
if [[ -z $CHANNEL ]]; then
  if [[ ${RELEASE_CREATED:-} == true ]]; then
    CHANNEL=stable
  else
    CHANNEL=beta
  fi
fi

if [[ $CHANNEL == stable ]]; then
  # Replaced if a retried run attached it already: the build is reproducible, the file is the same.
  gh release upload "${TAG_NAME:?}" "${ASSETS[@]}" --clobber
  echo "Attached ${ASSETS[*]##*/} to $TAG_NAME"
  exit 0
fi

case "$CHANNEL" in
  alpha)
    PREFIX="alpha-"
    LABEL="alpha"
    DESC="Alpha development build from develop ($GITHUB_SHA): not a stable release."
    ;;
  beta)
    PREFIX="beta-"
    LABEL="beta"
    DESC="Beta build from main ($GITHUB_SHA): pre-release candidate, not a stable release."
    ;;
  *)
    echo "Unsupported CHANNEL: $CHANNEL" >&2
    exit 1
    ;;
esac

TAG="${PREFIX}${NAME}"
if gh release view "$TAG" > /dev/null 2>&1; then
  echo "$TAG exists already (a retried run): left as it is"
  exit 0
fi

LAST=$(git describe --tags --match 'v*' --abbrev=0 2> /dev/null || true)
CHANGES=$(git log --no-merges --format='- %s' -n 50 ${LAST:+"$LAST..HEAD"})
gh release create "$TAG" "${ASSETS[@]}" --prerelease --target "$GITHUB_SHA" \
  --title "Lirelle $NAME ($LABEL)" --notes "$DESC

Changes since ${LAST:-the start}:
$CHANGES"
echo "Published $TAG"

# Pre-releases for this channel beyond the newest 10 go, with their tags.
gh release list --limit 200 --json tagName,isPrerelease,createdAt \
  --jq "[.[] | select(.isPrerelease and (.tagName | startswith(\"$PREFIX\")))] | sort_by(.createdAt) | reverse | .[10:] | .[].tagName" |
  while read -r old; do
    gh release delete "$old" --yes --cleanup-tag
    echo "Deleted $old"
  done
