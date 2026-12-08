#!/bin/sh
# Sum up the stack measurements of many runs of scripts/renode-run.sh.
#
#   stack-report.sh <log> [label]
#
# <log> is the file that STACK_LOG named for the runs: a line "<kind> <used> <size> <left> <elf>" for each area
# that a run checked (kind stack, interrupt or secondary; left is what remains beyond the reserve, negative when the
# check failed).  The script prints, for each kind, the number of programs, the deepest use with the program that
# has it, and fails if any run left less than its reserve or the log has no line.
set -eu

[ -s "$1" ] || { echo "stack-report: no measurement in $1" >&2; exit 1; }
awk -v label="${2:-}" '
   {
      n[$1]++
      if (!($1 in used) || $2 > used[$1]) { used[$1] = $2; size[$1] = $3; elf[$1] = $5 }
      if (!($1 in left) || $4 < left[$1]) left[$1] = $4
      if ($4 < 0) {
         bad[$1]++
         print "stack-report: " $5 " leaves too little " $1 " (" $2 " of " $3 " bytes)" > "/dev/stderr"
      }
   }
   END {
      for (k in n) {
         printf "%s%s: %d programs, deepest %d of %d bytes (%s), least left beyond the reserve %d bytes\n",
            label, k, n[k], used[k], size[k], elf[k], left[k]
         if (bad[k] > 0) failed = 1
      }
      exit failed
   }' "$1"
