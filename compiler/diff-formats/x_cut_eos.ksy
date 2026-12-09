# a user type that is cut at the end of its stream: a terminator with `eos-error: false` (consumed, included, not
# consumed), where the terminator may be missing, and `size-eos`; the type reads fewer bytes than the cut holds
meta:
  id: x_cut_eos
  endian: le
seq:
  - id: len
    type: u1
  - id: boxes
    type: box
    size: len
    repeat: eos
types:
  one:
    seq:
      - id: v
        type: u1
  box:
    seq:
      - id: kind
        type: u1
      - id: a
        type: one
        terminator: 0
        eos-error: false
        if: kind == 1
      - id: b
        type: one
        terminator: 0
        eos-error: false
        include: true
        if: kind == 2
      - id: c
        type: one
        terminator: 0
        eos-error: false
        consume: false
        if: kind == 3
      - id: d
        type: one
        size-eos: true
        if: kind == 4
      - id: e
        type: u1
        if: not _io.eof
