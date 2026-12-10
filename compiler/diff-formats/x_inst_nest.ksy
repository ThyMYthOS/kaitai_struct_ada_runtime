# Write of the parse instances of values that lie in the stream of another type: a nested value, the elements of a
# repetition and a case of a switch have their instances written after all the fields of the stream, so that a field that
# follows does not replace them (the bytes that a later field with a size does not use are zeros, and a later window is
# written whole). The instances point into the bytes of an earlier field, of a later field, of a later window and into
# the bytes after the fields; two instances of the type overlap with different extents; an element of a repetition in
# a window of its own has an instance whose position counts in that window
meta:
  id: x_inst_nest
  endian: le
seq:
  - id: c
    type: child
  - id: gap
    size: 3
  - id: boxed
    type: one
    size: 8
  - id: kids
    type: child
    repeat: expr
    repeat-expr: 2
  - id: late
    type: one
    size: 6
  - id: wins
    type: win
    size: 5
    repeat: expr
    repeat-expr: 2
  - id: opt
    type: child
    if: c.ofs > 3
  - id: tag
    type: u1
  - id: sw
    type:
      switch-on: tag
      cases:
        1: child
        2: one
instances:
  early:
    pos: 0
    type: u2
  tail:
    pos: 33
    type: u4
  in_late:
    pos: 14
    type: u2
  ov_a:
    pos: 8
    type: u4
  ov_b:
    pos: 10
    type: u4
  ov_c:
    pos: 9
    size: 3
types:
  child:
    seq:
      - id: ofs
        type: u1
    instances:
      word:
        pos: ofs
        type: u2
  one:
    seq:
      - id: v
        type: u1
  win:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
    instances:
      deep:
        pos: a
        type: u1
      pair:
        pos: a
        type: u2
