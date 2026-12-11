meta:
  id: x_build_state
  endian: le
doc: |
  Fields whose presence, size or count depends on a value put earlier: the builder keeps those values.
seq:
  - id: flag
    type: u1
  - id: extra
    type: u2
    if: flag != 0
  - id: len
    type: u1
  - id: body
    size: len
  - id: label
    type: str
    size: len
    encoding: ASCII
  - id: count
    type: u1
  - id: items
    type: u2
    repeat: expr
    repeat-expr: count
  - id: tail
    type: u1
