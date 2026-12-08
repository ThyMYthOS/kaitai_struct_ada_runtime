# The tests on a microcontroller: memory, time and what an integrator provides

`tests/target/run.sh` builds the tests for an STM32F4 (Cortex-M4F, 1 MiB flash, 128 KiB RAM) with a light and an
embedded run-time library and runs them in Renode (`scripts/check.sh target`). `bench/target/run.sh` does the same for
the benchmarks. Both report how much of the limited resources a program uses, and fail when one is nearly used up.
This document says what is measured, how, what the numbers are, and what follows for somebody who uses the library or
generated parsers on such a board.

## What a program has

| Resource | Light run-time library | Embedded run-time library |
|---|---|---|
| Stack of the environment task | 4 KiB by default; the tests link 8 KiB (`-Wl,--defsym=__stack_size=`) | the same |
| Interrupt stack | none (an interrupt runs on the stack that is current) | 2 KiB, below the stack |
| Secondary stack | 512 bytes, in `.bss` | 512 bytes, in `.bss` |
| Heap | none | none (the library and the parsers use none) |
| Flash | 1 MiB in the linker script | the same |
| Time in Renode | 100 million instructions per simulated second | the same |

The linker script puts the stack at the end of `.bss`, so that a stack that is too small writes into what lies below
it: into the interrupt stack of the embedded run-time library, and into the variables of the program (the secondary
stack, the semihosting buffer, the last variables of `.bss`) in the light one. Neither run-time library reports a
stack overflow of the environment task. The secondary stack is different: it has a check, and an allocation that does
not fit raises `Storage_Error`.

## How the stack is measured

`scripts/renode-run.sh` fills the stack area (`__stack_start` to `__stack_end` of the linker script) with the byte
`0xA5` before the program starts, runs the program and reads the area back. The lowest word that differs from the
pattern is the low-water mark. The start-up code does not clear this area (it is not in `.bss`), so the pattern is
still there when `main` runs. The same is done for the interrupt stack of the embedded run-time library. The secondary
stack has a high-water mark of its own, `Max` in the descriptor of the stack, which the script reads (it is in `.bss`
and cannot be filled in advance).

It prints one line for each area:

```
stack: 4400 of 8192 bytes
interrupt stack: 8 of 2048 bytes
secondary stack: 344 of 512 bytes
```

and fails when less than a reserve is left: 2048 bytes for the stack (`STACK_RESERVE`), 256 for the interrupt stack
(`INTERRUPT_STACK_RESERVE`), and when the secondary stack was full. `STACK_CHECK=off` skips the check. With
`STACK_LOG=FILE` the script appends the numbers to a file, and `scripts/stack-report.sh` sums them up for the runs of
the benchmarks.

Why this method is reliable: the measured value is exact for what the program does. A test program that calls a
function with a frame of 2824 bytes (`-fstack-usage`), nested once and twice, used 2872 and 5696 bytes: the frames and
those of `main` (16) and of the main procedure (32), to the byte. A stack that is too small shows as `stack: <size> of
<size> bytes` and the message that the stack is too small; with `STACK_SIZE=0x1000`, `tests/target/run.sh` fails for
the two deepest programs of each run-time library (`stack: 4096 of 4096 bytes` for `target_tests_3`, and 3972 and 4032
bytes, 124 and 64 left, for `target_tests_1`), and the embedded program wrote 304 bytes into the interrupt stack below
the stack; all programs still printed `PASSED`, which is how the overflow went unseen. Two limits: the measurement is
of the path that the program takes (a test that is not run is not measured, and a different input can go deeper), and
a frame that is allocated but not written at its lowest end is counted as unused, which is why a reserve is needed.

The reserve of 2 KiB is what the report of an unhandled exception needs on top of the deepest point of a program:
the embedded run-time library prints the exception with a traceback and needs 1808 bytes for it (measured for a
division by zero in an otherwise empty program; 1768 for the `Storage_Error` of a full secondary stack), the light one
80 bytes (the last chance handler). An interrupt that arrives at the deepest point adds a frame of 32 bytes, or 104
with the floating-point registers. So a program that fails at its deepest point still reports the failure, and the
2 KiB are not an arbitrary margin. The interrupt stack is only written by interrupts; 8 bytes of it are used in every
program, and 256 bytes are the reserve for two frames with floating-point registers.

## Numbers: the tests

Measured with `tests/target/run.sh light-stm32f4 embedded-stm32f4` (stack 8192 bytes, interrupt stack 2048, secondary
stack 512):

| Program | Stack, light | Stack, embedded | Secondary | Interrupt, embedded | Instr., light | Instr., embedded |
|---|---|---|---|---|---|---|
| `target_tests_1` | 3972 | 3992 | 288 | 8 | 181.6 million | 182.2 million |
| `target_tests_2` | 1996 | 1984 | 144 | 8 | 43.4 million | 43.6 million |
| `target_tests_3` | 4396 | 4400 | 344 | 8 | 32.2 million | 33.3 million |

The deepest point is `Tree_Tests` (a recursive type parsed to its fixed depth). The secondary stack is used by the
test code (the library and generated parsers are written to use none). Of what has a limit, the flash is nearest to
it with the embedded run-time library (57 to 74 percent), then the secondary stack (344 of 512 bytes, 67 percent in
part 3), the stack (4400 of 8192 bytes, 54 percent), and the instructions of part 1 (182 million of 400 million; of
the 200 million that two simulated seconds were, 91 percent).

## Time

