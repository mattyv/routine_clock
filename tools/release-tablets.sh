#!/usr/bin/env bash
# Run from the original signing Mac after pushing a version bump to main.
set -euo pipefail
cd "$(dirname "$0")/.."
repo=mattyv/routine_clock
head=$(git rev-parse HEAD)
asset=RoutineClock-release.apk
apk="build/outputs/apk/release/$asset"
notes="${1:?Provide release notes as one quoted argument}"

check_source() {
    [[ -z "$(git status --porcelain)" && "$(git rev-parse HEAD)" == "$head" ]] ||
        { echo "Use a clean checkout" >&2; exit 1; }
    [[ "$(gh repo view "$repo" --json visibility --jq .visibility)" == PUBLIC ]] ||
        { echo "Expected the public Routine Clock repository" >&2; exit 1; }
    [[ "$(gh api "repos/$repo/commits/main" --jq .sha)" == "$head" ]] ||
        { echo "Release must match GitHub main" >&2; exit 1; }
}

previous_code() {
    local tag
    tag=$(gh api "repos/$repo/releases" --jq '[.[] | select(.draft == false and .prerelease == false)][0].tag_name // "tablet-1"') || return 1
    [[ "$tag" =~ ^tablet-[0-9]+$ ]] || { echo "Unknown release tag $tag" >&2; return 1; }
    echo "${tag#tablet-}"
}

publish() {
    local previous code digest
    previous=$(previous_code)
    code=$(tools/verify-update.sh "$apk" "$previous")
    digest=$(shasum -a 256 "$apk" | awk '{print $1}')
    check_source
    gh release create "tablet-$code" "$apk" --repo "$repo" --target "$head" --latest \
        --title "Routine Clock · Tablet build $code" \
        --notes "$notes

Download $asset on your tablet, open it and choose Update. Keep the existing app installed.

SHA-256 \`$digest\`"
    echo "https://github.com/$repo/releases/latest/download/$asset"
}

check_source
./check.sh lintDebug
publish
