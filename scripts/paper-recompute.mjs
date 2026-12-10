#!/usr/bin/env node
// LLM generated code: measurements of recomputation after one edit of each revision class (R1-14 T4, Table 6)
//
// Usage: node scripts/paper-recompute.mjs [runs]
// Needs: Java 23 and Chrome, Chromium or Edge (or SNARK_CHROMIUM) for the PDF.
// For each edit: copies the old and the new version of its package to build/paper-eval/recompute/<edit>, builds the
// old version (its formula cache is then warm), builds the new version `runs` times (default 5, after two warm-up
// builds that are not counted) with an empty cache and with the warm cache of the old version, taking turns, and
// compares the versions with `snark compare`. Writes build/paper-eval/table6.csv and table6.json.
// Owner decisions 2026-12-09 and 2026-12-10: the surface and claim edits are made in the paper, the processed and
// observation edits in the reference package of R1-13 (the paper has no data or code artifacts) and a formula edit in
// cache-note (the paper has no TeX formula).
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const RUNS = Number(process.argv[2] ?? 5);
const WARMUP = 2;
const WORK = path.join(ROOT, 'build', 'paper-eval');
const windows = process.platform === 'win32';
const PAPER = 'examples/packages/snark-model';
const PAPER_PROFILE = 'examples/profiles/mdpi-technologies';
const REVISIONS = 'snark-agents/src/jvmTest/resources/revisions';
// the profile of cache-note; the reference package names no journal, and this profile makes its JATS valid. A copy
// outside examples/ does not find a profile by its name, so the profile is given as a directory
const JOURNAL_PROFILE = 'examples/profiles/snark-journal-se';
const CACHE = path.join('.snark', 'cache', 'math');

/** The edits: a package, its profile and either text replacements in files of the package or a patch directory. */
const EDITS = [
  {
    edit: 'Reworded paragraph', intended: 'surface', package: PAPER, profile: PAPER_PROFILE,
    replace: [['sections/introduction.md', 'The infrastructure of scientific publishing is oriented towards the final result',
      'The infrastructure of scientific publishing is directed towards the final result']],
  },
  {
    edit: 'Reworded claim', intended: 'claim', package: PAPER, profile: PAPER_PROFILE,
    replace: [['sections/model.md', 'The affected claims of the edit are the set', 'The claims affected by the edit are the set']],
  },
  { edit: 'Corrected processing parameter', intended: 'processed', package: `${REVISIONS}/base`, profile: JOURNAL_PROFILE, patch: `${REVISIONS}/patches/processed` },
  { edit: 'Replaced measurement', intended: 'observation', package: `${REVISIONS}/base`, profile: JOURNAL_PROFILE, patch: `${REVISIONS}/patches/observation` },
  {
    // the paper has no TeX formula: this edit shows the formula cache (owner decision 2026-12-10)
    edit: 'Edited formula', intended: 'surface', package: 'examples/packages/cache-note', profile: JOURNAL_PROFILE,
    replace: [['sections/cause.md', 'T \\sim B \\cdot N', 'T \\propto B \\cdot N']],
  },
];
const PAPER_CLASS = { surface: 'Surface', claim: 'Interpretive', processed: 'Computational', observation: 'Empirical' };

/** Runs a program; on Windows a `.bat` launcher runs through cmd.exe. */
function run(command, args, options = {}) {
  const [program, all] = command.endsWith('.bat') ? ['cmd.exe', ['/d', '/c', command, ...args]] : [command, args];
  const result = spawnSync(program, all, { cwd: ROOT, encoding: 'utf8', maxBuffer: 1 << 28, ...options });
  if (result.error) throw result.error;
  return result;
}

/** Copies a directory without the directories that are not a part of a package version. */
function copy(from, to) {
  fs.cpSync(from, to, { recursive: true, filter: source => !['build', '.snark', '.git'].includes(path.basename(source)) || source === from });
}

/** Files of a directory, relative and sorted. */
function files(dir) {
  const out = [];
  (function walk(rel) {
    for (const entry of fs.readdirSync(path.join(dir, rel), { withFileTypes: true })) {
      const name = path.posix.join(rel, entry.name);
      if (entry.isDirectory()) walk(name); else out.push(name);
    }
  })('');
  return out.sort();
}

const median = values => { const s = [...values].sort((a, b) => a - b); const m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };
const seconds = ms => Math.round(ms / 100) / 10;

/** The content of an output as compared: a PDF with the ids of its structure tree normalized, as the G0 gate does. */
function content(file) {
  const bytes = fs.readFileSync(file);
  return file.endsWith('.pdf') ? Buffer.from(bytes.toString('latin1').replace(/\(node\d+\)/g, '(node)'), 'latin1') : bytes;
}

