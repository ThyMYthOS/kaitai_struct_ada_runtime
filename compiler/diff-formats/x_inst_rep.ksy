# Parse instances with `repeat`: elements of bytes, structures with a size, `until` and `eos`, a count and a position
# from the data, an `if`; and one that the `seq` needs (kept, with a `valid`), which `.size` is used by a field
meta:
  id: x_inst_rep
  endian: le
seq:
  - id: ofs
    type: u1
  - id: entry_size
    type: u1
  - id: qty
    type: u1
  - id: mode
    type: u1
  - id: guard
    type: u1
    repeat: expr
    repeat-expr: 2
    valid:
      max: 200
  - id: guarded
    type: u1
    if: guard_inst.size == 2
instances:
  guard_inst:
    pos: 4
    type: u1
    repeat: expr
    repeat-expr: 2
    valid:
      max: 200
  entries:
    pos: ofs
    size: entry_size
    repeat: expr
    repeat-expr: qty
  records:
    pos: ofs
    type: rec
    size: entry_size
    repeat: expr
    repeat-expr: qty
    if: mode > 0
  heads:
    pos: ofs
    type: head
    repeat: until
    repeat-until: _.tag == 0 or _index >= 2
  words:
    pos: ofs
    size: 2
    repeat: eos
  rows:
    pos: ofs
    type: rec2(_index)
    size: entry_size
    repeat: expr
    repeat-expr: 2
types:
  rec:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
        valid:
          max: 250
      - id: rest
        size-eos: true
  rec2:
    params:
      - id: n
        type: u4
    seq:
      - id: a
        type: u1
      - id: pad
        size: n
        doc: as many bytes as the number of the element
  head:
    seq:
      - id: tag
        type: u1
      - id: len
        type: u1
      - id: body
        size: len
