# Strings that end at a terminator of more than one byte (`strz` in UTF-16 or UTF-32): every combination of `include`,
# `consume` and `eos-error`, elements of a repetition, windows in which the terminator is missing or only a part of it
# is left, and a string at the end of the stream
meta:
  id: x_term_multi
  endian: le
  encoding: UTF-16LE
seq:
  - id: plain
    type: strz
  - id: incl
    type: strz
    include: true
  - id: keep
    type: strz
    consume: false
  - id: keep_term
    type: u2le
  - id: wide
    type: strz
    encoding: UTF-32BE
  - id: pair
    type: strz
    repeat: expr
    repeat-expr: 2
  - id: win_plain
    type: tail_plain
    size: 10
  - id: win_incl
    type: tail_incl
    size: 10
  - id: win_keep
    type: tail_keep
    size: 10
  - id: win_rep
    type: tail_rep
    size: 10
  - id: last
    type: strz
    eos-error: false
types:
  tail_plain:
    seq:
      - id: s
        type: strz
        eos-error: false
      - id: rest
        size-eos: true
  tail_incl:
    seq:
      - id: s
        type: strz
        include: true
        eos-error: false
      - id: rest
        size-eos: true
  tail_keep:
    seq:
      - id: s
        type: strz
        consume: false
        eos-error: false
      - id: rest
        size-eos: true
  tail_rep:
    seq:
      - id: items
        type: strz
        repeat: eos
