# `to_s` of integers of every size, the extremes of each type and negative numbers, joined with strings, in an
# f-string, as a number again, its length; an integer computed from fields
meta:
  id: x_made_int
  encoding: UTF-8
seq:
  - id: a
    type: u1
  - id: b
    type: s1
  - id: c
    type: u2le
  - id: d
    type: s2be
  - id: e
    type: u4le
  - id: f
    type: s4be
  - id: g
    type: s8le
  - id: h
    type: s8be
instances:
  a_s:
    value: a.to_s
  b_s:
    value: b.to_s
  c_s:
    value: c.to_s
  d_s:
    value: d.to_s
  e_s:
    value: e.to_s
  f_s:
    value: f.to_s
  g_s:
    value: g.to_s
  h_s:
    value: h.to_s
  neg_a:
    value: (-a).to_s
  sum_s:
    value: (a + b).to_s
  mul_s:
    value: (c * d).to_s
  big_s:
    value: (e * 1000).to_s
  pair:
    value: a.to_s + "/" + b.to_s
  triple:
    value: c.to_s + ":" + d.to_s + ":" + e.to_s
  all_s:
    value: a.to_s + b.to_s + c.to_s + d.to_s + e.to_s + f.to_s + g.to_s + h.to_s
  fs:
    value: f"a={a} b={b} c={c} d={d}"
  fs_wide:
    value: f"{g}|{h}"
  back:
    value: b.to_s.to_i
  back16:
    value: a.to_s.to_i(16)
  digits:
    value: g.to_s.length
  digits_sum:
    value: a.to_s.length + b.to_s.length
  lit:
    value: 42.to_s
  lit_sum:
    value: (40 + 2).to_s + "x"
