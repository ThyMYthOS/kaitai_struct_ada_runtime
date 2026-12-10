meta:
  id: x_set_nest_arg
  endian: le
doc: |
  The argument of a nested value is computed from another nested value: that value gets no setter (Check does not state
  the argument), the fields of the types still have setters.
seq:
  - id: hdr
    type: header
  - id: body
    type: body(hdr.mode)
types:
  header:
    seq:
      - id: mode
        type: u1
      - id: n
        type: u1
  body:
    params:
      - id: mode
        type: u1
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
        if: mode != 0
