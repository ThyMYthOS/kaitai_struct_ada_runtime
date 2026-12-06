meta:
  id: x_cycle_write_cut
  endian: le
doc: |
  Types that contain each other, written again with `--read-write`, where a field is cut out of the bytes: with a
  `size` that a field says, with `size-eos`, with a `terminator`, and with `process: xor(0x55)`, held by its owner or
  parsed late, and a field of its own type that is cut out. Each is a pair of types (or one) in the cycle, and some
  have a type around them that is not in the cycle but is written through the package `Deferred` because of what it
  holds (`box_eos`, `box_leos`).

  `hs` and `hb` (a type that holds a sized `hb`, which holds its items again, a repetition parsed late) and `ss` and
  `sc` (a field of its own type with a `size`) need the size from a field of their own value while the type is written
  in `Deferred`, which cannot see the fields: the type has a procedure `Write_Open_X` that opens the writer. In the
  data the sized fields have bytes that their value does not use (`hb` with a count of 0 and two bytes after it), which
  are written as zeros, so that the output differs from the input there and is the same after being parsed again.
seq:
  - id: sized
    type: hs
  - id: boxed_eos
    type: box_eos
  - id: held_term
    type: ht
  - id: late_size
    type: ls
  - id: late_term
    type: lt
  - id: boxed_late_eos
    type: box_leos
  - id: held_xor
    type: hx
  - id: late_xor
    type: lx
  - id: self_sized
    type: ss
  - id: self_term
    type: st
  - id: self_composed
    type: sc
types:
  hs:
    seq:
      - id: len
        type: u1
      - id: body
        type: hb
        size: len
  hb:
    seq:
      - id: count
        type: u1
      - id: items
        type: hs
        repeat: expr
        repeat-expr: count
  box_eos:
    seq:
      - id: len
        type: u1
      - id: inner
        type: ea
        size: len
  ea:
    seq:
      - id: tag
        type: u1
      - id: eb
        type: eb
        size-eos: true
  eb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: ea
        if: kind == 1
  ht:
    seq:
      - id: tag
        type: u1
      - id: tb
        type: tb
        terminator: 0
  tb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: ht
        if: kind == 1
  ls:
    seq:
      - id: tag
        type: u1
      - id: lsb
        type: lsb
  lsb:
    seq:
      - id: kind
        type: u1
      - id: len
        type: u1
      - id: inner
        type: ls
        size: len
        if: kind == 1
  lt:
    seq:
      - id: tag
        type: u1
      - id: ltb
        type: ltb
  ltb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: lt
        terminator: 0
        if: kind == 1
  box_leos:
    seq:
      - id: len
        type: u1
      - id: inner
        type: lea
        size: len
  lea:
    seq:
      - id: tag
        type: u1
      - id: leb
        type: leb
  leb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: lea
        size-eos: true
        if: kind == 1
  hx:
    seq:
      - id: len
        type: u1
      - id: xb
        type: xb
        size: len
        process: xor(0x55)
  xb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: hx
        if: kind == 1
  lx:
    seq:
      - id: tag
        type: u1
      - id: lxb
        type: lxb
  lxb:
    seq:
      - id: kind
        type: u1
      - id: len
        type: u1
      - id: inner
        type: lx
        size: len
        process: xor(0x55)
        if: kind == 1
  ss:
    seq:
      - id: len
        type: u1
      - id: next
        type: ss
        size: len
        if: len != 0
  st:
    seq:
      - id: more
        type: u1
      - id: next
        type: st
        terminator: 0
        if: more == 1
  sc:
    seq:
      - id: len
        type: u1
      - id: next
        type: sc
        size: len
        if: len != 0
      - id: tail
        type: sd
  sd:
    seq:
      - id: k
        type: u1
      - id: back
        type: sc
        if: k == 1
