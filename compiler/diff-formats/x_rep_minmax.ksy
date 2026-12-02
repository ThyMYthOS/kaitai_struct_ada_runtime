# The first, last and numbered element, and the least and largest, of repetitions of floats and of strings, in
# instances and in float expressions, for the comparison with the Python target (scripts/diff-python.sh). The data
# has a negative zero and a zero among the floats (in both orders), equal elements, and strings with U+FFFF and an
# astral character, whose maximum is the one that differs between the targets (Python compares code points, Java
# UTF-16 units). The mutations bring empty repetitions and repetitions of one element; the infinities and
# not-a-numbers are in x_rep_minmax_nonfinite.
meta:
  id: x_rep_minmax
  endian: le
  encoding: UTF-8
seq:
  - id: num_d
    type: u1
  - id: d
    type: f8
    repeat: expr
    repeat-expr: num_d
  - id: m
    type: f4be
    repeat: expr
    repeat-expr: 3
  - id: za
    type: f8
    repeat: expr
    repeat-expr: 2
  - id: zb
    type: f8
    repeat: expr
    repeat-expr: 2
  - id: num_w
    type: u1
  - id: w
    type: strz
    repeat: expr
    repeat-expr: num_w
  - id: lat
    type: strz
    encoding: ISO-8859-1
    repeat: expr
    repeat-expr: 3
instances:
  d_first:
    value: d.first
  d_last:
    value: d.last
  d_second:
    value: d[1]
  d_min:
    value: d.min
  d_max:
    value: d.max
  d_spread:
    value: d.max - d.min
  d_ordered:
    value: d.min < d.max
  m_first:
    value: m.first
  m_min:
    value: m.min
  m_max:
    value: m.max
  m_mixed:
    value: m.min * 2.0 + d.first
  m_whole:
    value: m.max.to_i
  za_min:
    value: za.min
  za_max:
    value: za.max
  zb_min:
    value: zb.min
  zb_max:
    value: zb.max
  w_first:
    value: w.first
  w_last:
    value: w.last
  w_min:
    value: w.min
  w_max:
    value: w.max
  lat_min:
    value: lat.min
  lat_max:
    value: lat.max
  lat_min_first:
    value: lat.min == lat.first
