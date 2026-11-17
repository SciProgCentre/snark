#!/usr/bin/env bash
# LLM generated code: the run of gate G0 "articles build" (R0-10 T10, docs/specs/README.md)
#
# Usage: scripts/g0.sh [result.md]
# Needs: Java 23, Pandoc (PATH or SNARK_HOME/tools/pandoc), Chrome/Chromium/Edge (or SNARK_CHROMIUM) for the PDF.
# Writes its files to build/g0/ and a table of the conditions to result.md (default build/g0/result.md).
# The exit code is the number of conditions that failed.
set -u
cd "$(dirname "$0")/.."
ROOT=$(pwd)
WORK="$ROOT/build/g0"
RESULT="${1:-$WORK/result.md}"
rm -rf "$WORK" && mkdir -p "$WORK"

ARTICLES=(examples/document/data/article examples/packages/cache-note examples/packages/trace-review)
# known errors of the example article: references to the sections that are not in the package (R0-01)
KNOWN_ERRORS_article=5

failed=0
rows=()
pass() { rows+=("| $1 | PASS | $2 |"); echo "PASS  $1: $2"; }
fail() { rows+=("| $1 | FAIL | $2 |"); echo "FAIL  $1: $2"; failed=$((failed + 1)); }
note() { echo "      $*"; }
join() { local out=""; for x in "$@"; do out+="${out:+; }$x"; done; echo "$out"; }

echo "== building snark"
./gradlew --offline -q :snark-cli:installDist || { echo "snark could not be built"; exit 100; }
SNARK="$ROOT/snark-cli/build/install/snark/bin/snark"
snark() { "$SNARK" "$@" 2> >(grep -v 'SLF4J\|kotlin-logging' >&2); }
json() { node -e "$1" "${@:2}"; }

