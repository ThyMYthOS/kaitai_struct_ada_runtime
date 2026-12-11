meta:
  id: x_build_validsib
  endian: be
doc: |
  `valid` with `min`, `max`, `eq`, `any-of` and a range that read fields before it, of the type and of a nested value:
  the builder keeps those fields and the precondition of the step states the restriction over them.
seq:
  - id: lo
    type: u1
  - id: hi
    type: u1
    valid:
      min: lo
  - id: a
    type: u1
    valid:
      max: hi
  - id: b
    type: u1
    valid:
      any-of: [lo, hi]
  - id: c
    type: u1
    valid:
      eq: lo
  - id: d
    type: u1
    valid:
      min: lo
      max: hi
  - id: hdr
    type: header
  - id: e
    type: u2
    valid:
      min: hdr.lo
types:
  header:
    seq:
      - id: lo
        type: u1
      - id: hi
        type: u1
        valid:
          min: lo
