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

## Edition insights

Run this from the repository root with JDK 27. The source launcher reads a private worksheet
from standard input and writes a report to standard output. It does not start Spring, load
credentials, send mail, change enforcement or contact a model.

```bash
java src/main/java/pl/seniordeveloper/pulsedigest/modules/market_intel/application/EditionInsights.java < docs/examples/insights-synthetic.tsv
```

The [synthetic worksheet](examples/insights-synthetic.tsv) demonstrates the headerless TSV.
Limit input to 1 MiB, 366 editions and 512 characters per line. Use lowercase aliases beginning
with a letter and containing up to 48 ASCII letters, digits, underscores or hyphens. Keep private
data, URLs, job identifiers, raw claims and reader identifiers out of the worksheet. Labels
appear in output. Counts are unsigned decimal integers up to 99,999,999 without leading zeros.

| Row | Fields after the row tag, in order |
|---|---|
| E | UTC date (YYYY-MM-DD), configuration alias, outcome (delivered, failed, skipped), total AI cost in USD cents, decisions expected, correct, wrong, uncertain. Use NA for missing amounts or counts. |
| I | Section alias, topic alias, primary technology alias, final vote (up, down, none), profile weight (1–5). Supply one row per distinct topic per delivered edition. |
| C | Proposition alias, independent origin alias, position (yes, no). Optional, at most one position per origin and proposition in an edition. |

List all scheduled editions chronologically with distinct dates. Follow each delivered E row
with at least one I row. Only delivered editions accept I or C rows. Use a stable alias for each
correlation key, one final vote per item and a consistent profile weight per section. Include
the model, source roster and review policy in the configuration version. Count all shadow
decisions requiring review, including independently sampled misses classified as wrong.
Do not count abstentions as correct. Count unresolved decisions as uncertain.

The report uses the latest uninterrupted sequence of delivered editions sharing a configuration.
It cannot verify that the operator included all editions or that two origins are independent.

* Section ranking uses up votes divided by rated items. The simulation orders rated sections
  by that fraction times profile weight, with alphabetical ties. Silence is unrated. Cost divides
  total AI spend by up-voted items. Missing cost or no positive votes yields NA.
* Added and removed topics compare the latest two editions. A dash means no changes. For each
  latest topic the columns give total appearances, consecutive appearances and first UTC date
  within the sequence. A gap resets the streak, following the TrendMemory convention.
* Technology rows show the fraction of editions mentioning the technology in the last 7, 30 and
  90 calendar days through the latest date inclusive, then the preceding equal window. Repeated
  mentions count once per edition. Empty windows yield NA.
* Group syndicated copies under one origin. Give only claims with identical subject, predicate,
  scope and time the same proposition alias. Opposite positions in one edition flag a conflict
  for manual verification. The tool does not decide which claim is true.
* READY means eligible for manual review only. At least five comparable editions must each have
  a positive number of expected decisions and every decision assessed as correct. Missing counts,
  wrong or unresolved decisions yield HOLD. The number beside the verdict is the sequence length.
  A conflict flag concerns editorial content and is independent of shadow decision assessments.
  Synthetic data cannot establish production readiness.

### Joined local exports and historical report (PUL-21–27)

The independent source launcher accepts three local headerless TSV exports with stable,
synthetic or anonymized aliases. Use JDK 27 from the repository root. The following
command prints the extended report including a monthly USD budget of 10.00 and two
remaining scheduled issues in the month of the last exported UTC date.

```bash
java src/main/java/pl/seniordeveloper/pulsedigest/modules/market_intel/application/EditionExportInsights.java docs/examples/insights-editions.tsv docs/examples/insights-items.tsv docs/examples/insights-feedback.tsv 10.00 2
```

Generate the original report from the joined worksheet with a pipeline (enable pipefail
when scripting to surface failures in either stage):

```bash
set -o pipefail
java src/main/java/pl/seniordeveloper/pulsedigest/modules/market_intel/application/EditionExportInsights.java --worksheet docs/examples/insights-editions.tsv docs/examples/insights-items.tsv docs/examples/insights-feedback.tsv | java src/main/java/pl/seniordeveloper/pulsedigest/modules/market_intel/application/EditionInsights.java
```

Each input is at most 1 MiB and each line at most 512 characters. Export at most 366 distinct
scheduled UTC dates (including failed and skipped dates). Order is immaterial. The examples
contain no production data. All aliases use the worksheet's alias grammar; every item alias
is globally unique within an export. The feedback export contains at most one final vote per
item. An empty feedback file means no votes. Never put URLs, account IDs, raw content or names
in these files. Every included data field must fit the documented export schema.

| Export | Columns in order |
|---|---|
| [Editions](examples/insights-editions.tsv) | edition alias, UTC date, configuration alias, outcome, AI cents, expected, correct, wrong, uncertain. Same definition and missing markers as worksheet E. |
| [Items](examples/insights-items.tsv) | edition alias, item alias, section, topic, technology, source alias, independent origin alias or NA, specific proposition alias or NA, position (yes/no/NA), novelty (new/same/NA), assessment (correct/wrong/NA), profile weight (1–5). |
| [Feedback](examples/insights-feedback.tsv) | item alias, final vote UTC date, explicit vote (up/down). |

Use a new configuration alias when any profile weight, model, source roster or review policy
changes. Duplicate dates, edition aliases, item aliases, votes, contradictory positions within
one declared origin and proposition, and dangling observations are errors. Mark origin NA if
independence is unknown. An origin alias identifies the original evidence, so syndicated copies
share the same origin. Use NA for unassessed claims and unknown novelty. Generated worksheets
use X rows (the I columns followed by the unique item alias) and deduplicated C rows.
Different items may mention the same topic. Repeated item aliases invalidate the worksheet.
The original I row and calibration procedure remain supported.

