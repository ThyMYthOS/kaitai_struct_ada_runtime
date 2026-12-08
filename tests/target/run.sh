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
#
# The stack of the environment task is 8 KiB (STACK_SIZE in the project file).
# renode-run.sh fills it with a pattern before the run and reads it back after
# it; the script prints "stack: <used> of <size> bytes" for each program and
# fails if less than 2 KiB are left, because a stack that is too small writes into
# other memory and nothing else reports it.  The same is done for the interrupt
# stack and the secondary stack; docs/target-tests.md has the numbers and the
# reasons.  STACK_SIZE=0x1000 ./run.sh shows the failure.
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
   deepest=0
   for source in src/target_tests_*.adb; do
      program=$(basename "$source" .adb)
      echo "-- $program"
      # Renode runs the board at 100 million instructions per second of simulated time, so 4 seconds are room for
      # 400 million instructions; the biggest program, part 1, takes 181 million
      output=$(../../scripts/renode-run.sh "bin/$rts/$program" 4) || status=1
      echo "$output"
      echo "$output" | grep -q '^PASSED' || status=1
      checks=$(echo "$output" | sed -n 's/^checks: *\([0-9]*\),.*/\1/p')
      total=$((total + ${checks:-0}))
      stack=$(echo "$output" | sed -n 's/^stack: *\([0-9]*\) of.*/\1/p')
      [ "${stack:-0}" -le "$deepest" ] || deepest=$stack
      used=$(alr -n exec -- arm-eabi-size "bin/$rts/$program" |
         awk -v file="bin/$rts/$program" '$NF == file { print $1 + $2 }')
      echo "FLASH $used of $flash bytes ($((used * 100 / flash)) %)"
      if [ "$used" -gt "$flash" ]; then
         echo "$program does not fit the flash" >&2
         status=1
      fi
   done
   echo "TOTAL CHECKS $total"
   echo "DEEPEST STACK $deepest bytes"
done
exit $status