/** Outputs of two builds that differ, without the two manifests of a build. */
function changedOutputs(a, b) {
  const skip = new Set(['build-manifest.json', 'MANIFEST.sha256']);
  const all = new Set([...files(a), ...files(b)].filter(f => !skip.has(f)));
  return [...all].filter(f => !fs.existsSync(path.join(a, f)) || !fs.existsSync(path.join(b, f)) ||
    !content(path.join(a, f)).equals(content(path.join(b, f)))).sort();
}

/**
 * Changed outputs that differ only by the identifier of the PDF (`/ID` of the trailer): SNARK derives it from the
 * version hash of the package, so every edit changes it, also one that the page does not show.
 */
function onlyPdfId(a, b, changed) {
  const strip = file => content(file).toString('latin1').replace(/\/ID \[<[0-9A-F]+> <[0-9A-F]+>\]/g, '/ID []');
  return changed.filter(f => f.endsWith('.pdf') && fs.existsSync(path.join(a, f)) && fs.existsSync(path.join(b, f)) &&
    strip(path.join(a, f)) === strip(path.join(b, f)));
}

/** Formulas of a built page: `math` elements in order, and the set of (display, TeX) pairs of their annotations. */
function formulas(outDir) {
  const html = fs.readFileSync(path.join(outDir, 'html', 'index.html'), 'utf8');
  const elements = [...html.matchAll(/<math\b[\s\S]*?<\/math>/g)].map(m => m[0]);
  const pairs = new Set(elements.map(e => `${/display="block"/.test(e) ? 'block' : 'inline'} ${(/<annotation[^>]*>([\s\S]*?)<\/annotation>/.exec(e) ?? [])[1] ?? ''}`));
  return { elements, pairs };
}

console.log('== building snark');
if (run(path.join(ROOT, windows ? 'gradlew.bat' : 'gradlew'), ['--offline', '-q', ':snark-cli:installDist'], { stdio: 'inherit' }).status !== 0) {
  console.error('snark could not be built');
  process.exit(100);
}
const SNARK = path.join(ROOT, 'snark-cli', 'build', 'install', 'snark', 'bin', windows ? 'snark.bat' : 'snark');
const DIR = path.join(WORK, 'recompute');
fs.rmSync(DIR, { recursive: true, force: true });
fs.mkdirSync(DIR, { recursive: true });

function snark(args, profile, events) {
  const result = run(SNARK, [...args, ...(profile ? ['--profile', path.join(ROOT, profile)] : []), '--events', events]);
  return result;
}

