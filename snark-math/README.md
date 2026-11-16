# Module snark-math

Formulas and diagrams rendered at build time: MathML and SVG instead of client scripts

## Usage

## Artifact:

The Maven coordinates of this project are `space.kscience:snark-math:0.3.0-dev-4`.

**Gradle Kotlin DSL:**
```kotlin
repositories {
    maven("https://repo.kotlin.link")
    mavenCentral()
}

dependencies {
    implementation("space.kscience:snark-math:0.3.0-dev-4")
}
```

## Formulas

A formula is rendered to MathML when a document is built, so a page needs no script to show it. The engine is
behind the `MathRenderer` interface: it gets a batch of formulas and returns one result per formula.

```kotlin
val sources = listOf(
    MathSource("E = mc^2", display = true),
    MathSource("\\alpha", display = false)
)
val results: List<MathResult> = renderer.render(sources, MathCache.of(packageDirectory))
// MathResult.Ok(mathml) or MathResult.Failed(message)
```

A renderer is provided by a context plugin as content of type `snark.mathRenderer`.

## Cache

`MathCache.of(packageDirectory)` keeps rendered formulas in `.snark/cache/math` of the package. A formula found
there is not rendered again; failed formulas are not stored. The key includes `MathRenderer.id`, so a new version
of an engine renders everything anew. The directory can be deleted at any time and should not be committed.

## Pandoc renderer

`PandocMathRenderer` converts a whole batch with one call of Pandoc. The batch is a Markdown document written by
kotmark, a paragraph per formula, and Pandoc reads it as CommonMark with `$` math, the grammar of kotmark. Pandoc
is taken from the `PATH` or from the given directory; `Pandoc.execute` downloads it there when it is not found.

```kotlin
val renderer = PandocMathRenderer(Path("pandoc"))
renderer.id   // "pandoc-3.14"
```

A formula that TeX can't read gives `MathResult.Failed` with the reason and the position, for example
`unexpected control sequence \foo at position 1`; the other formulas of the batch are not affected. A formula
with unbalanced braces or, in display mode, with an empty line is reported without calling Pandoc.

## Math pass

`MathPass` replaces the formulas of a rendered document (`.math` elements written by Markdown) with MathML. All
formulas of a document go to the renderer in one batch:

```kotlin
val options = RenderOptions(passes = listOf(MathPass(PandocMathRenderer(), MathCache.of(packageDirectory))))
```

A formula becomes `<math display="inline|block">` with the TeX kept in `<annotation encoding="application/x-tex">`.
An equation label stays where the author puts it, in `\tag{}`:

```markdown
$$
E = mc^2 \tag{${label("equation", "eq-energy")}}
$$
```

The formula then has the id of the label and its number after it, in the format of the journal profile
(`numbering.counters.equation.format`, for example `({n})`):

```html
<div class="math math-block snark-equation" id="eq-energy"><math display="block">…</math>
  <span class="snark-equation-number"><a class="snark-label" href="#eq-energy">(1)</a></span></div>
```

A formula that can't be rendered stays as TeX in `<code class="math-error">` and is reported as `math.render`: a
warning, or an error with `MathPass(…, strict = true)`.

