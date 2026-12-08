# a value instance that is the constant with `if` of another, or is made from it, and has no `if` itself: it is not
# defined where the condition of the constant does not hold. Python gives None for the alias and fails for what is
# made of it; Ada has neither (Has_X is false), see KNOWN_DIFFERENCES of scripts/diff-python.sh
meta:
  id: x_const_alias
  encoding: UTF-8
seq:
  - id: tag
    type: str
    size: 2
  - id: n
    type: u1
  - id: sub
    type: sub
instances:
  gruss:
    value: '"üß"'
  by_str:
    value: gruss
    if: tag == "ab"
  by_int:
    value: gruss
    if: n > 5
  alias_cond:
    value: by_str
  alias_int:
    value: by_int
  length_cond:
    value: by_str.length
  cmp_cond:
    value: by_str == "üß"
types:
  sub:
    seq:
      - id: s
        type: str
        size: 1
    instances:
      cond_own:
        value: '[7, 8]'
        if: s == "z"
      alias_of_cond:
        value: cond_own
      size_cond:
        value: cond_own.size
