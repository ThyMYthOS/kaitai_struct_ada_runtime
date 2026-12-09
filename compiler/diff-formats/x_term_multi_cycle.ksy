# Types that contain each other, written again with `--read-write`, with strings that end at a terminator of more than
# one byte (`strz` in UTF-16 or UTF-32): in a type that holds another one that holds the first again, with `include`,
# in a repetition, and in a window of a type that is parsed late
meta:
  id: x_term_multi_cycle
  endian: le
  encoding: UTF-16LE
seq:
  - id: head
    type: strz
  - id: has_body
    type: u1
  - id: body
    type: node
    if: has_body != 0
types:
  node:
    seq:
      - id: label
        type: strz
        include: true
      - id: num_names
        type: u1
      - id: names
        type: strz
        encoding: UTF-32LE
        repeat: expr
        repeat-expr: num_names
      - id: has_more
        type: u1
      - id: more
        type: x_term_multi_cycle
        if: has_more != 0
      - id: window
        type: tail
        size: 8
  tail:
    seq:
      - id: text
        type: strz
        eos-error: false
      - id: node
        type: node
        if: text == ""
