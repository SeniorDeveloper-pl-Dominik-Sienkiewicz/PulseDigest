#!/usr/bin/env bash
set -euo pipefail

# Input is a manually adjudicated, aggregate TSV; no raw logs or identifiers.
if [[ $# != 1 ]]; then
  echo 'Usage: scripts/calibration-report.sh <edition-review.tsv>' >&2
  exit 64
fi

awk -F '\t' '
BEGIN {
  expected = "date\tconfig\toutcome\tmerge_correct\tmerge_wrong\tmerge_uncertain\tcut_correct\tcut_wrong\tcut_uncertain\tquality_input\tquality_kept\tactive\tattempted\tsections"
  print "date\tconfig\toutcome\tmerge_precision\tcut_precision\tquality_kept/input\tactive/attempted\tsections\tmerge_uncertain\tcut_uncertain"
}
NR == 1 { if ($0 != expected) { print "Invalid header" > "/dev/stderr"; exit 65 }; next }
function ratio(n,d) { return n == "NA" || d == "NA" || d == 0 ? "NA" : sprintf("%.1f%%", 100*n/d) }
function precision(correct,wrong) { return correct == "NA" || wrong == "NA" ? "NA" : ratio(correct,correct+wrong) }
function count(n,d) { return n == "NA" || d == "NA" ? "NA" : n "/" d }
{
  if (NF != 14 || $1 !~ /^[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]$/ || $2 !~ /^[A-Za-z0-9._-]+$/ || $3 !~ /^(delivered|failed|skipped)$/) {
    print "Invalid edition row " NR > "/dev/stderr"; exit 65
  }
  for (i=4;i<=14;i++) if ($i != "NA" && $i !~ /^[0-9]+$/) { print "Invalid count on row " NR > "/dev/stderr"; exit 65 }
  if (($10 != "NA" && $11 != "NA" && $11 > $10) || ($12 != "NA" && $13 != "NA" && $12 > $13)) {
    print "Contradictory counts on row " NR > "/dev/stderr"; exit 65
  }
  printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", $1,$2,$3,precision($4,$5),precision($7,$8),count($11,$10),count($12,$13),$14,$6,$9
}
END { if (NR == 0) { print "Empty input" > "/dev/stderr"; exit 65 } }
' "$1"
