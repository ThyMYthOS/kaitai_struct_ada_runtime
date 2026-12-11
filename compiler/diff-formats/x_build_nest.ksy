meta:
  id: x_build_nest
  endian: le
doc: |
  A nested value cut from the stream with a size that an earlier field gives, with an optional field before it: the
  builder keeps the size and begins the value on a writer over just its bytes.
seq:
  - id: kind
    type: u1
  - id: len_body
    type: u1
  - id: extra
    type: u2
    if: kind == 1
  - id: body
    type: body_t
    size: len_body
  - id: trailer
    type: u1
types:
  body_t:
    seq:
      - id: a
        type: u2
      - id: b
        type: u1
      - id: c
        type: u1
