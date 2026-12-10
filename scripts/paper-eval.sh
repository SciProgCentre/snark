#!/usr/bin/env bash
# LLM generated code: the evaluation of section 7 of the paper (R1-14 T5), in the manner of scripts/g0.sh
#
# Usage: scripts/paper-eval.sh [runs]
# Needs: Java 23, Node.js, Pandoc (PATH or SNARK_HOME/tools/pandoc), Chrome/Chromium/Edge (or SNARK_CHROMIUM).
# Runs the topology tests of R1-11, the graph statistics of R1-12 for the paper and the three G0 articles, the
# retargeting (T3) and recomputation (T4) measurements with `runs` builds each (default 5) and two builds of the paper
# for the byte comparison. Writes build/paper-eval/result.md (tables for the paper) and result.json.
# The exit code is the number of conditions that failed.
set -u
cd "$(dirname "$0")/.."
ROOT=$(pwd)
WORK="$ROOT/build/paper-eval"
RUNS="${1:-5}"
rm -rf "$WORK" && mkdir -p "$WORK"

PAPER=examples/packages/snark-model
PACKAGES=("$PAPER" examples/document/data/article examples/packages/cache-note examples/packages/trace-review)

failed=0
rows=()
pass() { rows+=("| $1 | PASS | $2 |"); echo "PASS  $1: $2"; }
fail() { rows+=("| $1 | FAIL | $2 |"); echo "FAIL  $1: $2"; failed=$((failed + 1)); }
json() { node -e "$1" "${@:2}"; }
join() { local out=""; for x in "$@"; do out+="${out:+; }$x"; done; echo "$out"; }

echo "== building snark"
./gradlew --offline -q :snark-cli:installDist || { echo "snark could not be built"; exit 100; }
SNARK="$ROOT/snark-cli/build/install/snark/bin/snark"
snark() { "$SNARK" "$@" 2> >(grep -v 'SLF4J\|kotlin-logging' >&2); }

