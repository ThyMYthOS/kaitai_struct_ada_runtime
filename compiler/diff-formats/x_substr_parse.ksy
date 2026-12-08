# `substring` of a string where `Parse` evaluates it: as a `size`, in `valid`, in `if`, in `switch-on`, as the count of a
# repetition, in a comparison, as an argument of a nested type that takes a string, and in a nested type that reads
# the string of its parent; the strings are fields of the type and of the types that it contains, in ASCII, UTF-8 and
# ISO-8859-1. The data of the seed makes every size a number, and mutated data makes some of the expressions undefined,
# which both parsers then fail on
meta:
  id: x_substr_parse
  encoding: ISO-8859-1
seq:
  - id: head
    type: str
    size: 6
  - id: key
    type: str
    size: 4
    encoding: ISO-8859-1
  - id: body
    size: head.substring(0, 2).to_i
  - id: tail
    type: str
    size: head.substring(2, 3).to_i
    valid:
      expr: _.substring(0, 1) != "."
  - id: opt
    size: 2
    if: head.substring(3, 5) == "ab"
  - id: opt_neg
    size: 1
    if: key.substring(-1, 100) == "z"
  - id: kind
    type:
      switch-on: head.substring(5, 6)
      cases:
        '"x"': kind_x
        '"y"': kind_y
  - id: items
    type: item
    repeat: expr
    repeat-expr: key.substring(0, 1).to_i
  - id: sub
    type: sub(key.substring(1, 3).to_i, head.substring(0, 2) == "03")
  - id: text
    type: str
    size: 3
    encoding: UTF-8
    valid:
      expr: _.substring(1, 2) == "é" or _.substring(0, 1) == "a"
  - id: rest
    size-eos: true
instances:
  hs:
    value: head.substring(0, 2)
  ks:
    value: key.substring(1, 3) == "23"
  nested_choice:
    value: sub.first_two
types:
  item:
    seq:
      - id: v
        type: u1
  kind_x:
    seq:
      - id: x
        type: u1
  kind_y:
    seq:
      - id: y
        type: u2le
  sub:
    params:
      - id: tag
        type: u4
      - id: three
        type: bool
    seq:
      - id: data
        size: tag % 10
      - id: pick
        size: _parent.head.substring(2, 3).length + 1
      - id: checked
        type: u1
        valid:
          expr: _parent.key.substring(1, 2) != "."
      - id: inner
        type: str
        size: 2
        encoding: ISO-8859-1
        if: three and _parent.key.substring(0, 2) == "22"
    instances:
      first_two:
        value: _parent.head.substring(0, 2) == "03"
      key_tail:
        value: _parent.key.substring(2, 4) == "3z"