The additional report contains:

* `topic-window`: days (7, 30, 90), topic, current and adjacent prior counts per delivered edition;
  the end is the UTC date of the latest scheduled edition. The final column is `rising`, `falling`,
  `stable` or `NA` from a comparison of the normalized fractions.
* `source`: source, up votes per explicit vote, evidence-supported items per assessed or corroborated
  items. A claim independently supported by at least two known distinct origins with no conflicting
  declared origin qualifies as corroborated. Explicit assessments take precedence. `NA` indicates
  that no evidence was available for that measure. Corroboration is not proof of truth.
* `simulation`: edition, section order using profile weight times up-vote fraction from earlier
  editions of the same configuration. A vote on or after the simulated edition date cannot affect
  its order. Unrated sections are omitted. `profile` shows the weight-only baseline. Ties are alphabetical.
* `recurrence`: latest topic with at least three consecutive scheduled appearances. A new item in
  either of the last two appearances indicates `new`, otherwise unknown novelty yields `NA` and
  explicit same evidence yields `repeat`. A failed, skipped or topic-absent issue breaks the streak.
* `budget`: known monthly AI spend, projection, operator USD limit, and `UNDER`, `AT_LIMIT`, `OVER`
  or `NA`. Projection adds the rounded average of at least two comparable completed editions of the
  latest configuration times the supplied remaining scheduled count. Missing costs or insufficient
  comparable observations yield an unavailable forecast. Supply a count of 0–31; this is a scenario,
  not spend enforcement.
* `edition` and `config`: delivery counts per scheduled issue, positive votes per rated item,
  correct decisions per expected decision. Unknown or empty denominators are unavailable.
  Comparing these fractions requires checking comparable review policy and the sample size.
  No winner is selected.

These local calculations consume only the input exports, require no credentials and make no
model, database or delivery calls. Assessment, independent origin, novelty and cost are provided
by the operator, and automated analysis cannot establish their correctness.

### Offline editorial simulation

Use JDK 27 from the repository root with the three exports above and a fourth
[synthetic candidate pool](examples/insights-candidates.tsv). The date is the proposed
UTC publication date, strictly later than every scheduled export date. The last argument
is a scenario price in USD per million input tokens (0–99999999.99, at most two decimal places).
Run the text simulation and save a self-contained HTML report locally.

```bash
tool=src/main/java/pl/seniordeveloper/pulsedigest/modules/market_intel/application/EditionExportInsights.java
set -- docs/examples/insights-editions.tsv docs/examples/insights-items.tsv docs/examples/insights-feedback.tsv
java "$tool" --plan "$@" docs/examples/insights-candidates.tsv 2026-04-09 2.50
mkdir -p build
java "$tool" --html "$@" docs/examples/insights-candidates.tsv 2026-04-09 2.50 > build/editorial.html
```

With only the three exports, `--html` omits the proposal. The report compares the last
two delivered issues, identifies added and absent topics, new propositions and changes
of position, and includes the quality and source ratios defined above. Spend sums only
known amounts and states how many scheduled issues supplied them. These retrospective
tables include final votes and assessments. Keep the report private just like its inputs.
The CLI reads local files and writes stdout. It never schedules a run or submits a prompt.

Each headerless candidate row contains nine tab-separated fields in this order.

| Field | Rule |
|---|---|
| Item | Alias unique across history and candidates |
| Section, topic, source | Three aliases using the historical vocabulary |
| Origin | Independent origin alias, or NA when unknown |
| Proposition, position | Specific proposition alias and yes/no. Keep the same scope and time for a given proposition. One known origin cannot take both sides in the pool. |
| Weight | Integer 1–5, consistent within each candidate section |
| Input tokens | Estimated incremental tokens for this item, integer 1–99999999 |

The same file, line, numeric and alias limits apply. An empty pool yields `selection NA`.
For the synthetic example, `duplicate syndicated patch` means the copy was removed
and patch retained. The next line is `tokens 810 560 saved 250 USD 0.000625`.
Only identical topic, proposition, position and known origin qualify as duplicates.
Keep the highest-ranked copy, breaking ties by item alias. Preserve independent evidence
and unknown origins. Savings equal discarded tokens times the price divided by one million.
This excludes fixed prompt overhead, output, caching and all later editorial cuts.

The balanced ranking selects one item per topic, up to five. Each row shows the
decision, alias, topic, reason, proposition, position, section, source and scores out of 100.
`pick` marks the proposal and `reserve` the remaining eligible evidence.
`review` holds repeats, reversed positions and conflicting new propositions for human review.

| Component | Calculation before weighting |
|---|---|
| Novelty | 100 for an unseen topic, 40 for an unseen proposition on a previously covered topic. A previously covered proposition on that topic, an unknown proposition on a known topic or opposing current positions score 0 and are ineligible. |
| Usefulness | One third profile weight normalized to 5 and two thirds historical section up-vote fraction. |
| Source quality | Fraction of the source's earlier items with unanimous support among items with a known origin and at least two distinct known origins for the proposition in that issue. Disagreement lowers this proxy for corroboration. |

An unavailable vote or source fraction defaults to 50%. The profiles pool prior
issues across configurations, so stable alias semantics matter. A new proposition
is a proxy for a material update. Editors must verify scope, importance and independence.

Each `replay` line in the joined text and HTML reports gives the delivered edition alias,
pool size and selected aliases for balanced (40/35/25) and usefulness-first (20/55/25)
weights, in the component order above. Both use the same delivered items and their
original profile weights. The replay cannot recover candidates omitted from those issues.
It uses only earlier issues for source history and votes dated strictly before the simulated
issue, including for the next proposal. Undated assessments and novelty labels never affect
selection. NA means neither a new topic nor an eligible update was available for that profile.