# 1. topologies (R1-11, section 7.3): no mismatches, no leaks, no violations
echo "== topology tests"
TOPOLOGY="$ROOT/snark-ktor/build/topology"
if ./gradlew --offline -q :snark-ktor:jvmTest --tests '*TopologyConformanceTest*' --rerun > "$WORK/topology.log" 2>&1; then
  cp "$TOPOLOGY"/*.json "$WORK/"
  t=$(json '
    const r=f=>JSON.parse(require("fs").readFileSync(process.argv[1]+"/"+f));
    const p=r("prop4.json"),s=r("coherence-static.json"),k=r("coherence-ktor.json");
    const v=c=>c.violations.missing+c.violations.wrongPage+c.violations.missingAnchor;
    const bad=p.mismatches+p.leaks+v(s)+v(k);
    console.log((bad?"bad":"ok")+" "+p.static.pages+" pages, "+p.static.positions+" positions; mismatches "+p.mismatches+", leaks "+p.leaks+", violations static "+v(s)+", Ktor "+v(k));
  ' "$WORK")
else t="bad tests failed, see build/paper-eval/topology.log"; fi
if [[ "$t" == ok* ]]; then pass 1 "${t#ok }"; else fail 1 "${t#bad }"; fi

# 2. graph statistics (R1-12, section 7.2): every package has a graph and no cycle
c2=() bad2=0
for p in "${PACKAGES[@]}"; do
  name=$(basename "$p")
  if snark graph "$p" --stats --json > "$WORK/graph-$name.json"; then
    s=$(json 'const j=JSON.parse(require("fs").readFileSync(process.argv[1]));console.log(`N ${j.N}, d ${j.d}, L ${j.L}, cycles ${j.cycles}`)' "$WORK/graph-$name.json")
    [[ "$s" == *"cycles 0" ]] || bad2=1
    c2+=("$name: $s")
  else c2+=("$name: no graph"); bad2=1; fi
done
if [ "$bad2" = 0 ]; then pass 2 "$(join "${c2[@]}")"; else fail 2 "$(join "${c2[@]}")"; fi

# 3. two builds of the paper: HTML and JATS byte-equal, PDF after normalizing the ids of the structure tree
echo "== builds of the paper"
for run in 1 2; do snark build "$PAPER" --format html,pdf,jats --out "$WORK/paper/run$run" > /dev/null; done
out="$WORK/paper"
if diff -r "$out/run1/html" "$out/run2/html" > /dev/null && cmp -s "$out/run1/article.xml" "$out/run2/article.xml"; then h="HTML, JATS equal"; else h="HTML or JATS differ"; fi
if cmp -s "$out/run1/article.pdf" "$out/run2/article.pdf"; then pdf="PDF equal"
elif cmp -s <(perl -pe 's/\(node\d+\)/(node)/g' "$out/run1/article.pdf") <(perl -pe 's/\(node\d+\)/(node)/g' "$out/run2/article.pdf"); then pdf="PDF equal after normalizing"
else pdf="PDF differs"; fi
if [[ "$h" == *equal && "$pdf" != *differs ]]; then pass 3 "$h, $pdf"; else fail 3 "$h, $pdf"; fi
# the paper has no TeX formula: the version of Pandoc is taken from a build of cache-note
snark build examples/packages/cache-note --format html --out "$WORK/tools" > /dev/null

# 4. retargeting (T3, section 7.5): no source line changes, every build succeeds
echo "== retargeting"
node scripts/paper-retarget.mjs "$RUNS" > "$WORK/retarget.log" 2>&1
r=$(json '
  const j=JSON.parse(require("fs").readFileSync(process.argv[1]));
  const codes=Object.values(j.profiles).flatMap(p=>p.buildExitCodes);
  const ok=j.sourceLinesChanged===0&&codes.every(c=>c===0);
  console.log((ok?"ok":"bad")+" source lines changed "+j.sourceLinesChanged+"; build exit codes "+[...new Set(codes)].join(","));
' "$WORK/retarget.json" 2>&1)
if [[ "$r" == ok* ]]; then pass 4 "${r#ok }"; else fail 4 "${r#bad }"; fi

# 5. recomputation (T4, section 7.4): every edit gets its class, outsideImpact and staleFormulas are 0
echo "== recomputation"
if node scripts/paper-recompute.mjs "$RUNS" > "$WORK/recompute.log" 2>&1; then
  pass 5 "5 edits: classes as intended, outsideImpact 0, staleFormulas 0"
else fail 5 "see build/paper-eval/recompute.log"; fi

{
  echo "| Condition | Result | Evidence |"
  echo "|---|---|---|"
  printf '%s\n' "${rows[@]}"
} > "$WORK/conditions.md"

# the header, the tables for the paper and result.json
COMMIT=$(git rev-parse --short HEAD)
DIRTY=$(git diff --quiet HEAD -- . ':!CHANGELOG.md' && echo "" || echo " (with uncommitted changes)")
JDK=$(java -version 2>&1 | head -1)
# a diagram from the cache does not call mermaid-cli, so its version is asked directly
MMDC=$(mmdc --version 2>/dev/null | tail -1)
json '
const fs=require("fs"),os=require("os"),path=require("path");
const [work,commit,jdk,failed,mmdc]=process.argv.slice(1);
const read=f=>{try{return JSON.parse(fs.readFileSync(path.join(work,f),"utf8"))}catch{return null}};
// the versions of the external tools, from the manifests of the builds
const tools={};
for(const dir of ["paper/run1","tools",...fs.readdirSync(path.join(work,"recompute")).map(d=>"recompute/"+d+"/out-old")]){
  const m=read(dir+"/build-manifest.json"); if(m) for(const[k,v] of Object.entries(m.tools)) if(v) tools[k]=v;
}
for(const id of ["mdpi-technologies","snark-journal-se"]){const m=read(id+"/run1/build-manifest.json"); if(m) for(const[k,v] of Object.entries(m.tools)) if(v) tools[k]=v;}
const env={commit,snark:tools.snark??null,jdk,pandoc:tools.pandoc??null,pdf:tools.pdf??null,mermaidCli:tools.mmdc??(mmdc||null),os:`${os.type()} ${os.release()} ${os.arch()}`};
const graphs=Object.fromEntries(fs.readdirSync(work).filter(f=>/^graph-.*\.json$/.test(f)).sort().map(f=>[f.slice(6,-5),read(f)]));
const table6=read("table6.json"), retarget=read("retarget.json");
const result={schemaVersion:1,environment:env,failedConditions:Number(failed),topology:{prop4:read("prop4.json"),static:read("coherence-static.json"),ktor:read("coherence-ktor.json")},graphs,retarget,recompute:table6};
fs.writeFileSync(path.join(work,"result.json"),JSON.stringify(result,null,2)+"\n");
const t=(head,lines)=>["| "+head.join(" | ")+" |","|"+head.map(()=>"---").join("|")+"|",...lines.map(l=>"| "+l.join(" | ")+" |")].join("\n");
const spread=b=>b?`${b.medianS} (${b.minS}–${b.maxS})`:"";
const ms=b=>b?`${(b.medianMs/1000).toFixed(1)} (${(b.minMs/1000).toFixed(1)}–${(b.maxMs/1000).toFixed(1)})`:"";
const md=[];
md.push("# Evaluation of section 7 of the paper","");
md.push(`Commit ${env.commit}, snark ${env.snark}, ${env.jdk}, Pandoc ${env.pandoc}, PDF ${env.pdf}, mermaid-cli ${env.mermaidCli}, ${env.os}.`,"");
md.push("## Conditions","",fs.readFileSync(path.join(work,"conditions.md"),"utf8").trim(),"");
const p=result.topology.prop4,s=result.topology.static,k=result.topology.ktor;
if(p&&s&&k){const v=c=>`${c.violations.missing} / ${c.violations.wrongPage} / ${c.violations.missingAnchor}`;
  md.push("## Topologies (section 7.3)","",`Test site: ${p.static.pages} pages, ${p.static.positions} locator positions in each topology.`,"",
    t(["Metric","Value"],[["mismatches (pages / nodes)",`${p.mismatchedPages} / ${p.mismatches}`],["leaks",p.leaks],["violations, static (missing / wrong page / missing anchor)",v(s)],["violations, Ktor",v(k)]]),"");}
md.push("## Graphs (section 7.2)","",t(["Package","Nodes","Links","N","d","L","Cycles"],Object.entries(graphs).map(([n,g])=>[n,Object.values(g.nodes).reduce((a,b)=>a+b,0),Object.values(g.links).reduce((a,b)=>a+b,0),g.N,g.d,g.L,g.cycles])),"");
if(retarget) md.push("## Retargeting (section 7.5)","",`Source lines changed: ${retarget.sourceLinesChanged}.`,"",
  t(["Profile","Profile lines","Build, s (median, min–max)","Diagnostics only under this profile"],Object.entries(retarget.profiles).map(([id,pr])=>[id,pr.profileLinesTotal,ms(pr.buildTime),(retarget.diagnosticsDiff[id]??[]).length])),"");
if(table6) md.push("## Recomputation (section 7.4, Table 6)","",
  t(["Edit","Class","\\|Δ\\|","\\|↑Δ\\|","Changed nodes","Formulas rendered again","Changed outputs","Cold build, s","Warm build, s","outsideImpact","numberShifts","staleFormulas"],
    table6.rows.map(r=>[r.edit,r.paperClass??"none",r.delta,r.impact,r.changedNodes,r.formulasRendered,r.changedOutputs,spread(r.coldBuild),spread(r.warmBuild),r.outsideImpact,r.numberShifts,r.staleFormulas])),"",
  "Times: median of "+table6.runs+" builds after "+table6.warmup+" warm-up builds, with the minimum and the maximum.","");
fs.writeFileSync(path.join(work,"result.md"),md.join("\n"));
' "$WORK" "$COMMIT$DIRTY" "$JDK" "$failed" "$MMDC" 2> "$WORK/report.log" || { echo "result.md could not be written, see build/paper-eval/report.log"; failed=$((failed + 1)); }
echo "== $failed conditions failed; the tables are in build/paper-eval/result.md"
exit "$failed"
