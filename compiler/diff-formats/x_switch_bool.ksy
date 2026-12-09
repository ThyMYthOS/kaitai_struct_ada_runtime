# a `switch-on` over a Boolean that has the cases `true` and `false`, so that one of them always applies: cases of the
# same integer type, of different integer types, of user types, with an unreachable `_` case, with an `if`, in a type
# with a parameter, in the elements of a repetition and in a type cut out with a size
meta:
  id: x_switch_bool
  endian: le
seq:
  - id: k
    type: u1
  - id: same
    type:
      switch-on: k > 5
      cases:
        true: u2
        false: u2
  - id: mixed
    type:
      switch-on: k > 5
      cases:
        true: u1
        false: s4
  - id: shapes
    type:
      switch-on: (k & 1) == 1
      cases:
        true: wide
        false: narrow
  - id: with_else
    type:
      switch-on: k > 2
      cases:
        true: u1
        false: u2be
        _: u4
  - id: only_if
    type:
      switch-on: k < 4
      cases:
        true: u1
        false: u2
    if: k != 9
  - id: n
    type: u1
  - id: items
    type: item(k)
    repeat: expr
    repeat-expr: n
  - id: len
    type: u1
  - id: cut
    size: len
    type: item(k + 1)
types:
  wide:
    seq:
      - id: x
        type: u2
  narrow:
    seq:
      - id: y
        type: u1
      - id: z
        type: u1
  item:
    params:
      - id: p
        type: u1
    seq:
      - id: tag
        type: u1
      - id: by_param
        type:
          switch-on: p > 5
          cases:
            true: u1
            false: s4
      - id: by_tag
        type:
          switch-on: tag > 5
          cases:
            true: narrow
            false: wide
      - id: by_tag_int
        type:
          switch-on: tag > 5
          cases:
            true: u2
            false: u1
