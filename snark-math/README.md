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
