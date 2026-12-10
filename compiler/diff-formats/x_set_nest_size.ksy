meta:
  id: x_set_nest_size
  endian: le
doc: |
  The parent reads a nested value: the size of a field and an `if`. Check states both for the nested value that was put back.
seq:
  - id: hdr
    type: header
  - id: body
    type: body
    size: hdr.len
  - id: opt
    type: u1
    if: hdr.flag != 0
  - id: data
    size: hdr.len
types:
  header:
    seq:
      - id: len
        type: u1
      - id: flag
        type: u1
  body:
    seq:
      - id: p
        type: u2
      - id: q
        type: u1
