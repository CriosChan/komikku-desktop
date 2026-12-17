#!/bin/sh
# Usage: translation/tools/mkpatch.sh <module> <path-in-source-root> <edited-file>
# Writes translation/<module>/patches/<path>.patch = diff between komikku/<module>'s original and <edited-file>.
set -e
cd "$(dirname "$0")/../.."
module=$1; path=$2; edited=$3
for root in src/main/java src/main/kotlin src/commonMain/kotlin src/androidMain/kotlin; do
    if [ -f "komikku/$module/$root/$path" ]; then original="komikku/$module/$root/$path"; break; fi
done
[ -n "$original" ] || { echo "no $path in komikku/$module" >&2; exit 1; }
mkdir -p "translation/$module/patches/$(dirname "$path")"
diff -u --label "a/$path" --label "b/$path" "$original" "$edited" > "translation/$module/patches/$path.patch" || true
echo "translation/$module/patches/$path.patch"
