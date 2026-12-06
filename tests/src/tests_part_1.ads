--  Part 1 of the tests: the operations of the library.
--
--  The tests are split into parts so that the program of each part fits the flash of the STM32F4 with room to
--  spare (see tests/target/).  Every test package is run by exactly one part: the programs of tests/target/src
--  run one part each, and tests/host/tests_main.adb runs all parts.  scripts/check.sh test fails if a package
--  *_tests is in none.  A new package goes into the part with the most room; tests/target/run.sh prints the use
--  of the flash of each program.  Start a part of its own when none has room.

procedure Tests_Part_1;
