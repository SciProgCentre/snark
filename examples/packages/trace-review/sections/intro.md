## ${section(1, "sec-intro")} Introduction

A result that cannot be reproduced is hard to trust ${cite("peng2011")}, and most researchers have failed to
reproduce someone else's experiment at least once ${cite("baker2016")}. An AI agent that reviews or edits an article
adds a new question: can its claims be traced back to the article and to what it actually ran?

In SNARK every operation an agent calls is written to the event log of the package, and the agent records its own
claims and outputs in the same log. A claim names the nodes of the article it is about (its *anchors*) and what
supports it (its *evidence*): nodes of the article or earlier events. Listing ${ref("lst-claim")} shows a claim
that rests on a successful check.

${caption("listing", "lst-claim")}. A claim event of the log.

```json
{"seq": 5, "type": "claim", "text": "The figure is never referred to.",
 "anchors": ["snark://snark-journal-se/paper@sha256:…#fig-plot"], "evidence": ["event:4"]}
```
