# fields whose type is an integer of different kinds, chosen by a value, in an element of a repetition, as `Write` has
# to write them again with the width, the sign and the byte order of the case that was read: unsigned cases of
# every width and both byte orders with a `_` case and several values for one case, signed cases of every width
# without a `_` case, a mix of signed and unsigned cases, a switch on an expression, on an enumeration with an `if`,
# and on a string
meta:
  id: x_write_switch
  endian: le
seq:
  - id: num_items
    type: u1
  - id: items
    type: item
    repeat: expr
    repeat-expr: num_items
enums:
  kind:
    type: u1
    values:
      1: small
      2: big
types:
  item:
    seq:
      - id: tag
        type: u1
      - id: kind
        type: u1
        enum: kind
      - id: name
        type: str
        size: 1
        encoding: ASCII
      - id: widths
        type:
          switch-on: tag
          cases:
            0: u1
            1: u2be
            2: u4le
            3: u8be
            4: u1
            5: u1
            _: u2le
      - id: signs
        type:
          switch-on: tag
          cases:
            0: s1
            1: s2le
            2: s4be
            3: s8le
      - id: mixed
        type:
          switch-on: tag & 3
          cases:
            0: u1
            1: s2le
            2: u4be
            3: s1
      - id: by_kind
        type:
          switch-on: kind
          cases:
            kind::small: u1
            kind::big: u4be
            _: u2le
        if: tag != 7
      - id: by_name
        type:
          switch-on: name
          cases:
            '"a"': u2le
            '"b"': u1
