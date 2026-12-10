#!/usr/bin/env bash
# LLM generated code: the paper package as a DOCX manuscript in the MDPI Word template (R1-14, decision P1)
#
# Usage: scripts/paper-docx.sh <MDPI template.docx> [package] [out.docx]
# Needs: Java 23 and Pandoc 3.1 or later ($PANDOC, PATH or the copy that the build of snark-pandoc downloads).
# Builds the HTML of the package (default examples/packages/snark-model) and converts it with Pandoc: the template
# gives the MDPI paragraph styles, scripts/paper-docx/mdpi.lua assigns them and adds the front and back matter from
# document.yaml. The default output is build/paper-docx/<package>.docx. The script then checks the DOCX
# (scripts/paper-docx/check.lua) and exits with 1 if a check fails.
set -eu
cd "$(dirname "$0")/.."
ROOT=$(pwd)
TEMPLATE="${1:?the MDPI template .docx is required}"
PACKAGE="${2:-examples/packages/snark-model}"
NAME=$(basename "$PACKAGE")
WORK="$ROOT/build/paper-docx"
OUT="${3:-$WORK/$NAME.docx}"

PANDOC="${PANDOC:-$(command -v pandoc || ls "$ROOT"/snark-pandoc/pandoc/*/pandoc* 2>/dev/null | head -1 || true)}"
[ -n "$PANDOC" ] || { echo "Pandoc is not found: set PANDOC or put pandoc on the PATH"; exit 2; }

echo "== building snark and the HTML of $PACKAGE"
./gradlew --offline -q :snark-cli:installDist
rm -rf "$WORK/$NAME" && mkdir -p "$WORK"
"$ROOT/snark-cli/build/install/snark/bin/snark" build "$PACKAGE" --format html --out "$WORK/$NAME" \
  2> >(grep -v 'SLF4J' >&2)

echo "== converting with $PANDOC"
"$PANDOC" "$WORK/$NAME/html/index.html" --from html --to docx \
  --metadata-file "$PACKAGE/document.yaml" \
  --lua-filter "$ROOT/scripts/paper-docx/mdpi.lua" \
  --reference-doc "$TEMPLATE" \
  --resource-path "$WORK/$NAME/html" \
  --output "$OUT"
"$PANDOC" lua "$ROOT/scripts/paper-docx/tables.lua" "$OUT"
echo "Wrote $OUT"
# styles, section numbers and counts against the HTML; the placeholders for the authors are listed
"$PANDOC" lua "$ROOT/scripts/paper-docx/check.lua" "$OUT" "$WORK/$NAME/html/index.html"
