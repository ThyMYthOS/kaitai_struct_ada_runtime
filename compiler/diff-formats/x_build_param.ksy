meta:
  id: x_build_param
  endian: le
doc: |
  Nested values with parameters that are numbers and booleans: the arguments are expressions of the fields put before,
  and the builder of the nested type keeps them for its own sizes and conditions.
seq:
  - id: n
    type: u1
  - id: first
    type: text(n)
  - id: second
    type: text_trailer(2 + 3, n > 3)
types:
  text:
    params:
      - id: len
        type: u4
    seq:
      - id: body
        type: str
        size: len
        encoding: ASCII
  text_trailer:
    params:
      - id: len
        type: u4
      - id: has_trailer
        type: bool
    seq:
      - id: body
        type: str
        size: len
        encoding: ASCII
      - id: trailer
        type: u1
        if: has_trailer
