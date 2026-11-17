## ${section(1, "sec-metrics")} Metrics

**${caption("definition", "def-closed")}.** A claim is *closed* if it has evidence and every piece of it is closed: a
node of the article, a successful operation call, or an earlier claim that is closed. A model answer, a failed call,
a missing event or a cycle does not close a claim.

Let $C$ be the claims of a trace, $A \subseteq C$ the anchored claims and $K \subseteq C$ the closed ones
(definition ${ref("def-closed")}). The two metrics are

$$
\mathrm{coverage} = \frac{|A|}{|C|}, \qquad \mathrm{closure} = \frac{|K|}{|C|} \tag{${label("equation", "eq-metrics")}}
$$

and both are undefined for a trace without claims. Coverage tells whether a reader can find what a claim is about;
closure tells whether the reader can check it without trusting the agent.
