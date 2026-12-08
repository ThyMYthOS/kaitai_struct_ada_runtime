# constants of bytes and strings with `if`: the condition reads the buffer (a string field), reads an integer only, is
# constant, reaches into the parent and `_io`; the alias of a conditional constant, its size, a comparison; the same in
# a nested type (a constant used through another type is in compiler/rejected)
meta:
  id: x_const_cond
  encoding: UTF-8
seq:
  - id: tag
    type: str
    size: 2
  - id: n
    type: u1
  - id: sub
    type: sub
  - id: rest
    type: str
    size-eos: true
instances:
  gruss:
    value: '"üß"'
  magic:
    value: '[1, 2, 3]'
  by_str:
    value: gruss
    if: tag == "ab"
  by_int:
    value: gruss
    if: n > 5
  by_rest:
    value: magic
    if: rest == "xyz"
  by_both:
    value: gruss
    if: tag == "ab" and n > 5
  by_true:
    value: gruss
    if: 1 == 1
  by_false:
    value: magic
    if: 1 == 2
  by_sub:
    value: magic
    if: sub.s == "z"
  # what is made of a constant with `if` has that `if` itself (what has none is in x_const_alias)
  size_cond:
    value: by_rest.size
    if: rest == "xyz"
  length_cond:
    value: by_str.length
    if: tag == "ab"
  cmp_cond:
    value: by_str == "üß"
    if: tag == "ab"
  cmp_rest:
    value: rest == by_str
    if: tag == "ab"
  num:
    value: 5
    if: tag == "ab"
  num_alias:
    value: num + 1
    if: tag == "ab"
types:
  sub:
    seq:
      - id: s
        type: str
        size: 1
    instances:
      magic:
        value: '[7, 8]'
      cond_parent:
        value: magic
        if: _parent.n > 5
      cond_parent_str:
        value: magic
        if: _parent.tag == "ab"
      cond_io:
        value: magic
        if: _io.size > 4
      cond_own:
        value: magic
        if: s == "z"
      same:
        value: magic == [7, 8]
      sizes:
        value: magic.size + magic[0]
      alias:
        value: magic
      size_cond:
        value: cond_own.size
        if: s == "z"
      cmp_conds:
        value: cond_own == alias
        if: s == "z"
      num:
        value: 5
        if: s == "z"
      num_alias:
        value: num + 1
        if: s == "z"
