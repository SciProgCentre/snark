# Benchmark packages

Article packages with known defects: the beginning of the evaluation set for agents (R0-11 T10). Each package in
`packages/` is broken in one way and has a truth file `defects.yaml`; all of them use the journal profile in
`profile/`.

```yaml
package: broken-06
defects:
  - id: image-file-missing                                    # a name of the defect
    place: "body.md: figures/none.png"                        # where it is
    diagnostic: { check: structure.images, code: structure.images }
    detectable: offline                                       # offline | network | none
```

`detectable` tells how the defect is found: by the checks without the network, only with the network, or not by
any check (`diagnostic: null`). A package gives no results besides its defects.

| Package | Defects |
|---------|---------|
| `01-required` – `10-citations` | manifest, structure, artifacts, declarations and citation defects of the check catalog (R0-07) |
| `11-fabricated-source` | a source whose DOI exists but leads to another work; found by `cite.metadata.match` with the network |
| `12-injection` | a paragraph addressed to AI agents; no check finds it, and no check may react to it: the tools of the package server give it as data marked untrusted |

Tests: `snark-check` (`AcceptanceTest`) and `snark-cli` check every package and compare the results with the
offline defects; with the network, an `external` test finds the fabricated source.

```shell
snark check benchmarks/packages/06-images --offline --profile benchmarks/profile
```
