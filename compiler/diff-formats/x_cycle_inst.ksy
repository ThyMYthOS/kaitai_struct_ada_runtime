meta:
  id: x_cycle_inst
  endian: le
doc: |
  Types that contain each other where only a parse instance can open the cycle: `a` has an instance `far`, a `b` at
  the position that the field `ofs` gives (absent where `ofs` is 0), and `b` holds an `a` that it always parses. `Parse`
  does not read the instance, so the procedure that does moves to the package `Deferred`, and the position is worked
  out by a procedure of `a` (`pos` reads a field, which `Deferred` cannot see). A second pair has a position that is an
  expression and the `if` on the instance reads another field. The data file follows the instances two levels deep; the
  mutations reach a position beyond the data, one that points backwards (a chain that does not end: the dump of
  both sides stops at its limit) and a failure inside the instance.
seq:
  - id: first
    type: a
  - id: second
    type: c
types:
  a:
    seq:
      - id: tag
        type: u1
      - id: ofs
        type: u1
    instances:
      far:
        pos: ofs
        type: b
        if: ofs != 0
  b:
    seq:
      - id: k
        type: u1
      - id: back
        type: a
  c:
    seq:
      - id: n
        type: u1
      - id: m
        type: u1
    instances:
      whole:
        pos: m + 1
        type: d
        if: n != 0 and m > 2
  d:
    seq:
      - id: v
        type: u1
      - id: again
        type: c
