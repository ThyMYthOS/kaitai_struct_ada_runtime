meta:
  id: x_set_flat
  endian: le
seq:
  - id: magic
    contents: [0x53, 0x46]
  - id: kind
    type: u1
    enum: kind
    valid:
      in-enum: true
  - id: level
    type: u1
    valid:
      max: 100
  - id: ratio
    type: u2
    valid:
      any-of: [1, 2, 4]
  - id: flag
    type: b1
  - id: nibble
    type: b3
  - id: pad
    type: b4
  - id: wide
    type: s4
  - id: has_extra
    type: u1
  - id: extra
    type: u2
    if: has_extra != 0
  - id: temp
    type: f4
  - id: label
    type: str
    size: 2
    encoding: ASCII
  - id: head
    type: head
  - id: tail
    type: u1
instances:
  twice:
    value: wide * 2
types:
  head:
    seq:
      - id: major
        type: u1
      - id: minor
        type: u1
        valid:
          min: 1
          max: 9
enums:
  kind:
    type: u1
    values:
      1: small
      2: big
