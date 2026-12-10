# Write of parse instances from the bytes of the input: an instance whose type has instances of its own that point
# outside the bytes of the instance (`holder`), instances that read up to the end of the stream (`rest`, `recs` and
# `txt` give the output the length of the input), and an instance that the `seq` needs (`width`, written from its
# value) that the bytes of other instances cover (`cover`)
meta:
  id: x_inst_span
  endian: le
seq:
  - id: first
    type: u1
  - id: pos_far
    type: u1
  - id: data
    size: width
instances:
  width:
    pos: 0
    type: u1
  holder:
    pos: 2 + width
    type: head
  cover:
    pos: 0
    size: 3
    type: one
  rest:
    pos: pos_far
    size-eos: true
  recs:
    pos: pos_far
    type: pair
    repeat: eos
  txt:
    pos: pos_far
    type: str
    terminator: 0
    eos-error: false
    encoding: ASCII
types:
  head:
    seq:
      - id: ofs
        type: u1
      - id: leaf
        type: leaf
    instances:
      far:
        pos: ofs
        type: u2
  leaf:
    seq:
      - id: k
        type: u1
    instances:
      back:
        pos: 1
        type: u1
  one:
    seq:
      - id: x
        type: u1
  pair:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
