# casts: the case of a switch, a value of the own type, integers; value instances that are values of a type
meta:
  id: x_cast
  endian: le
seq:
  - id: items
    type: item
    repeat: expr
    repeat-expr: 3
  - id: head
    type: item
instances:
  # the case of the switch of an element that Parse keeps; a number does not reach the other case
  first_a:
    value: items[0].body.as<a>
  first_a_n:
    value: items[0].body.as<a>.n
  second_b_s:
    value: items[1].body.as<b>.s
  second_b_len:
    value: items[1].body.as<b>.s.length
  third_a_n:
    value: items[2].body.as<a>.n
  # the field of a held value, and the value under another name or with a cast to its type
  head_a_n:
    value: head.body.as<a>.n
  head_copy:
    value: head
  head_same:
    value: head.as<item>
  head_same_tag:
    value: head.as<item>.tag
  # a parse instance is parsed whenever it is asked for; the same under another name
  tail:
    pos: 12
    type: item
  tail_alias:
    value: tail.as<item>
  tail_again:
    value: tail_alias
  # an integer cast to a type that holds it
  tag_u1:
    value: items[0].tag.as<u1>
  tag_wide:
    value: (items[0].tag + 1).as<s2>
  tag_flag:
    value: (items[1].tag == 2).as<bool>
types:
  item:
    seq:
      - id: tag
        type: u1
      - id: body
        type:
          switch-on: tag
          cases:
            1: a
            2: b
    instances:
      # a cast of the own field
      as_a:
        value: body.as<a>
        if: tag == 1
      as_a_n:
        value: body.as<a>.n
        if: tag == 1
  a:
    seq:
      - id: n
        type: u2
  b:
    seq:
      - id: s
        type: str
        size: 2
        encoding: ASCII
