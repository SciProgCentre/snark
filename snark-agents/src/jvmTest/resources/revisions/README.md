# Reference edits (R1-13 T5)

`base/` is a package with data (`artifact/1`, an observation), code (`artifact/2`, processed), a definition (a claim)
and a figure made from the data and the code (processed). Each directory of `patches/` holds the files that replace
those of `base/` in the new version:

| Patch | What it changes | Expected |
|-------|-----------------|----------|
| `surface` | the wording of a paragraph | class `surface`, the data outside ↑Δ |
| `claim` | the text of the definition | class `claim` |
| `processed` | a parameter of the code | class `processed` |
| `observation` | the data file | class `observation` |
| `against-evidence` | the figure now also rests on the definition | a new `kind.against-evidence`, no class |
