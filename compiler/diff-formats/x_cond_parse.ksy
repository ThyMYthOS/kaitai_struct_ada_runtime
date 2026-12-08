# a conditional expression between a slice and another value where `Parse` needs it: as `size`, as the number of
# repetitions, in `valid`, in `if`, in `switch-on`, inside a nested type that has a parameter, and in an element of a
# repetition; the conditions read integers and strings. The fields with the suffix _lo have the same conditions
# with lo, so that the other branch is taken
meta:
  id: x_cond_parse
  encoding: UTF-8
seq:
  - id: sel
    type: u1
  - id: lo
    type: u1
  - id: tag
    type: str
    size: 2
  - id: nm
    type: str
    size: 3
  - id: body
    size: '(sel > 5 ? nm : "zz").length'
  - id: reps
    type: u1
    repeat: expr
    repeat-expr: '(tag == "ab" ? nm : "x").length'
  - id: checked
    size: 1
    valid: 'sel > 5 ? [1] : [2]'
  - id: by_if
    type: u1
    if: '(sel > 5 ? nm : "none") == "abc"'
  - id: kind
    type: u1
    if: '(sel > 5 ? nm : tag) != "ab"'
  - id: sw
    type:
      switch-on: '(sel > 5 ? nm : tag).length'
      cases:
        2: u2le
        3: u1
  - id: nested
    type: part(sel)
  - id: many
    type: part(sel)
    repeat: expr
    repeat-expr: 2
  - id: body_lo
    size: '(lo > 5 ? nm : "zz").length'
  - id: reps_lo
    type: u1
    repeat: expr
    repeat-expr: '(nm == "ab" ? nm : "x").length'
  - id: checked_lo
    size: 1
    valid: 'lo > 5 ? [1] : [2]'
  - id: by_if_lo
    type: u1
    if: '(lo > 5 ? nm : "none") == "none"'
  - id: kind_lo
    type: u1
    if: '(lo > 5 ? nm : tag) != "ab"'
  - id: sw_lo
    type:
      switch-on: '(lo > 5 ? nm : tag).length'
      cases:
        2: u2le
        3: u1
  - id: nested_lo
    type: part(lo)
types:
  part:
    params:
      - id: psel
        type: u1
    seq:
      - id: inner
        type: str
        size: 2
      - id: alt
        type: str
        size: 2
      - id: data
        size: 2
    instances:
      pick:
        value: 'psel > 5 ? inner : alt'
      pick_eq:
        value: '(psel > 5 ? inner : alt) == "ab"'
      pick_lit:
        value: 'psel > 5 ? inner : "zz"'
      pick_len:
        value: '(psel > 5 ? data : [1, 2, 3]).size'