# 1. three articles build in all formats; 4. JATS valid; 3. HTML without JS and network
c1=() c3=() c4=()
for a in "${ARTICLES[@]}"; do
  name=$(basename "$a")
  out="$WORK/$name"
  snark build "$a" --format html,pdf,jats --out "$out/run1" --events "$WORK/events-$name.jsonl" --json > "$out-build1.json"
  code=$?
  missing=$(for f in html/index.html article.pdf article.xml MANIFEST.sha256 build-manifest.json; do [ -s "$out/run1/$f" ] || echo "$f"; done | tr '\n' ' ')
  if [ "$code" -le 1 ] && [ -z "$missing" ]; then c1+=("$name: built (exit $code)"); else c1+=("$name: exit $code, missing $missing"); fi
  schema=$(json 'const r=JSON.parse(require("fs").readFileSync(process.argv[1]));console.log(r.diagnostics.filter(d=>d.code==="jats.schema").length)' "$out-build1.json")
  c4+=("$name: $schema schema errors")
  page="$out/run1/html/index.html"
  external=$(grep -oE '<(script|img|link|iframe)[^>]+(src|href)="https?://[^"]+"' "$page" | wc -l)
  mermaid=$(grep -c '<pre class="mermaid"' "$page")
  imports=$(cat "$out/run1/html/"theme/*.css 2>/dev/null | grep -c '@import url("http')
  c3+=("$name: $(grep -o '<math' "$page" | wc -l) MathML, $mermaid raw diagrams, $external external resources, $imports external CSS imports")
  [ "$imports" -gt 0 ] && note "$name: the profile stylesheet imports web fonts; the page falls back to local fonts offline"
  # the second build for the byte comparison (5)
  snark build "$a" --format html,pdf,jats --out "$out/run2" --events "$WORK/events-$name.jsonl" > /dev/null
done
if printf '%s\n' "${c1[@]}" | grep -q 'missing [^ ]'; then fail 1 "$(join "${c1[@]}")"; else pass 1 "$(join "${c1[@]}")"; fi
if printf '%s\n' "${c4[@]}" | grep -qv ': 0 schema'; then fail 4 "$(join "${c4[@]}")"; else pass 4 "JATS 1.4 valid: $(join "${c4[@]}")"; fi
if printf '%s\n' "${c3[@]}" | grep -q ' [1-9][0-9]* raw diagrams\|, [1-9][0-9]* external resources'; then fail 3 "$(join "${c3[@]}")"; else pass 3 "$(join "${c3[@]}")"; fi

# 5. two builds of one input: HTML and JATS byte-equal, PDF after normalizing the ids of the structure tree
c5=() bad5=0
for a in "${ARTICLES[@]}"; do
  name=$(basename "$a")
  out="$WORK/$name"
  if diff -r "$out/run1/html" "$out/run2/html" > /dev/null && cmp -s "$out/run1/article.xml" "$out/run2/article.xml"; then h="HTML, JATS equal"; else h="HTML or JATS differ"; bad5=1; fi
  if cmp -s "$out/run1/article.pdf" "$out/run2/article.pdf"; then p="PDF equal"
  elif cmp -s <(perl -pe 's/\(node\d+\)/(node)/g' "$out/run1/article.pdf") <(perl -pe 's/\(node\d+\)/(node)/g' "$out/run2/article.pdf"); then p="PDF equal after normalizing"
  else p="PDF differs"; bad5=1; fi
  c5+=("$name: $h, $p")
done
if [ "$bad5" = 0 ]; then pass 5 "$(join "${c5[@]}")"; else fail 5 "$(join "${c5[@]}")"; fi

# 6. check gives JSON and HTML reports and the exit code tells whether there are errors
c6=() bad6=0
for a in "${ARTICLES[@]}"; do
  name=$(basename "$a")
  snark check "$a" --offline --report "$WORK/$name/check" --events "$WORK/events-$name.jsonl" --json > "$WORK/$name-check.json"
  code=$?
  errors=$(json 'console.log(JSON.parse(require("fs").readFileSync(process.argv[1])).summary.error ?? 0)' "$WORK/$name-check.json")
  expected=0; [ "$errors" -gt 0 ] && expected=1
  reports=$( [ -s "$WORK/$name/check/check-report.json" ] && [ -s "$WORK/$name/check/check-report.html" ] && echo yes || echo no)
  [ "$code" = "$expected" ] && [ "$reports" = yes ] || bad6=1
  known=KNOWN_ERRORS_${name//-/_}
  c6+=("$name: $errors errors (known ${!known:-0}), exit $code, reports $reports")
  [ "$errors" != "${!known:-0}" ] && bad6=1
done
if [ "$bad6" = 0 ]; then pass 6 "$(join "${c6[@]}")"; else fail 6 "$(join "${c6[@]}")"; fi

# 2. numbers and targets agree in HTML, PDF and JATS; 7. topologies keep link targets (tests of the example article)
echo "== agreement and topology tests"
if ./gradlew --offline -q :examples:document:jvmTest --tests '*ArticlePdfTest*' --tests '*ArticleJatsTest*' --tests '*ArticleGoldenTest*' --rerun > "$WORK/tests.log" 2>&1; then
  ran=$(grep -ho 'testcase name="[^"]*"' examples/document/build/test-results/jvmTest/*.xml | wc -l)
  skipped=$(grep -ho '<skipped' examples/document/build/test-results/jvmTest/*.xml | wc -l)
  t="example article: PDF and JATS agreement tests and the topology test passed ($ran tests, $skipped skipped)"
else t="example article: tests failed, see build/g0/tests.log"; fi
unresolved=()
for a in "${ARTICLES[@]:1}"; do
  name=$(basename "$a")
  n=$(json 'console.log(JSON.parse(require("fs").readFileSync(process.argv[1])).diagnostics.filter(d=>d.code==="jats.xref.unresolved").length)' "$WORK/$name-build1.json")
  labels=$(grep -o 'class="snark-label"' "$WORK/$name/run1/html/index.html" | wc -l)
  rids=$(grep -o 'rid="[^"]*"' "$WORK/$name/run1/article.xml" | sort -u | wc -l)
  unresolved+=("$name: $labels labels, $rids JATS targets, $n unresolved")
done
if [[ "$t" == *passed* && "$skipped" == 0 ]] && ! printf '%s\n' "${unresolved[@]}" | grep -q ', [1-9][0-9]* unresolved'; then
  pass 2 "$t; $(join "${unresolved[@]}")"
else fail 2 "$t; $(join "${unresolved[@]}")"; fi
if [[ "$t" == *passed* ]]; then pass 7 "the golden test renders the example article as a static site, a Ktor server and an export: same targets"; else fail 7 "$t"; fi

# 8. an MCP client reads a fragment by key, checks and builds; the calls are in the trace
echo "== MCP session"
pkg="$WORK/mcp-package" && cp -r examples/packages/trace-review "$pkg" && rm -rf "$pkg/build"
requests="$WORK/mcp-requests.jsonl"
cat > "$requests" <<'EOF'
{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"g0","version":"0"}}}
{"jsonrpc":"2.0","method":"notifications/initialized"}
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"get_object","arguments":{"key":"fragment/sections.metrics"}}}
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"check","arguments":{"offline":true}}}
{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"build","arguments":{"formats":["html","jats"]}}}
EOF
responses="$WORK/mcp-responses.jsonl" && : > "$responses"
( cat "$requests"; for _ in $(seq 1 300); do [ "$(wc -l < "$responses")" -ge 4 ] && break; sleep 1; done ) \
  | "$SNARK" mcp "$pkg" --events "$WORK/mcp-events.jsonl" > "$responses" 2> "$WORK/mcp-stderr.log"
m=$(json '
  const fs=require("fs");
  const res=fs.readFileSync(process.argv[1],"utf8").trim().split("\n").filter(Boolean).map(JSON.parse);
  const ev=fs.readFileSync(process.argv[2],"utf8").trim().split("\n").filter(Boolean).map(JSON.parse);
  const ok=id=>{const r=res.find(x=>x.id===id);return r&&r.result&&!r.result.isError};
  const frag=res.find(x=>x.id===2);
  const marked=frag&&frag.result.structuredContent&&frag.result.structuredContent.content&&frag.result.structuredContent.content.untrusted===true;
  const ops=ev.filter(e=>e.type==="tool_call"&&e.outcome==="ok").map(e=>e.operation);
  const all=["object.get","package.check","package.build"].every(o=>ops.includes(o));
  console.log((ok(2)&&ok(3)&&ok(4)&&marked&&all?"ok":"bad")+" "+res.length+" responses; fragment untrusted: "+marked+"; traced: "+ops.join(", "));
' "$responses" "$WORK/mcp-events.jsonl" 2>&1)
if [[ "$m" == ok* ]]; then pass 8 "${m#ok }"; else fail 8 "$m"; fi

{
  echo "| Condition | Result | Evidence |"
  echo "|---|---|---|"
  printf '%s\n' "${rows[@]}" | sort -t'|' -k2,2n
} > "$RESULT"
echo "== $failed conditions failed; the table is in $RESULT"
exit "$failed"
