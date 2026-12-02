# The least and largest of repetitions of floats that hold an infinity or a not-a-number: the Python target computes with
# them, the Ada backend has no such values and the expressions that need them are undefined (a known difference of
# scripts/diff-python.sh). `fin` is all finite, as a control; `one` has a single element.
meta:
  id: x_rep_minmax_nonfinite
  endian: le
seq:
  - id: fin
    type: f8
    repeat: expr
    repeat-expr: 3
  - id: inf
    type: f8
    repeat: expr
    repeat-expr: 3
  - id: nan
    type: f4
    repeat: expr
    repeat-expr: 2
  - id: one
    type: f4
    repeat: expr
    repeat-expr: 1
instances:
  fin_min:
    value: fin.min
  fin_max:
    value: fin.max
  inf_first:
    value: inf.first
  inf_second:
    value: inf[1]
  inf_min:
    value: inf.min
  inf_max:
    value: inf.max
  nan_first:
    value: nan.first
  nan_min:
    value: nan.min
  nan_max:
    value: nan.max
  one_min:
    value: one.min
  one_max:
    value: one.max
