#!/bin/sh
# Run the stream benchmark on a simulated STM32F4 (Cortex-M4) in Renode and
# report instructions per 15-byte record.
#
#   ./run.sh [rts ...]        default: light-stm32f4
#
# Each design is linked into a program of its own.  The instruction count of
# the program that parses nothing is subtracted, which leaves the cost of
# parsing.  The counts are exact and repeatable.
#
# Needs Alire and Renode; see ../../scripts/renode-run.sh, which also measures the use of the stack of every program;
# at the end the script prints the deepest use and fails if a program left less than the reserve.
set -eu

RECORDS=1000   # Target_Data.Records
PARAM_RECORDS=100   # parents of target_param
cd "$(dirname "$0")"

# Print "<instructions> <checksum>" for one program
simulate() {
   ../../scripts/renode-run.sh "$1" |
      awk '/^SUM/ { sum = $2 } /^INSTRUCTIONS/ { count = $2 } END { print count, sum }'
}

# Print "<instructions> <checksum>" of target_param for a variant, N children per parent and a phase.  The program is
# built anew with a unit Target_Param_Config of its own, in the directory that PARAM_DIR names.
simulate_param() {
   cat >"$param_dir/target_param_config.ads" <<ADS
with Param_Runs;
package Target_Param_Config is
   Variant : constant Param_Runs.Variant := Param_Runs.$1;
   Records : constant := $PARAM_RECORDS;
   N : constant := $2;
   Phase : constant Param_Runs.Phase_Number := $3;
end Target_Param_Config;
ADS
   alr -n build -- -XRTS="$rts" -XMODE=$mode -XKAITAI_STRUCT_CHECKS=$checks -XKAITAI_STRUCT_SUBDIR="$rts" \
      -XPARAM_DIR="$param_dir" >/dev/null
   simulate "bin/$rts/$mode/target_param"
}

param_dir=$(mktemp -d)
STACK_LOG=$(mktemp)
export STACK_LOG
trap 'rm -rf "$param_dir" "$STACK_LOG"' EXIT
status=0

