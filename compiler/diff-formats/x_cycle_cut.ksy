meta:
  id: x_cycle_cut
  endian: le
doc: |
  Five cycles of two nested types each, in which the field that is parsed late is cut out of the bytes: with a `size`
  that a field reads (`sa`, `sb`), with a `terminator` (`ta`, `tb`), with a `size` and a `terminator` (`ua`, `ub`),
  with a `size` and `process: xor(0x55)` (`xa`, `xb`), and with `size-eos` (`ea`, `eb`). The record keeps the cut
  bytes as a slice and the accessor parses the value from them again (a processed one first undoes the processing
  into an array of the caller). The data file nests the sized one three levels deep and the others one level; the
  mutations reach an empty and a too short substream, a missing terminator and a failure inside the substream.
seq:
  - id: s
    type: sa
  - id: t
    type: ta
  - id: u
    type: ua
  - id: x
    type: xa
  - id: e
    type: ea
types:
  sa:
    seq:
      - id: tag
        type: u1
      - id: sb
        type: sb
  sb:
    seq:
      - id: kind
        type: u1
      - id: len
        type: u1
      - id: inner
        type: sa
        size: len
        if: kind == 1
  ta:
    seq:
      - id: tag
        type: u1
      - id: tb
        type: tb
  tb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: ta
        terminator: 0
        if: kind == 1
  ua:
    seq:
      - id: tag
        type: u1
      - id: ub
        type: ub
  ub:
    seq:
      - id: kind
        type: u1
      - id: len
        type: u1
      - id: inner
        type: ua
        size: len
        terminator: 0
        if: kind == 1
  xa:
    seq:
      - id: tag
        type: u1
      - id: xb
        type: xb
  xb:
    seq:
      - id: kind
        type: u1
      - id: len
        type: u1
      - id: inner
        type: xa
        size: len
        process: xor(0x55)
        if: kind == 1
  ea:
    seq:
      - id: tag
        type: u1
      - id: eb
        type: eb
  eb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: ea
        size-eos: true
        if: kind == 1
