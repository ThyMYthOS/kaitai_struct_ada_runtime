meta:
  id: x_build_flat
  endian: le
doc: |
  Numbers, an enumeration, a float, bit fields, fixed bytes and a string, a fixed content and a nested value: the
  shapes of a builder that need no state beyond the step.
seq:
  - id: magic
    contents: [0x42, 0x4c]
  - id: version
    type: u1
    valid:
      min: 1
      max: 3
  - id: mode
    type: u1
    enum: mode
    valid:
      in-enum: true
  - id: wide
    type: u4be
  - id: signed
    type: s2
  - id: ratio
    type: f4
  - id: flag
    type: b1
  - id: nibble
    type: b3
  - id: rest
    type: b4
  - id: tag
    size: 3
  - id: name
    type: str
    size: 4
    encoding: ASCII
  - id: inner
    type: inner
  - id: tail
    type: u2be
types:
  inner:
    seq:
      - id: lo
        type: u1
      - id: hi
        type: u1
        valid:
          max: 100
      - id: deep
        type: deepest
  deepest:
    seq:
      - id: z
        type: s4le
enums:
  mode:
    type: u1
    values:
      1: idle
      2: run
