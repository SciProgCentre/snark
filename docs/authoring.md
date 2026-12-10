<!-- LLM generated code: the author guide of R0-10 T9 -->
# Writing an article with SNARK

[Русская версия](authoring.ru.md)

An article is a **package**: a directory with a manifest, the text in Markdown fragments, figures and a
bibliography. The `snark` command creates it from the template of the journal, checks it against the journal's
requirements, builds HTML, PDF and JATS from it and shows it while you write.

From the first line to submission:

1. create the package from the template of the journal (`snark init`) and write with `snark preview` open;
2. number sections, figures and statements with labels, cite sources by key, say where results come from;
3. fix what `snark check` reports until it shows no errors;
4. build (`snark build`) and submit the PDF, the JATS or, for an MDPI journal, a Word manuscript;
5. when reviewers ask for changes, see what an edit affects before making it and report the class of the revision.

## Installation

`snark` needs Java 23 or newer. Until a distribution is published, build it from the SNARK repository:

```shell
git clone https://git.sciprog.center/SPC/snark.git
cd snark
./gradlew :snark-cli:installDist
# put snark-cli/build/install/snark/bin on the PATH, then
snark --version
```

Other tools are optional:

| Tool | For | Without it |
|------|-----|-----------|
| Pandoc 3 | formulas | downloaded into `~/.snark/tools/pandoc` on first use |
| Chrome, Chromium or Edge | the PDF | `snark build` reports `pdf.engine.missing`; build without `pdf` |
| mermaid-cli (`mmdc`) | drawing new diagrams | diagrams already drawn (committed in `figures/generated/`) are used |

## The four commands

```shell
snark init my-article --profile <journal profile>   # create the package from the journal template
snark preview my-article                            # see the article at http://127.0.0.1:8080/ while you write
snark check my-article --offline                    # check it for the journal
snark build my-article                              # HTML, PDF and JATS in my-article/build/snark/
```

- `init` copies the template of the journal profile, sets the identifier (the directory name by default, or
  `--id`) and the language (`--lang`), and prints the next steps.
- `preview` reloads the page whenever you save a file and shows the problems of the text in a panel.
- `check` writes `check-report.json` and `check-report.html` into `build/snark/` and prints every error and warning
  with its place and a hint. Without `--offline` it also asks Crossref and doi.org about your sources.
- `build` writes `html/index.html` (title, authors, abstract and keywords, then the text) with its files,
  `article.pdf`, `article.xml` (JATS), `MANIFEST.sha256` and
  `build-manifest.json`. Choose formats with `--format html,jats`.

Exit codes: 0 — no errors, 1 — errors found, 2 — wrong arguments, 3 — a required tool is missing. Give the journal
profile with `--profile <dir>` when the package does not find it itself.

## The package

```text
my-article/
  document.yaml         # the manifest: identifier, journal, language, title, abstract, keywords, authors,
                        # declarations, bibliography, and the list of fragments
  summary.md            # fragments of the text, in the order of `fragments`
  sections/intro.md
  figures/plot.png      # images; figures/generated/ holds drawn diagrams (commit it)
  references.bib        # sources (BibTeX or CSL-JSON)
  .snarkignore          # files that are not a part of the article (`drafts/`, `*.tmp`)
  build/, .snark/       # outputs and caches: never edit, never commit
```

The text is assembled from the fragments listed in `document.yaml`; a file in a directory is named with a dot:

```yaml
fragments:
  - { type: data, name: summary }
  - { type: data, name: sections.intro }
```

Every file of the package except `build/`, `.snark/`, `.git/` and the patterns of `.snarkignore` belongs to the
**version** of the article; its hash (`sha256:…`) is in the check report and the build manifest.

## Sections, labels and references

Numbers are never written by hand: a label gives the next number of its counter, and a reference shows the number
of a label wherever it is in the article.

```markdown
## ${section(1, "sec-method")} Method

### ${section(2)} Data

**Definition ${label("definition", "def-tree")}.** A content tree is …

As definition ${ref("def-tree")} shows (section ${ref("sec-method")}, figure ${ref("fig-plot")}) …
```

- `${section(level, "key")}` numbers a heading of that level; the key is optional.
- `${label("counter", "key")}` numbers an item: `figure`, `table`, `listing`, `equation`, `definition`, `theorem`, …
- `${caption("counter", "key")}` does the same with the prefix of the journal: `Figure 3`, `Рисунок 3`.
- `${ref("key")}` is a link that shows the number; it may point to an item defined later.
- Keys are lower-case letters, digits and hyphens: `fig-plot`, `eq-energy`, `sec-method`.

A figure is HTML with its caption; the image is referred to with `documentRef`:

```markdown
<figure>
<img src="${documentRef("figures/plot.png")}" alt="Growth of the tree">
<figcaption>${caption("figure", "fig-plot")}. Growth of the tree.</figcaption>
</figure>
```

Always describe an image in `alt`: the check reports images without it.

## Formulas

Formulas are TeX between dollars and are turned into MathML when the article is built:

```markdown
The energy $E$ of a body of mass $m$ is

$$
E = mc^2 \tag{${label("equation", "eq-energy")}}
$$

and equation ${ref("eq-energy")} …
```

An equation gets its number through `\tag{${label("equation", "key")}}`. The first build of many formulas takes a
while; rendered formulas are kept in `.snark/cache`, and later builds are fast.

## Diagrams

A diagram is a Mermaid code block:

````markdown
```mermaid
flowchart LR
  data --> model --> article
```
````

It is drawn once into `figures/generated/<key>.svg` with mermaid-cli. Commit that directory: then the article builds
on any machine, also without mermaid-cli.

## Where a result comes from

Say what a fragment or a figure is made from, so `snark impact` and `snark basis` see it. A fragment does it in its
front matter, a figure in an attribute; the keys are those of `snark graph`, such as `artifact/1` (the first
artifact of the manifest):

```markdown
---
derivedFrom: [artifact/1]
kind: claim
---
<figure data-derived-from="artifact/1"> … </figure>
```

`kind` is what the fragment is: `observation`, `processed`, `claim` or `surface`. Without it the journal profile
decides; a figure made from data is `processed`.

## Citations

Name the bibliography in `document.yaml` (`bibliography: references.bib`) and cite sources by their keys:

```markdown
Lazy evaluation ${cite("hughes1989")} and its use in build systems ${cite("mokhov2020", "dolstra2004")};
see ${citeAt("hughes1989", "p. 12")}.

## References

${bibliography()}
```

The style of citations and of the reference list comes from the journal profile; you do not format them yourself.
Every cited key must be in the bibliography, and every source of the bibliography should be cited.

## Revising an article

Before an edit, ask what it may change; after it, compare with the submitted version. Keys are those of
`snark graph` (`fragment/sections.results`, `fig-plot`, `artifact/1`):

```shell
snark impact fragment/sections.results --dir my-article   # what an edit of this fragment may change, with paths
snark basis fig-plot --dir my-article --evidence-only     # what a figure is made from
snark compare HEAD~1 my-article --format md               # the edit against the last commit, as a report
```

`snark compare` takes an older package directory or a git reference and names the **class** of the edit by the
highest kind of node it changed: `surface` (wording, layout: no observation, processing or claim changed), `claim`
(an interpretation changed, the data and processing did not), `processed` (processing changed, observations did
not), `observation` (data changed). The Markdown report lists the changed nodes and what they may affect; quote it
in the answer to reviewers.

## Another journal

The journal is a layer over the package: its profile sets required fields, caption prefixes, the citation style and
the stylesheets. To submit the same article elsewhere, name another profile; the sources stay as they are:

```shell
snark check my-article --profile examples/profiles/mdpi-technologies --offline
snark build my-article --profile examples/profiles/mdpi-technologies
```

Set `profile:` in `document.yaml` to make the change permanent. What a profile cannot write for you is reported by
the check: a journal that wants a title or an abstract in another language names the missing fields.

## A Word manuscript for MDPI

MDPI journals take a Word file in their template. The SNARK repository converts a package into it (Pandoc 3.1 or
newer; the template is the one the journal publishes):

```shell
scripts/paper-docx.sh MDPI-template.docx my-article            # build/paper-docx/my-article.docx
```

The script gives every paragraph an MDPI style, numbers sections 1, 1.1, 2…, takes the front and back matter from
`document.yaml`, then checks the file: styles, section numbers and the counts of references, tables and figures
against the HTML. It lists the texts `[AUTHORS: …]` that are still in the manuscript. Close the file in Word before
running it again.

## Typical problems of the check report

| Code | What it means | What to do |
|------|---------------|------------|
| `ref.unknown` | a reference points to a label that does not exist | define the label or correct the key |
| `label.duplicate`, `label.format` | two labels share a key, or a key has a wrong form | give each item its own key like `fig-tree` |
| `template.error` | a `${…}` expression could not be evaluated | correct the expression in the fragment named in the message |
| `cite.key.unknown`, `cite.unused` | a citation of a missing source, a source never cited | add the entry or correct the key; cite or remove the source |
| `cite.fields`, `cite.doi.format` | a source lacks fields, or its DOI is malformed or repeated | complete the entry; keep one entry per work |
| `math.render` | a formula could not be rendered | correct its TeX |
| `diagram.missing` | a diagram has no SVG in the package | build once with mermaid-cli and commit `figures/generated/` |
| `manifest.required` | the journal requires a field of `document.yaml` | fill the field named in the message |
| `manifest.format` | a field has a wrong form | e.g. `CC-BY-4.0`, `0000-0002-1825-0097`, `name@example.org` |
| `manifest.abstract.length`, `manifest.keywords.count` | the abstract is too long, or there are too few or too many keywords | shorten the abstract; add or remove keywords |
| `declarations.present`, `declarations.ai` | a required declaration is missing or incomplete | add it under `declarations`; for AI, a `statement` and `tools` |
| `structure.images`, `structure.links.internal` | a missing image or file, an image without `alt` | add the file or fix the path; describe the image |
| `structure.unreferenced` | a figure, table or listing is never referred to | refer to it where the text discusses it |
| `names.collision` | two files have the same name without the extension (`intro.md`, `intro.html`) | rename or remove one of them |
| `graph.cycle` | a figure or fragment is derived from itself through `derivedFrom` or `data-derived-from` | remove one link of the cycle the message names |
| `kind.against-evidence` | a result rests on something of a lower kind, such as a processed figure made from a definition | make it rest on data or processing, or correct `kind` |
| `artifacts.immutable` | a link to code or data can change | use a DOI, a SWHID or a URL with the full commit hash |

The HTML report (`build/snark/check-report.html`) groups the problems with their places and hints; `snark preview`
shows the problems of the text on the page. An AI assistant can read the same report and fix problems one by one
through `snark mcp` — see [AI agents](agents.md).
