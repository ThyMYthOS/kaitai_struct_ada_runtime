#!/bin/sh
# Run a program built for an STM32F4 (Cortex-M4) in the Renode simulator.
#
#   renode-run.sh <elf> [seconds]
#
# Prints what the program writes to its console, followed by a line
# "INSTRUCTIONS <n>" with the number of instructions executed.  The program
# is expected to print a line "DONE" when it has finished; if it does not
# within the given simulated time (default 0.5 s, which Renode runs at 100
# million instructions per second), the script fails.
#
# Stack check.  Before the run the script fills the stack of the environment
# task with a pattern (0xA5 in every byte); after it, it reads the area back.
# The lowest byte that differs from the pattern is the low-water mark of the
# stack.  The script prints "stack: <used> of <size> bytes" and fails if less
# than STACK_RESERVE bytes (default 2048) are left.  A stack that is too small
# writes below its end, into the interrupt stack of the embedded run-time
# library or into the variables of the light one, and nothing else reports it.
# The same is done for the interrupt stack of the embedded run-time library
# (line "interrupt stack:", reserve INTERRUPT_STACK_RESERVE, default 256 bytes),
# and the high-water mark of the secondary stack of the environment task is
# read from its descriptor (line "secondary stack:"; the script fails if the
# stack was full).  docs/target-tests.md says why the reserves are what they are.
#
# The areas are those of the symbols __stack_start, __stack_end,
# __interrupt_stack_start and __interrupt_stack_end of the linker script of
# the run-time library, and ada_main__sec_default_sized_stacks of the binder.
# STACK_CHECK=off skips the check.  The check reads the symbols with
# arm-eabi-nm, which it runs through Alire, so the ELF has to lie in a crate.
# STACK_LOG=FILE appends a line "<kind> <used> <size> <left> <elf>" to FILE for each area (kind stack, interrupt or
# secondary; left is the space beyond the reserve, negative if the check failed); scripts/stack-report.sh sums up such
# a file, for runs of many programs.
#
# RENODE_HOME names the directory of a portable Renode installation.
set -eu

RENODE_HOME=${RENODE_HOME:-$HOME/.local/share/renode}
elf=$(realpath "$1")
seconds=${2:-0.5}
stack_check=${STACK_CHECK:-on}
stack_reserve=${STACK_RESERVE:-2048}
interrupt_reserve=${INTERRUPT_STACK_RESERVE:-256}

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# Lines of the Renode script that set the pattern and that read the areas back
fill=
readback=
if [ "$stack_check" != off ]; then
   if ! (cd "$(dirname "$elf")" && alr -n exec -- arm-eabi-nm -S -n "$elf") >"$work/symbols" 2>"$work/nm.err"; then
      cat "$work/nm.err" >&2
      echo "renode-run: cannot read the symbols of $1 (STACK_CHECK=off skips the stack check)" >&2
      exit 1
   fi
   # address of a symbol in decimal, 0 if the program has none
   symbol() {
      echo $((0x$(awk -v n="$1" '$NF == n { print $1 }' "$work/symbols" | head -n 1 | grep . || echo 0)))
   }
   stack_start=$(symbol __stack_start)
   stack_end=$(symbol __stack_end)
   int_start=$(symbol __interrupt_stack_start)
   int_end=$(symbol __interrupt_stack_end)
   ss_address=$(symbol ada_main__sec_default_sized_stacks)
   if [ "$stack_end" -le "$stack_start" ]; then
      echo "renode-run: $1 has no stack area (__stack_start, __stack_end)" >&2
      exit 1
   fi
   # The two stacks are outside .bss, which the start-up code clears, so the pattern is still there when the program
   # runs.  The descriptor of the secondary stack (SS_Stack: Size, Top, Max, then the memory) is in .bss; Max - 1 is
   # the most that was used.
   fill=$(awk -v s="$stack_start" -v e="$stack_end" -v is="$int_start" -v ie="$int_end" 'BEGIN {
      for (a = s; a < e; a += 4) printf "sysbus WriteDoubleWord 0x%x 0xA5A5A5A5\n", a
      for (a = is; a < ie; a += 4) printf "sysbus WriteDoubleWord 0x%x 0xA5A5A5A5\n", a }')
   readback="echo \"@@STACK\"
sysbus ReadBytes $stack_start $((stack_end - stack_start))"
   if [ "$int_end" -gt "$int_start" ]; then
      readback="$readback
echo \"@@INTERRUPT\"
sysbus ReadBytes $int_start $((int_end - int_start))"
   fi
   if [ "$ss_address" -gt 0 ]; then
      readback="$readback
echo \"@@SECONDARY\"
sysbus ReadDoubleWord $ss_address
sysbus ReadDoubleWord $((ss_address + 8))"
   fi
fi

