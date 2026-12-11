meta:
  id: x_build_hdrlen
  endian: le
doc: |
  What a size, an `if`, a count and a `valid` that come after a nested value read of it: the header gives the length
  of the body, whether an optional field is there (through a nested value of its own), how many elements follow and the
  least value of the trailer. The builder keeps these values from the builder of the header when it ends it.
seq:
  - id: magic
    type: u1
  - id: hdr
    type: header
  - id: body
    size: hdr.len
  - id: opt
    type: u2
    if: hdr.flags.has_opt
  - id: items
    type: item
    repeat: expr
    repeat-expr: hdr.count
  - id: tail
    type: u1
    valid:
      min: hdr.lo
types:
  header:
    seq:
      - id: version
        type: u1
        valid:
          any-of: [1, 2, 3]
      - id: flags
        type: flags
      - id: len
        type: u1
        valid:
          max: 4
      - id: count
        type: u1
        valid:
          max: 3
      - id: lo
        type: u1
  flags:
    seq:
      - id: has_opt
        type: b1
      - id: reserved
        type: b3
      - id: level
        type: b4
  item:
    seq:
      - id: a
        type: u1
      - id: b
        type: u2
