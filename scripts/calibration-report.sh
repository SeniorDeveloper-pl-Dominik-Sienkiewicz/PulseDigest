#!/usr/bin/env bash
set -euo pipefail

# Input is a manually adjudicated, aggregate TSV; no raw logs or identifiers.
compare=0
if [[ ${1:-} == --compare ]]; then
  compare=1
  shift
fi
if [[ $# -lt 1 || $# -gt 2 || ( $# == 2 && $compare == 0 ) ]]; then
  echo 'Usage: scripts/calibration-report.sh [--compare] <edition-review.tsv> [source-review.tsv]' >&2
  exit 64
fi

awk -v compare="$compare" -F '\t' '
BEGIN {
  expected = "date\tconfig\toutcome\tmerge_correct\tmerge_wrong\tmerge_uncertain\tcut_correct\tcut_wrong\tcut_uncertain\tquality_input\tquality_kept\tactive\tattempted\tsections"
  print "date\tconfig\toutcome\tmerge_precision\tcut_precision\tquality_kept/input\tactive/attempted\tsections\tmerge_uncertain\tcut_uncertain"
}
NR == 1 {
  extended = expected "\tmerge_rejected\tmerge_missed\tcut_rejected\tcut_missed"
  if ($0 == extended) columns=18
  else if ($0 == expected) columns=14
  else { print "Invalid header" > "/dev/stderr"; bad=1; exit 65 }
  next
}
function ratio(n,d) { return n == "NA" || d == "NA" || d == 0 ? "NA" : sprintf("%.1f%%", 100*n/d) }
function precision(correct,wrong) { return correct == "NA" || wrong == "NA" ? "NA" : ratio(correct,correct+wrong) }
function delta(n,d,previous_n,previous_d) {
  return ratio(n,d) == "NA" || ratio(previous_n,previous_d) == "NA" ? "NA" : sprintf("%+.1fpp", 100*(n/d-previous_n/previous_d))
}
function change(value,previous) { return value == "NA" || previous == "NA" ? "NA" : sprintf("%+d",value-previous) }
function count(n,d) { return n == "NA" || d == "NA" ? "NA" : n "/" d }
{
  if (NF != columns || $1 !~ /^[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]$/ || $2 !~ /^[A-Za-z0-9._-]+$/ || $3 !~ /^(delivered|failed|skipped)$/) {
    print "Invalid edition row " NR > "/dev/stderr"; bad=1; exit 65
  }
  for (i=4;i<=columns;i++) if ($i != "NA" && $i !~ /^[0-9]+$/) { print "Invalid count on row " NR > "/dev/stderr"; bad=1; exit 65 }
  if (($10 != "NA" && $11 != "NA" && $11 > $10) || ($12 != "NA" && $13 != "NA" && $12 > $13)) {
    print "Contradictory counts on row " NR > "/dev/stderr"; bad=1; exit 65
  }
  if (NR > 2) {
    comparable = $1 > previous_date && $2 == previous_config && $3 == "delivered" && previous_outcome == "delivered"
    comparisons[++pairs] = previous_date "\t" $1 "\t" (comparable ? "comparable" : "incomparable") "\t" \
      (comparable ? delta($11,$10,previous_kept,previous_input) : "NA") "\t" \
      (comparable ? delta($12,$13,previous_active,previous_attempted) : "NA") "\t" \
      (comparable ? change($14,previous_sections) : "NA")
  }
  previous_date=$1; previous_config=$2; previous_outcome=$3
  previous_input=$10; previous_kept=$11; previous_active=$12; previous_attempted=$13; previous_sections=$14
  if (!config_seen[$2]++) configs[++config_count]=$2
  for (j=4;j<=9;j+=3) {
    key=$2 SUBSEP j
    editions[key]++
    if ($j != "NA" && $(j+1) != "NA") { correct[key]+=$j; wrong[key]+=$(j+1); labelled_editions[key]++ }
    if ($(j+2) != "NA") { uncertain[key]+=$(j+2); uncertain_editions[key]++ }
    extra=j==4 ? 15 : 17
    if (columns==18 && $extra != "NA") { rejected[key]+=$extra; rejected_editions[key]++ }
    if (columns==18 && $(extra+1) != "NA") { missed[key]+=$(extra+1); missed_editions[key]++ }
  }
  printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", $1,$2,$3,precision($4,$5),precision($7,$8),count($11,$10),count($12,$13),$14,$6,$9
}
END {
  if (bad) exit 65
  if (NR == 0) { print "Empty input" > "/dev/stderr"; exit 65 }
  if (!compare) exit
  print "\nprevious_date\tdate\tcomparison\tquality_kept_delta\tactive_delta\tsections_delta"
  for (i=1;i<=pairs;i++) print comparisons[i]
  print "\nconfig\tpolicy\tlabelled_editions/total\tcorrect\twrong\tprecision\tuncertain_observed\tuncertain_editions/total\trejected_observed\trejected_editions/total\tmissed_sample\tmissed_editions/total"
  for (i=1;i<=config_count;i++) {
    for (j=4;j<=9;j+=3) {
      key=configs[i] SUBSEP j
      printf "%s\t%s\t%d/%d\t%s\t%s\t%s\t%s\t%d/%d\t%s\t%d/%d\t%s\t%d/%d\n",configs[i], \
        (j==4 ? "clustering" : "self-critique"),labelled_editions[key],editions[key], \
        (labelled_editions[key] ? correct[key]+0 : "NA"),(labelled_editions[key] ? wrong[key]+0 : "NA"), \
        precision(correct[key]+0,wrong[key]+0),(uncertain_editions[key] ? uncertain[key]+0 : "NA"), \
        uncertain_editions[key],editions[key],(rejected_editions[key] ? rejected[key]+0 : "NA"), \
        rejected_editions[key],editions[key],(missed_editions[key] ? missed[key]+0 : "NA"),missed_editions[key],editions[key]
    }
  }
}
' "$1"

if [[ $# == 2 ]]; then
  awk -F '\t' '
  NR == 1 {
    if ($0 != "date\tsource\tattempted\tsucceeded\treturned\tselected") { print "Invalid source header" > "/dev/stderr"; bad=1; exit 65 }
    next
  }
  function fail() { print "Invalid source row " NR > "/dev/stderr"; bad=1; exit 65 }
  function rate(n,d) { return d > 0 ? sprintf("%.1f%%", 100*n/d) : "NA" }
  {
    if (NF != 6 || $1 !~ /^[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]$/ || $2 !~ /^[A-Za-z0-9._-]+$/) fail()
    if (seen[$1 SUBSEP $2]++) fail()
    for (i=3;i<=6;i++) if ($i != "NA" && $i !~ /^[0-9]+$/) fail()
    if (($3 != "NA" && $4 != "NA" && $4 > $3) || ($5 != "NA" && $6 != "NA" && $6 > $5)) fail()
    source=$2; rows[source]++
    if ($3 != "NA" && $4 != "NA") { attempted[source]+=$3; succeeded[source]+=$4; reliability_rows[source]++ }
    if ($5 != "NA" && $6 != "NA") { returned[source]+=$5; selected[source]+=$6; effectiveness_rows[source]++ }
  }
  END {
    if (bad) exit 65
    if (!NR) { print "Empty source input" > "/dev/stderr"; exit 65 }
    for (metric=1;metric<=2;metric++) {
      for (source in emitted) delete emitted[source]
      print "\nranking\tsource\trate\tnumerator/denominator\tobserved_rows/total"
      for (unused in rows) {
        best=""; best_rate=-2
        for (source in rows) {
          if (emitted[source]) continue
          n=metric==1 ? succeeded[source] : selected[source]
          d=metric==1 ? attempted[source] : returned[source]
          value=d>0 ? n/d : -1
          if (value>best_rate || (value==best_rate && source<best)) { best=source; best_rate=value }
        }
        emitted[best]=1
        n=metric==1 ? succeeded[best] : selected[best]
        d=metric==1 ? attempted[best] : returned[best]
        observed=metric==1 ? reliability_rows[best] : effectiveness_rows[best]
        printf "%s\t%s\t%s\t%s\t%d/%d\n",(metric==1 ? "reliability" : "effectiveness"),best,rate(n,d), \
          (observed ? (n+0) "/" (d+0) : "NA"),observed,rows[best]
      }
    }
  }
  ' "$2"
fi
