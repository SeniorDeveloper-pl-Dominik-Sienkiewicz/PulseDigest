# Edition calibration and monitoring

Semantic clustering and self-critique are enabled in shadow mode. The production
configuration remains `enforcing: false` for both. The deterministic quality
and source-breadth gates already act on editions. Changes to any of these
policies require evidence from actual editions and a separate review.

## Offline baseline

The Java unit fixtures use fixed vectors, stub verdicts, a fixed clock, and
synthetic source ledgers. They run without credentials, network or containers.
Their purpose is to verify the current decision boundaries.

| Policy | Synthetic cases and expected result | Unit evidence |
|---|---|---|
| Clustering | Cosine at least 0.86 to the seed joins; fewer than 2 items do not invoke embeddings; a cluster of 5 exceeds the default cap of 4 and must be rejected whole. Partial vectors cannot move topic keys. Shadow leaves every item unchanged. | `SemanticClusteringServiceTest` |
| Critique | At most half the items may be cut in an enforcing fixture; more than half is rejected in full. Shadow leaves the edition unchanged even when cuts are proposed. | `SelfCritiqueServiceTest` |
| Link and date quality | Confirmed 404 or 410 is dropped; 200 and unknown status survive. WebSearch dates older than 7 × 24 hours are dropped; the exact cutoff and unknown dates survive. Other sources retain their own windows. | `EditionQualityGateServiceTest` |
| Source breadth | Three active sources and three contributing sections are the default floors, capped by attempted sources and active sources, respectively. Equality passes; the floors can be disabled with 0. Empty research still stops the pipeline. | `GenerateMarketReportProcessorSourceFloorTest` |

## Review actual editions

At each scheduled run, record the UTC date, job ID, model/configuration version,
terminal outcome, and whether the following observations were available. Keep
raw logs in their authorized environment and record aggregate counts and manual
labels in a private worksheet. The following log events already exist.

| Observation | Evidence | Review |
|---|---|---|
| Semantic grouping | `semantic-clustering would-merge`, `mode=shadow`, `rejected a cluster`, `skipped` | Label every proposed cluster as same event, mixed events, or uncertain. Record cluster size and whether a false merge could manufacture corroboration. Sample distinct unmerged stories and actual duplicates in the edition for missed grouping. |
| Critique | `self-critique would-cut`, `mode=shadow`, `rejected` | Label each proposed URL as justified cut, valuable item, or uncertain. Record the proposed cut count and rejected-majority verdicts. Sample retained items for missed cuts. |
| Quality | `quality-gate dropped` with `reason=dead_url` or `reason=stale_date`; `quality-gate kept=... dropped=... tech=... market_regulatory=... empty_slots=... summary_words=...` | Record drop counts by reason, counts before/after, category coverage, target slots and summary word count. Review suspected wrongful drops independently. |
| Source breadth | `Only ... sources returned anything (floor ...)`, `Only ... section(s) survived filtering`, empty-research warning, source ledger and run outcome | Record attempted and active sources, contributing sections and the effective floors. Distinguish outage, empty source, filtering collapse and a quiet news day. |

Missing log evidence is unknown, not zero. Rejected clusters and critique
verdicts are recorded independently of successful proposals so a safe fallback
does not inflate precision. A failed or skipped run is included in the edition
ledger. An independent editorial review labels ambiguous cases before policy
tuning.

## Compare edition observations offline

Run the aggregate report on the committed synthetic fixture to see the format:

```bash
scripts/calibration-report.sh --compare docs/examples/calibration-synthetic.tsv \
  docs/examples/calibration-sources-synthetic.tsv
```

For actual observations use a private, untracked TSV with the same header; the
`config` column is a nonsensitive version label, `outcome` is `delivered`,
`failed` or `skipped`, and all other fields after the outcome are counts.
Use `NA` for missing evidence rather than a zero. With a single TSV argument, the existing edition-only table is emitted. With `--compare`, the report lists each edition
in chronological input order, retains the configuration label and outcome, and computes
precision from confidently labelled proposals. It then compares adjacent delivered editions
with matching configuration labels (include the model and source roster in that label).
Differences in quality retention and active source rates are percentage points; the
section difference is a count. Incomparable pairs and unavailable rates display `NA`.
The shadow-policy summary pools observed correct and wrong proposals per configuration and exposes
coverage of labelled and uncertain observations separately. Optional columns `merge_rejected`,
`merge_missed`, `cut_rejected`, and `cut_missed` record rejected groups or verdicts and missed
decisions in independent samples, with their own observed-edition counts. The original 14-column
header also remains supported; these optional metrics then display `NA`. A zero denominator
produces `NA`.

An optional source TSV with the synthetic fixture's header records one row per UTC
date and logical source. `attempted` and `succeeded` count fetch attempts and successful
fetches (including a successful empty response). `returned` and `selected` count
candidates returned and attributed to the same source in the edition. Use the same
attribution rule throughout the worksheet and use `NA` when evidence is unavailable.
Rankings report technical reliability (`succeeded / attempted`) and selection yield
(`selected / returned`) separately, with denominators and observed row coverage.
The last two columns are optional as a pair. With them the credibility ranking
reports `confirmed / reviewed`. Independently verify a sample of returned candidates
against primary sources. Count each conclusive verdict once in `reviewed` and only
substantiated items in `confirmed`. Exclude unresolved claims from both. Use the same
sampling policy across sources, report missing judgments as `NA` and inspect the
denominators before interpreting differences. Availability and selection alone provide
no evidence of factual accuracy. Compare within a stable window. The report omits raw text,
URLs, job IDs and secrets. Keep those data and the private worksheet out of Git.

## Review gate

Use the first five scheduled editions as an initial review checkpoint. This is a
proposed collection window, not a statistically validated sample size. Count
labelled proposals and calculate precision as justified decisions divided by
all confidently labelled proposals; report uncertain proposals separately.
No proposals means precision is undefined. Track missed duplicates or cuts
in independently reviewed samples as counts, not full-corpus recall estimates.

Keep observing if the sample is sparse or contains uncertain decisions. Any
false merge contributing to a critical signal or proposed removal of a valuable
item is a reason for review before enforcement. For source floors and quality,
inspect each failed edition and compare decisions at adjacent candidate thresholds
on the recorded counts or timestamps. Do not compare raw numbers across editions
when the source roster or model changed without recording that change.

The existing clustering logs report only proposed group membership, without the
full cosine matrix. They support reviewing the current decisions but cannot prove
how another threshold would behave. The deterministic `--replay` replays the
stored edition's rubric without embedding or critique calls; it cannot re-run
these shadow decisions. A separate authorized evaluation with labelled input and
embeddings would be needed to compare semantic thresholds. Never use
`--replay-prompt` as a free offline check; it can incur AI cost.