const rows = [];
for (const [index, spec] of EDITS.entries()) {
  const dir = path.join(DIR, `${index + 1}-${spec.intended}`);
  const oldDir = path.join(dir, 'old');
  const newDir = path.join(dir, 'new');
  const events = path.join(dir, 'events.jsonl');
  copy(path.join(ROOT, spec.package), oldDir);
  copy(path.join(ROOT, spec.package), newDir);
  for (const [file, from, to] of spec.replace ?? []) {
    const target = path.join(newDir, file);
    const text = fs.readFileSync(target, 'utf8');
    if (!text.includes(from)) throw new Error(`${spec.edit}: '${from}' is not in ${file}`);
    fs.writeFileSync(target, text.replace(from, to));
  }
  if (spec.patch) fs.cpSync(path.join(ROOT, spec.patch), newDir, { recursive: true });

  // the old version, built once: its formula cache is the warm cache of the new version
  const oldOut = path.join(dir, 'out-old');
  const oldBuild = snark(['build', oldDir, '--format', 'html,pdf,jats', '--out', oldOut, '--json'], spec.profile, events);
  if (oldBuild.status !== 0) throw new Error(`${spec.edit}: the old version does not build: ${oldBuild.stderr}`);
  const warmCache = path.join(dir, 'warm-cache');
  if (fs.existsSync(path.join(oldDir, CACHE))) fs.cpSync(path.join(oldDir, CACHE), warmCache, { recursive: true });

  // the new version, with an empty cache and with the warm one, taking turns
  const times = { cold: [], warm: [] };
  const misses = { cold: [], warm: [] };
  for (let i = 1; i <= WARMUP + RUNS; i++) {
    for (const mode of ['cold', 'warm']) {
      fs.rmSync(path.join(newDir, CACHE), { recursive: true, force: true });
      if (mode === 'warm' && fs.existsSync(warmCache)) fs.cpSync(warmCache, path.join(newDir, CACHE), { recursive: true });
      const out = path.join(dir, `out-${mode}-${i}`);
      const start = process.hrtime.bigint();
      const build = snark(['build', newDir, '--format', 'html,pdf,jats', '--out', out, '--json'], spec.profile, events);
      const ms = Number((process.hrtime.bigint() - start) / 1_000_000n);
      if (build.status !== 0) throw new Error(`${spec.edit}: the new version does not build (${mode}): ${build.stderr}`);
      if (i > WARMUP) { times[mode].push(ms); misses[mode].push(JSON.parse(build.stdout).manifest.cache.math.misses); }
      console.log(`${spec.edit}: ${mode} build ${i}, ${ms} ms`);
    }
  }
  const coldOut = path.join(dir, `out-cold-${WARMUP + RUNS}`);
  const warmOut = path.join(dir, `out-warm-${WARMUP + RUNS}`);

  // the comparison: Δ, the class, ↑Δ and the nodes whose rendered HTML changed
  const compare = snark(['compare', oldDir, newDir, '--json', ...(spec.profile ? ['--old-profile', path.join(ROOT, spec.profile)] : [])], spec.profile, events);
  if (compare.status !== 0) throw new Error(`${spec.edit}: snark compare failed: ${compare.stderr}`);
  const result = JSON.parse(compare.stdout);
  const impact = new Set(result.impact.map(n => n.node.key));
  const outside = result.rendered.filter(n => !impact.has(n.key));

  const oldFormulas = formulas(oldOut);
  const cold = formulas(coldOut);
  const warm = formulas(warmOut);
  const stale = Math.max(cold.elements.length, warm.elements.length) -
    cold.elements.filter((e, i) => warm.elements[i] === e).length;
  const outputs = changedOutputs(oldOut, warmOut);

  rows.push({
    edit: spec.edit,
    package: spec.package,
    intended: spec.intended,
    class: result.revisionClass,
    paperClass: PAPER_CLASS[result.revisionClass] ?? null,
    delta: result.delta.length,
    impact: impact.size,
    changedNodes: result.rendered.length,
    formulasChanged: [...warm.pairs].filter(p => !oldFormulas.pairs.has(p)).length,
    formulasRendered: misses.warm[0],
    changedOutputs: outputs.length,
    coldBuild: { medianS: seconds(median(times.cold)), minS: seconds(Math.min(...times.cold)), maxS: seconds(Math.max(...times.cold)) },
    warmBuild: { medianS: seconds(median(times.warm)), minS: seconds(Math.min(...times.warm)), maxS: seconds(Math.max(...times.warm)) },
    outsideImpact: outside.filter(n => !n.numbersOnly).length,
    numberShifts: outside.filter(n => n.numbersOnly).length,
    staleFormulas: stale,
    details: {
      deltaNodes: result.delta.map(n => `${n.change} ${n.key} (${n.kind})`),
      outsideNodes: outside.map(n => `${n.key} (${n.kind}${n.numbersOnly ? ', numbers only' : ''})`),
      changedOutputFiles: outputs,
      changedOnlyByPdfId: onlyPdfId(oldOut, warmOut, outputs),
      formulaMisses: misses,
      newViolations: result.newViolations.map(v => v.message),
    },
  });
}

const columns = ['edit', 'package', 'class', 'paperClass', 'delta', 'impact', 'changedNodes', 'formulasChanged', 'formulasRendered',
  'changedOutputs', 'coldBuildS', 'coldMinS', 'coldMaxS', 'warmBuildS', 'warmMinS', 'warmMaxS', 'outsideImpact', 'numberShifts', 'staleFormulas'];
const csv = [columns.join(',')].concat(rows.map(r => [
  `"${r.edit}"`, r.package, r.class ?? '', r.paperClass ?? '', r.delta, r.impact, r.changedNodes, r.formulasChanged, r.formulasRendered,
  r.changedOutputs, r.coldBuild.medianS, r.coldBuild.minS, r.coldBuild.maxS, r.warmBuild.medianS, r.warmBuild.minS, r.warmBuild.maxS,
  r.outsideImpact, r.numberShifts, r.staleFormulas,
].join(','))).join('\n') + '\n';
fs.writeFileSync(path.join(WORK, 'table6.csv'), csv);
fs.writeFileSync(path.join(WORK, 'table6.json'), JSON.stringify({ schemaVersion: 1, runs: RUNS, warmup: WARMUP, rows }, null, 2) + '\n');
console.log(csv);
const failed = rows.filter(r => r.class !== r.intended || r.outsideImpact > 0 || r.staleFormulas > 0);
if (failed.length) { console.error(`Checks failed: ${failed.map(r => r.edit).join(', ')}`); process.exit(1); }
