## ${section(1, "sec-results")} Results

Table ${ref("tab-traces")} gives the metrics (${ref("eq-metrics")}) of three traces kept with the tests of SNARK. In
the first, every claim rests on calls and nodes; in the second, claims rest on a model answer, on nothing, on
themselves or on a failed build, and only one of five is closed; the third has commands of a person and no claims.

<figure class="table">

<figcaption>

**${caption("table", "tab-traces")}.** Metrics of three saved traces.

</figcaption>

| **Trace** | **Claims** | **Coverage** | **Closure** | **Time to result** | **Human actions** |
|---|---|---|---|---|---|
| closed | 3 | 1.0 | 1.0 | 10 s | 0 |
| partial | 5 | 0.8 | 0.2 | 90 s | 1 |
| commands | 0 | — | — | — | 2 |

</figure>

High coverage with low closure is the warning sign: the agent points at the article but asks to be believed.
