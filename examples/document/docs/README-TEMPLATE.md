<#-- LLM generated code: README template for examples/document -->
# Example document

${description}

## Running

```shell
./gradlew :examples:document:run
```

Then open http://localhost:8080. The root redirects to the `lorem/ipsum` document.

## Article

[data/article](data/article) at http://localhost:8080/article is a scientific article (in Russian) written in
Markdown with LaTeX formulas. Use it as a template for a paper:

```
article/
├── document.yaml            # descriptor: title, authors, design files, counters, order of fragments
├── summary.md               # header data and a summary
├── model/                   # Section 4 = data branch "model"
│   ├── @meta.yaml           # metadata of the branch
│   ├── intro.md             # model.intro: chapter heading and introduction
│   ├── names.md             # model.names: subsection 4.1
│   └── ...
├── architecture/            # Section 5
├── references.md            # numbered reference list
├── figures/                 # images, served at /article/figures/...
└── assets/                  # script.js, linked by the descriptor
```

<#noparse>
Each Markdown file starts with a front matter block (`title: "..."`) and contains one subsection. Numbers are
generated: `${section(2, "sec-names")}` in headings, `${label("definition", "def-tree")}` for definitions,
figures, tables, listings and equations, `${ref("def-tree")}` for cross-references. Citations use keys of the
bibliography file `references.bib`: `${cite("spivey1992")}`; `references.md` has `${bibliography()}`, and the list
is formatted by the citation style of the journal profile. Only cited sources are listed. Figures show an interactive diagram (Mermaid or a script) and the
original image.
</#noparse>

## How it works

1. `snarkApplication` reads and parses the [data](data) directory.
2. `allPackageDocuments` (the `allDocuments` of `snark-package`, which also applies the journal profile named in a
   descriptor: the article takes its stylesheet from `examples/profiles/snark-journal-se`) finds every `document.yaml` or `document.json` descriptor. Each descriptor defines one document:
   * [data/loremIpsum](data/loremIpsum) is served at `/lorem/ipsum` (set by `route` in the descriptor);
   * [data/simple](data/simple) is served at `/simple` (the directory name);
   * [data/article](data/article) is served at `/article`.
3. Fragments listed in the descriptor are rendered in order, and section and figure numbers are generated.
4. The `SnarkMath` plugin renders formulas (`$...$` and `$$` blocks) to MathML with Pandoc, so the page needs no
   script and no network. Pandoc is taken from the `PATH` or from `snark-pandoc/pandoc`.
5. Mermaid diagrams (```` ```mermaid ```` blocks and `<pre class="mermaid">`) are shown as SVG files committed in
   `figures/generated/` of the package. After a change of a diagram, run the build once on a machine with
   mermaid-cli (`mmdc`) and commit the new file; the formula cache in `.snark/` is not committed.

See [snark-documents](../../snark-documents) for the descriptor format.
