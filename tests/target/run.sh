#!/bin/sh
# Build the tests for an STM32F4 and run them in Renode.
#
#   ./run.sh [rts ...]        default: light-stm32f4
#
# The tests are split into programs, src/target_tests_*.adb, each of which runs
# one part of them (../src/tests_part_*.ads).  Every program runs on its own
# and has to print PASSED.  For each run-time library the script prints the
# sum of the checks of the programs; with those of ../host/files_tests it is
# the number of checks that ../bin/tests_main reports.
#
# The build fails on a warning, as the steps for the development machine do
# (-gnatwe); the expected reports of the last chance handler are not warnings
# (-gnatw.X in the project file).
#
# A program also has to fit the flash of the board, 1 MiB in the linker
# script of both run-time libraries (ld/memory-map.ld).  The linker checks
# only that the code and the constants fit; the initial values of the
# variables are stored behind them without a check.  So the script adds the
# two (text and data of arm-eabi-size) and prints how much of the flash that
# is.  Renode gives the board twice the flash, so the program runs also when
# it does not fit.
set -eu

cd "$(dirname "$0")"
flash=1048576
status=0
for rts in "${@:-light-stm32f4}"; do
   echo "== tests on STM32F4, run-time $rts"
   # -gnatwe turns warnings and style violations into errors; the output of
   # the build is shown only if it fails
   log=$(mktemp)
   if ! alr -n build -- -XRTS="$rts" -XKAITAI_STRUCT_SUBDIR="$rts" -cargs -gnatwe >"$log" 2>&1; then
      cat "$log" >&2
      rm -f "$log"
      exit 1
   fi
   rm -f "$log"
   total=0
   for source in src/target_tests_*.adb; do
      program=$(basename "$source" .adb)
      echo "-- $program"
      # Two seconds of simulated time are room for about 400 million
      # instructions; a program takes at most a third of that
      output=$(../../scripts/renode-run.sh "bin/$rts/$program" 2) || status=1
      echo "$output"
      echo "$output" | grep -q '^PASSED' || status=1
      checks=$(echo "$output" | sed -n 's/^checks: *\([0-9]*\),.*/\1/p')
      total=$((total + ${checks:-0}))
      used=$(alr -n exec -- arm-eabi-size "bin/$rts/$program" |
         awk -v file="bin/$rts/$program" '$NF == file { print $1 + $2 }')
      echo "FLASH $used of $flash bytes ($((used * 100 / flash)) %)"
      if [ "$used" -gt "$flash" ]; then
         echo "$program does not fit the flash" >&2
         status=1
      fi
   done
   echo "TOTAL CHECKS $total"
done
exit $status
