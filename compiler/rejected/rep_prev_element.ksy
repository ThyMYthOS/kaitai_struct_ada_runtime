# error: subscript of the repeated member `groups` with an index that is not a constant
#
# The previous element of a repetition, `groups[_index - 1]`, is what `vlq_base128_le` of the repository of formats
# uses to give each group the sum and the factor of the one before it (`imports_abs` imports it). It could be had in
# constant time: the cursor of the field would hold the element it has just read and pass it on. The description is
# still not generated, for a reason that has nothing to do with the subscript: its third argument is
# `_index != 0 ? (_index == 9 ? 0x8000_0000_0000_0000 : groups[_index - 1].multiplier * 128) : 1`, a conditional whose
# branches are a number above the largest S64 and an S64 expression, and the compiler computes expressions in S64 only
# (the literal is accepted only as an operand of a comparison, see `big_literal_arithmetic`). With the literal and the
# subscript replaced by numbers the format is generated.
meta:
  id: rep_prev_element
  endian: le
seq:
  - id: groups
    type: |
      group(_index, _index != 0 ? groups[_index - 1].total : 0)
    repeat: until
    repeat-until: not _.more
types:
  group:
    params:
      - id: idx
        type: s4
      - id: before
        type: u2
    seq:
      - id: flag
        type: u1
    instances:
      more:
        value: flag > 127
      total:
        value: before + (flag & 127)
