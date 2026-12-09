# a field whose type is an integer of different kinds, chosen by a value that is not a plain field of the same type: a
# parameter, a field of `_parent`, a field of `_root` and a value instance, with and without a `_` case, once in a
# nested type and once in the elements of a repetition of it (`Write` evaluates the value again)
meta:
  id: x_write_switch_ctx
  endian: le
seq:
  - id: sel
    type: u1
  - id: inner
    type: part(sel)
  - id: derived_sw
    type:
      switch-on: twice
      cases:
        2: u1
        4: u2
  - id: parts
    type: part(sel)
    repeat: expr
    repeat-expr: 2
instances:
  twice:
    value: sel * 2
types:
  part:
    params:
      - id: psel
        type: u1
    seq:
      - id: by_param
        type:
          switch-on: psel
          cases:
            1: u1
            2: u4le
      - id: by_parent
        type:
          switch-on: _parent.sel
          cases:
            1: u2le
            2: s1
      - id: by_root
        type:
          switch-on: _root.sel
          cases:
            1: s4be
            2: s2le
            _: u1
