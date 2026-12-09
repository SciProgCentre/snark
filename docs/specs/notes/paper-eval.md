# Measurements for section 7 of the paper (R1-14)

The numbers of section 7 of the paper "Typed Content Trees, Derivation Graphs and Late Link Binding" (MDPI
Technologies), measured on the package `examples/packages/snark-model`.

## Retargeting (section 7.5, T3)

`node scripts/paper-retarget.mjs` builds the package as HTML, PDF and JATS five times under `mdpi-technologies` and
five times under `snark-journal-se`, the profiles taking turns, checks it offline under each and writes
`build/paper-eval/retarget.json`. The profile is chosen with `--profile`; the package names `mdpi-technologies`.

Run of 2026-12-09 (commit after `39358a5`, Windows 11, Java 23, Chromium 158):

| Metric | `mdpi-technologies` | `snark-journal-se` |
|--------|---------------------|--------------------|
| `sourceLinesChanged` | 0 | 0 |
| `profileLines` (profile, citation style, theme) | 178 (`profile.yaml` 50, CSL style 68, locale 60; no theme) | 629 (`profile.yaml` 83, CSL style 68, locale 60, stylesheets 402, Mermaid 16) |
| `profileHours` | [OWNER: hours spent on the MDPI profile] | — |
| `diagnosticsDiff` | none | 3 errors `manifest.required`: no `title.ru`, `abstract.ru`, `keywords.ru` |
| `buildTime`, median of 5 (min–max) | 7.2 s (4.3–8.1) | 7.4 s (7.2–9.1) |
| Build exit codes | 0 in all runs | 0 in all runs |

How to read them:

- **The source is not edited.** Moving the paper from one journal to the other changes no line of the package: the
  journal is a layer (problem P6).
- **Formatting moves with the profile; content is checked.** The only diagnostics that differ are requirements of the
  journal to the *content*: `snark-journal-se` wants a Russian title, abstract and keywords. A profile can't write
  them; the author does, and `snark check` says which ones. The build itself has no diagnostics under either profile;
  the errors come from the check.
- **Gaps of a profile are visible in the output, not in a diagnostic.** `snark-journal-se` has no caption prefix for
  `corollary` and `assumption`, so those three captions are the bare number (`captionsWithoutPrefix` in the JSON).
  Nothing reports this; the script counts it. It is the profile that is incomplete, not the package.
- **Build time does not depend on the profile.** The medians differ by 0.2 s, less than the spread of one profile.
  An earlier run that built all five `mdpi-technologies` builds first gave 10.2 s against 7.5 s; taking turns
  removed that difference, so it was the load of the machine.
- **The cost of a journal is paid once.** Comparing with the 14 hours per manuscript of [11] makes sense only so:
  a profile is written once per journal, and retargeting a manuscript does not edit its source.