echo "== stream designs on STM32F4: instructions per 15-byte record, checksum"
for rts in "${@:-light-stm32f4}"; do
   for mode in checked inlined proven; do
      if [ $mode = proven ]; then checks=proven; else checks=enabled; fi
      alr -n build -- -XRTS="$rts" -XMODE=$mode \
         -XKAITAI_STRUCT_CHECKS=$checks -XKAITAI_STRUCT_SUBDIR="$rts" >/dev/null
      echo "-- run-time $rts, mode $mode"
      set -- $(simulate "bin/$rts/$mode/target_none")
      base=$1
      for variant in cursor_sticky pointer_sticky cursor_status block_check kaitai kaitai_block kaitai_local \
         bits_classic_be kaitai_bits_be bits_classic_le kaitai_bits_le; do
         set -- $(simulate "bin/$rts/$mode/target_$variant")
         awk -v name=$variant -v total="$1" -v base="$base" -v n=$RECORDS -v sum="$2" \
            'BEGIN { printf "%-16s%10.1f   %s\n", name, (total - base) / n, sum }'
      done
      # The programs of parse_bench: each group has a base of its own, which
      # fills the buffer for the group and parses nothing
      echo "-- parsing designs, instructions per record"
      for group in "term kaitai_term kaitai_term_local term_classic generated_term" \
         "contents kaitai_contents kaitai_contents_local contents_classic" \
         "substream kaitai_substream kaitai_substream_local substream_classic" \
         "nested nested_local nested_outer_only nested_direct generated_nested" \
         "fields fields1_local fields1_direct fields2_local fields2_direct fields3_local fields3_direct fields4_local fields4_direct fields8_local fields8_direct calls_both_local calls_inner_local calls_direct status1_sticky status1_returned status4_sticky status4_returned status8_sticky status8_returned generated_fields4" \
         "fields bits_flat_v1 bits_flat_v2 bits_flat_v3 bits_flat_v3a bits_flat_v4 bits_le_v1 bits_le_v2 bits_le_v3 bits_le_v3a bits_le_v4 bits_mixed_v1 bits_mixed_v2 bits_mixed_v3 bits_mixed_v3a bits_mixed_v4 bits_nested_v1 bits_nested_v2 bits_nested_v3 bits_nested_v3a bits_nested_v4" \
         "process kaitai_xor_one xor_one_classic kaitai_xor_many xor_many_classic_mod xor_many_classic_counter kaitai_rotate rotate_classic"; do
         set -- $(simulate "bin/$rts/$mode/target_none_${group%% *}")
         base=$1
         for variant in ${group#* }; do
            set -- $(simulate "bin/$rts/$mode/target_$variant")
            awk -v name=$variant -v total="$1" -v base="$base" -v n=$RECORDS -v sum="$2" \
               'BEGIN { printf "%-26s%10.1f   %s\n", name, (total - base) / n, sum }'
         done
      done
      echo "-- values from outside, instructions per parent (parse), per child (walk, access); $PARAM_RECORDS parents"
      for n in 1 10 100; do
         echo "N = $n"
         # Phase 0 parses nothing; the variants of a format fill the same input, so one base serves them
         for group in "Pstr_1 Pstr_2 Pstr_2w" "Puser_1 Puser_2 Puser_2w Puser_3" "Pnav_1 Pnav_2 Pnav_3"; do
            set -- $(simulate_param "${group%% *}" $n 0)
            base=$1
            for variant in $group; do
               set -- $(simulate_param $variant $n 1)
               p1=$1
               set -- $(simulate_param $variant $n 2)
               p2=$1
               set -- $(simulate_param $variant $n 3)
               awk -v name=$variant -v base="$base" -v p1="$p1" -v p2="$p2" -v p3="$1" -v n=$n -v r=$PARAM_RECORDS \
                  -v sum="$2" 'BEGIN { printf "%-12s%10.1f%10.1f%10.1f   %s\n", name, (p1 - base) / r,
                     (p2 - p1) / (r * n), (p3 - p2) / (r * n), sum }'
            done
         done
      done
      echo "-- values from outside, size of the types in bytes: child, parent"
      ../../scripts/renode-run.sh "bin/$rts/$mode/target_param_sizes" | grep '^p'
      echo "-- overflow protection, instructions per 15-byte record with two expressions"
      set -- $(simulate "bin/$rts/$mode/target_arith_none")
      base=$1
      for variant in plain guarded guarded_where_needed checked flagged; do
         set -- $(simulate "bin/$rts/$mode/target_arith_$variant")
         awk -v name=$variant -v total="$1" -v base="$base" -v n=$RECORDS -v sum="$2" \
            'BEGIN { printf "%-22s%10.1f   %s\n", name, (total - base) / n, sum }'
      done
      echo "-- floating point, instructions per 15-byte record; the cost of an operation is its variant minus nop"
      set -- $(simulate "bin/$rts/$mode/target_float_none")
      base=$1
      for variant in nop add_plain add_guarded add_lit_plain add_lit_guarded sub_plain sub_guarded mul_plain mul_guarded \
         to_i_plain to_i_guarded expr_plain expr_guarded expr_guarded_where_needed; do
         set -- $(simulate "bin/$rts/$mode/target_float_$variant")
         awk -v name=$variant -v total="$1" -v base="$base" -v n=$RECORDS -v sum="$2" \
            'BEGIN { printf "%-26s%10.1f   %s\n", name, (total - base) / n, sum }'
      done
      # what renode-run.sh measured for the programs of this run-time library and mode
      ../../scripts/stack-report.sh "$STACK_LOG" "$rts, $mode, " || status=1
      : >"$STACK_LOG"
   done
done
exit $status