Renode runs the board at 100 million instructions per simulated second: `target_tests_1` with its 180.8 million
instructions prints `DONE` after 1.8 simulated seconds and not before (it fails with 1.8 and passes with 1.81). The
script `tests/target/run.sh` allows 4 simulated seconds, 400 million instructions. An earlier comment said that two
seconds were room for 400 million; they are room for 200 million, and a test added to part 1 that brought it to 208
million made it fail with "did not print DONE" for that reason, not because of the stack (a loop added to part 1 to
bring it to 201.8 million failed in 2 seconds and passed in 4 with the same stack use of 3980 bytes). The cost of the
longer limit is wall-clock time: a program that has printed `DONE` stays in its final loop until the time is over,
which takes about 0.9 seconds of real time for each simulated second (`target_tests_2` took 7.0 s of real time with 2
simulated seconds and 12.2 s with 8).

## What an integrator provides

The library and generated parsers do not allocate on the heap and use no secondary stack and no tasks. What they need
from the board is stack, and that is the integrator's to size: the proof covers run-time errors, not the depth of the
stack, and a light run-time library does not notice an overflow.

- Size the stack of the environment task (or of the task that parses) for the deepest call of your program, and
  measure it as `renode-run.sh` does, on the board or in the simulator, with the real inputs and with the largest
  input that you accept. Keep a reserve for the failure path (about 2 KiB with an embedded run-time library, much
  less with a light one) and for interrupts.
- The stack of a parse is the sum of the frames of the parsers along the deepest chain of nested types, one `Parse` for
  each level. A type that contains itself, or is part of a cycle of types, is parsed recursively up to a fixed depth,
  and `docs/codegen.md` says what a level costs. `Kaitai.Zlib` needs about 2 KiB.
- The function of a made value, `Text (1024)`, needs about 2.1 kB (1040 bytes in the accessor and 1104 in `Make_N`;
  see "Made bytes and strings" in `docs/codegen.md`); a program with a small stack calls the procedure with an array
  of its own instead.
- For orientation: the tests, which run the library and the parsers under `examples/`, use at most 4.4 KiB of the
  stack (`Tree_Tests` is the deepest), the benchmarks of the stream and parsing designs less than 0.5 KiB each. These
  numbers include the test framework or the benchmark harness, and are those of the paths the programs take.
- If your code or an interrupt handler uses the secondary stack (a function that returns an unconstrained array or
  string does), the default of 512 bytes is small; the gnatbind switch `-D2k` makes it 2 KiB
  (tried with both run-time libraries). It is checked: an allocation that does not fit raises `Storage_Error`. The
  tests use 344 bytes, the benchmarks 47.
- Interrupts: a light run-time library runs a handler on the stack that is current, so the stack has to have the room
  for the handler and a frame of 32 or 104 bytes; the embedded run-time library has an interrupt stack of its own
  (2 KiB here), which the tests use for 8 bytes.
- Set the size of the stack with `-Wl,--defsym=__stack_size=<bytes>` when you link (the tests take the variable
  `STACK_SIZE` of their project file), and check with a pattern as above; nothing else tells you that it was too
  small.

## Numbers: the benchmarks

`bench/target/run.sh`, `run_inst.sh` and `run_rep.sh` run every program through the same script, which collects the
numbers (`STACK_LOG`) and prints at the end of a run the deepest use of each area with the program that has it. They
fail if one program left less than the reserve. `scripts/check.sh bench` does not run them (it runs the benchmarks of
the development machine), so this check is not part of `check.sh`; run the scripts when you change the benchmarks.

Measured with a stack of 32 KiB, for all 105 programs of the three modes (`checked`, `inlined`, `proven`) of both
run-time libraries, and for the programs that `run_inst.sh` and `run_rep.sh` build (every combination of variant and
number of elements):

| Program | Stack, light (checked / inlined / proven) | Stack, embedded (checked / inlined / proven) |
|---|---|---|
| `target_instance` (the input of 100 records of 68 bytes is on the stack) | 7416 / 7416 / 7204 | 7528 / 7488 / 7288 |
| `target_repeat` with 1000 elements (24 bytes per element on the stack) | 24612 (proven) | 24744 (proven) |
| every other program, the deepest: `target_param` or `target_arith_checked` | 368 / 360 / 348 | 480 / 448 / 496 |

The interrupt stack takes 8 bytes and the secondary stack at most 47 bytes (`target_param_sizes`) of 512. A complete
run of `bench/target/run.sh light-stm32f4` (73 minutes), which also builds every variant of `target_param`, measured 201
programs per mode and a deepest use of 384, 392 and 380 bytes (`target_param`) in the modes `checked`, `inlined` and
`proven`; `run.sh` does not run the two programs above, `run_inst.sh` and `run_rep.sh` do.

The stack of the benchmarks was 4 KiB, which is too little for the first two programs: they hold their input in an
array on the stack, and `target_instance` used the whole 4096 bytes (a first run with the pattern showed
`stack: 4096 of 4096 bytes`; `STACK_SIZE=0x1000 ./run_inst.sh` shows the failure of the check), `target_repeat` with
1000 elements needs 24 KiB. They wrote below the stack without a report; the checksums of the variants agreed, so the
results of the benchmarks did not depend on it as far as the checksums show. The project file of the benchmarks links
a stack of 32 KiB now (`STACK_SIZE`), which leaves 6 KiB beyond the deepest program; the programs keep their inputs on
the stack as a local array, and 32 KiB are available (the board has 128 KiB of RAM).
