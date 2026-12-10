#!/usr/bin/env node
// LLM generated code: retargeting of the paper package between journal profiles (R1-14 T3, section 7.5 of the paper)
//
// Usage: node scripts/paper-retarget.mjs [runs]
// Needs: Java 23 and Chrome, Chromium or Edge (or SNARK_CHROMIUM) for the PDF.
// Builds examples/packages/snark-model as HTML, PDF and JATS under each profile `runs` times (default 5), checks it
// offline under each profile and writes build/paper-eval/retarget.json. Only `buildTime` depends on the machine.
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const PACKAGE = 'examples/packages/snark-model';
const PROFILES = ['mdpi-technologies', 'snark-journal-se'];
const RUNS = Number(process.argv[2] ?? 5);
const WORK = path.join(ROOT, 'build', 'paper-eval');
const windows = process.platform === 'win32';

/** Runs a program; on Windows a `.bat` launcher runs through cmd.exe. */
function run(command, args, options = {}) {
  const [program, all] = command.endsWith('.bat') ? ['cmd.exe', ['/d', '/c', command, ...args]] : [command, args];
  const result = spawnSync(program, all, { cwd: ROOT, encoding: 'utf8', ...options });
  if (result.error) throw result.error;
  return result;
}

/** Files of a directory, relative and sorted, without the directories that are not a part of the package version. */
function files(dir, skip = ['build', '.snark', '.git']) {
  const out = [];
  (function walk(rel) {
    for (const entry of fs.readdirSync(path.join(dir, rel), { withFileTypes: true })) {
      const name = path.posix.join(rel, entry.name);
      if (entry.isDirectory()) { if (!skip.includes(entry.name)) walk(name); } else out.push(name);
    }
  })('');
  return out.sort();
}

const textLines = file => fs.readFileSync(file, 'utf8').split('\n').filter((l, i, all) => i < all.length - 1 || l).length;
const median = values => { const s = [...values].sort((a, b) => a - b); const m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };

console.log('== building snark');
if (run(path.join(ROOT, windows ? 'gradlew.bat' : 'gradlew'), ['--offline', '-q', ':snark-cli:installDist'], { stdio: 'inherit' }).status !== 0) {
  console.error('snark could not be built');
  process.exit(100);
}
const SNARK = path.join(ROOT, 'snark-cli', 'build', 'install', 'snark', 'bin', windows ? 'snark.bat' : 'snark');
// only the outputs of this script: build/paper-eval also holds those of the other evaluation scripts
for (const id of PROFILES) fs.rmSync(path.join(WORK, id), { recursive: true, force: true });
fs.mkdirSync(WORK, { recursive: true });

// the package as it is before any build: the builds must not change it
const packageDir = path.join(ROOT, PACKAGE);
const before = new Map(files(packageDir).map(f => [f, fs.readFileSync(path.join(packageDir, f))]));

const result = { schemaVersion: 1, package: PACKAGE, runs: RUNS, profiles: {} };
const findings = {};
const profileDirOf = id => path.join('examples', 'profiles', id);
const times = Object.fromEntries(PROFILES.map(id => [id, []]));
const exitCodes = Object.fromEntries(PROFILES.map(id => [id, []]));
const buildDiagnostics = {};
// the profiles take turns, so that the load of the machine falls on both alike
for (let i = 1; i <= RUNS; i++) {
  for (const id of PROFILES) {
    const out = path.join(WORK, id, `run${i}`);
    const start = process.hrtime.bigint();
    const build = run(SNARK, ['build', PACKAGE, '--format', 'html,pdf,jats', '--profile', profileDirOf(id), '--out', out, '--json']);
    times[id].push(Number((process.hrtime.bigint() - start) / 1_000_000n));
    exitCodes[id].push(build.status);
    if (i === 1) buildDiagnostics[id] = JSON.parse(build.stdout).diagnostics.map(d => `${d.severity} ${d.code}: ${d.message}`);
    console.log(`${id} run ${i}: exit ${build.status}, ${times[id].at(-1)} ms`);
  }
}
for (const id of PROFILES) {
  const profileDir = profileDirOf(id);
  const report = path.join(WORK, id, 'check');
  run(SNARK, ['check', PACKAGE, '--offline', '--profile', profileDir, '--report', report]);
  const checks = JSON.parse(fs.readFileSync(path.join(report, 'check-report.json'), 'utf8')).results
    .filter(r => r.severity !== 'not_run').map(r => `${r.severity} ${r.code}: ${r.message}`);

  // a caption that is the bare number: the profile has no prefix for its counter
  const html = fs.readFileSync(path.join(WORK, id, 'run1', 'html', 'index.html'), 'utf8');
  const bare = {};
  for (const m of html.matchAll(/<a class="snark-label"[^>]*data-snark-counter="([a-z]+)" data-snark-number="([^"]+)">([^<]*)<\/a>/g)) {
    if (m[1] !== 'equation' && m[3] === m[2]) bare[m[1]] = (bare[m[1]] ?? 0) + 1;
  }
  // the profile, its citation style and its theme; notes (*.md) and the package template are not a part of it
  const profileFiles = files(path.join(ROOT, profileDir), ['template'])
    .filter(f => !f.endsWith('.md') && !/\.(png|jpe?g|gif|woff2?)$/.test(f));
  result.profiles[id] = {
    profileLines: Object.fromEntries(profileFiles.map(f => [f, textLines(path.join(ROOT, profileDir, f))])),
    profileLinesTotal: profileFiles.reduce((sum, f) => sum + textLines(path.join(ROOT, profileDir, f)), 0),
    buildExitCodes: exitCodes[id],
    buildTime: { medianMs: median(times[id]), minMs: Math.min(...times[id]), maxMs: Math.max(...times[id]) },
    captionsWithoutPrefix: Object.fromEntries(Object.entries(bare).sort()),
  };
  findings[id] = new Set([...buildDiagnostics[id], ...checks]);
}

// lines of the package that differ after the builds under both profiles
let changed = 0;
for (const f of new Set([...before.keys(), ...files(packageDir)])) {
  const now = fs.existsSync(path.join(packageDir, f)) ? fs.readFileSync(path.join(packageDir, f)) : Buffer.alloc(0);
  const was = before.get(f) ?? Buffer.alloc(0);
  if (was.equals(now)) continue;
  // lines that are not the same line at the same place
  const a = was.toString('utf8').split('\n');
  const b = now.toString('utf8').split('\n');
  changed += Math.max(a.length, b.length) - a.filter((line, i) => b[i] === line).length;
}
result.sourceLinesChanged = changed;
result.diagnosticsDiff = Object.fromEntries(PROFILES.map(id => [id,
  [...findings[id]].filter(d => !PROFILES.some(other => other !== id && findings[other].has(d))).sort()]));
result.profileHours = null; // written by hand in docs/specs/notes/paper-eval.md

fs.writeFileSync(path.join(WORK, 'retarget.json'), JSON.stringify(result, null, 2) + '\n');
console.log(`Wrote ${path.relative(ROOT, path.join(WORK, 'retarget.json'))}: ${changed} source lines changed`);
