meta:
  id: x_set_nest
  endian: le
doc: |
  Nested values at two levels. The parent has no relation that reads them, so the nested value as a whole can be
  put back after a field of it was changed.
seq:
  - id: magic
    contents: [0x4e, 0x53]
  - id: hdr
    type: header
  - id: count
    type: u1
  - id: tail
    type: tail
types:
  header:
    seq:
      - id: version
        type: u1
        valid:
          min: 1
          max: 3
      - id: flags
        type: u2
      - id: inner
        type: inner
  inner:
    seq:
      - id: a
        type: u2
      - id: b
        type: s1
      - id: label
        type: str
        size: 3
        encoding: ASCII
  tail:
    seq:
      - id: x
        type: u1
      - id: y
        type: u1