# The platform description shipped with Renode downloads a register
# description that is only used to name registers in the log.  Drop it, so
# that the run works without network access, and add the semihosting console
# a light run-time library prints to.  An embedded run-time library prints
# to USART1 instead.
sed '/ApplySVD/d' "$RENODE_HOME/platforms/cpus/stm32f4.repl" >"$work/stm32f4.repl"
printf '\nuartSemihosting: UART.SemihostingUart @ cpu\n' >>"$work/stm32f4.repl"

cat >"$work/run.resc" <<RESC
mach create
machine LoadPlatformDescription @$work/stm32f4.repl
sysbus LoadELF @$elf
$fill
sysbus.cpu.uartSemihosting CreateFileBackend @$work/semihosting.log true
sysbus.usart1 CreateFileBackend @$work/usart1.log true
emulation RunFor "$seconds"
sysbus.cpu ExecutedInstructions
$readback
quit
RESC

"$RENODE_HOME/renode" --disable-gui --plain --console "$work/run.resc" >"$work/renode.log" 2>&1 || true
count=$(sed '/^@@STACK/,$d' "$work/renode.log" | grep -o '^0x[0-9A-Fa-f]*' | tail -n 1)

cat "$work/semihosting.log" "$work/usart1.log" 2>/dev/null | tr -d '\r' >"$work/console.log" || true
cat "$work/console.log"

# The values that Renode printed after a marker line, in decimal, one per line.  ReadBytes prints them in lines that
# start with 0x, ReadDoubleWord prints one such line.
values() {
   awk -v m="$1" '
      function dec(h,   i, v) {
         v = 0
         for (i = 3; i <= length(h); i++) v = v * 16 + index("0123456789abcdef", tolower(substr(h, i, 1))) - 1
         return v
      }
      { gsub(/\r/, "") }
      /^@@/ { on = ($0 == m); next }
      on && /^0x/ {
         gsub(/[ ,\r]/, " ")
         n = split($0, t, " ")
         for (i = 1; i <= n; i++) if (t[i] ~ /^0x/) print dec(t[i])
      }' \
      "$work/renode.log"
}

# The lowest byte of an area that is not the pattern, as an offset; the size of the area if all are
lowest() {
   values "$1" | awk -v size="$2" '$1 != 165 { print NR - 1; found = 1; exit } END { if (!found) print size }'
}

# log <kind> <used> <size> <left>: add a line to STACK_LOG, if the caller names a file, for stack-report.sh
log() {
   [ -z "${STACK_LOG:-}" ] || echo "$1 $2 $3 $4 $elf" >>"$STACK_LOG"
}

status=0
if [ "$stack_check" != off ]; then
   size=$((stack_end - stack_start))
   if [ "$(values @@STACK | wc -l)" -ne "$size" ]; then
      echo "renode-run: the stack area of $1 could not be read back" >&2
      status=1
   else
      # the stack grows down: what is used is from the lowest changed word to the end of the area
      used=$((size - $(lowest @@STACK "$size") / 4 * 4))
      echo "stack: $used of $size bytes"
      log stack "$used" "$size" $((size - used - stack_reserve))
      if [ $((size - used)) -lt "$stack_reserve" ]; then
         echo "renode-run: $1 leaves only $((size - used)) bytes of its stack of $size," \
            "the reserve is $stack_reserve:" \
            "the stack is too small (the linker option -Wl,--defsym=__stack_size=<bytes> sets it)" >&2
         status=1
      fi
   fi
   if [ "$int_end" -gt "$int_start" ]; then
      isize=$((int_end - int_start))
      iused=$((isize - $(lowest @@INTERRUPT "$isize") / 4 * 4))
      echo "interrupt stack: $iused of $isize bytes"
      log interrupt "$iused" "$isize" $((isize - iused - interrupt_reserve))
      if [ $((isize - iused)) -lt "$interrupt_reserve" ]; then
         echo "renode-run: $1 leaves only $((isize - iused)) bytes of its interrupt stack of $isize," \
            "the reserve is $interrupt_reserve" >&2
         status=1
      fi
   fi
   if [ "$ss_address" -gt 0 ]; then
      ss_size=$(values @@SECONDARY | sed -n 1p)
      ss_max=$(values @@SECONDARY | sed -n 2p)
      echo "secondary stack: $((ss_max - 1)) of $ss_size bytes"
      log secondary $((ss_max - 1)) "$ss_size" $((ss_size - ss_max))
      if [ $((ss_max - 1)) -ge "$ss_size" ]; then
         echo "renode-run: the secondary stack of $1 is full" >&2
         status=1
      fi
   fi
fi

if ! grep -q '^DONE' "$work/console.log"; then
   echo "renode-run: $1 did not print DONE in $seconds s of simulated time (Renode runs 100 million instructions" \
      "per second)" >&2
   exit 1
fi
echo "INSTRUCTIONS $((count))"
exit $status
