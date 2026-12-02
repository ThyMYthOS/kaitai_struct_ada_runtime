# A repetition of a field whose type depends on a value: the selector is an earlier repetition at `_index`, `_index`
# itself, an earlier field; the cases are structures with a size, structures without, and elements that read nothing
meta:
  id: x_rep_switch
  endian: le
seq:
  - id: qty
    type: u1
  - id: kinds
    type: u1
    repeat: expr
    repeat-expr: qty
  - id: items
    size: 3
    repeat: expr
    repeat-expr: qty
    type:
      switch-on: kinds[_index]
      cases:
        1: small
        2: small
        3: big
  - id: mixed
    repeat: expr
    repeat-expr: 3
    type:
      switch-on: _index
      cases:
        0: pair(_index)
        1: tri
        _: empty
  - id: tag
    type: u1
  - id: tagged
    repeat: expr
    repeat-expr: qty
    type:
      switch-on: tag
      cases:
        1: pair(1)
        _: empty
  - id: count_items
    type: u1
    if: items.size > 1
  - id: tail
    size: 2
    repeat: eos
    type:
      switch-on: _index % 2
      cases:
        0: even
        1: odd
instances:
  n_items:
    value: items.size
  n_tail:
    value: tail.size
types:
  empty:
    seq: []
  small:
    seq:
      - id: a
        type: u1
        valid:
          max: 200
      - id: b
        type: u2
  big:
    seq:
      - id: v
        type: u2
      - id: rest
        size-eos: true
  pair:
    params:
      - id: idx
        type: u4
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
      - id: c
        size: idx
  tri:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
      - id: c
        type: u1
  even:
    seq:
      - id: v
        type: u2
  odd:
    seq:
      - id: lo
        type: u1
      - id: hi
        type: u1
