# `substring` of strings that are slices of the input, in encodings of one byte per character: bounds that are
# literals, fields, instances and expressions, negative ones, beyond the end, from after to, empty and unbounded
# strings, a string of an encoding other than ASCII with bytes above 127, and uses of the result (length,
# comparisons in every relation, `+`, an f-string, `reverse`, `to_i`, `[i]` of bytes made of it, a conditional
# expression, the choice of a branch that is not defined)
meta:
  id: x_substr_slice
seq:
  - id: a
    type: u1
  - id: b
    type: u1
  - id: neg
    type: s1
  - id: big
    type: u1
  - id: sel
    type: u1
  - id: lo
    type: u1
  - id: d
    type: u1
  - id: name
    type: str
    size: 6
    encoding: ISO-8859-1
  - id: latin
    type: str
    size: 4
    encoding: ISO-8859-1
  - id: dos
    type: str
    size: 4
    encoding: IBM437
  - id: num
    type: str
    size: 5
    encoding: ASCII
  - id: empty
    type: str
    size: 0
    encoding: ASCII
  - id: z
    type: strz
    encoding: ISO-8859-1
  - id: opt
    type: str
    size: 3
    encoding: ISO-8859-1
    if: sel > 5
  - id: opt2
    type: str
    size: 3
    encoding: ISO-8859-1
    if: lo > 5
  - id: tail
    type: str
    size-eos: true
    encoding: ISO-8859-1
instances:
  s_0_3:
    value: name.substring(0, 3)
  s_2_6:
    value: name.substring(2, 6)
  s_3_3:
    value: name.substring(3, 3)
  s_all:
    value: name.substring(0, 6)
  s_beyond:
    value: name.substring(2, 100)
  s_after:
    value: name.substring(4, 2)
  s_neg_lit:
    value: name.substring(-2, 6)
  s_neg_both:
    value: name.substring(-4, -1)
  s_neg_far:
    value: name.substring(-100, 3)
  fa:
    value: a % 9 - 2
  fb:
    value: b % 9 - 2
  s_fa_fb:
    value: name.substring(fa, fb)
  s_fa_fb_len:
    value: name.substring(fa, fb).length
  s_fa_fb_eq:
    value: name.substring(fa, fb) == "bc"
  s_fa_fb_dos:
    value: dos.substring(fa, fb)
  s_fa_fb_z:
    value: z.substring(fa, fb)
  s_a_b:
    value: name.substring(a, b)
  s_neg_field:
    value: name.substring(neg, 6)
  s_big:
    value: name.substring(0, big)
  s_expr:
    value: name.substring(a + 1, b * 2 - 1)
  s_inst:
    value: name.substring(s_from, s_to)
  s_from:
    value: a % 3
  s_to:
    value: s_from + 2
  s_latin:
    value: latin.substring(1, 3)
  s_dos:
    value: dos.substring(a, b)
  s_empty:
    value: empty.substring(0, 5)
  s_z:
    value: z.substring(a, b)
  s_z_neg:
    value: z.substring(-3, big)
  s_tail:
    value: tail.substring(1, b)
  s_nested:
    value: name.substring(1, 5).substring(1, 3)
  s_nested_ab:
    value: name.substring(a, big).substring(0, b)
  s_nested_neg:
    value: name.substring(-5, -1).substring(-2, 3)
  len_a_b:
    value: name.substring(a, b).length
  len_z:
    value: z.substring(a, b).length
  len_nested:
    value: name.substring(1, 5).substring(1, 3).length
  eq_lit:
    value: name.substring(0, 3) == "abc"
  ne_lit:
    value: name.substring(a, b) != "bc"
  lt_lit:
    value: name.substring(a, b) < "c"
  le_lit:
    value: name.substring(0, 2) <= "ab"
  gt_lit:
    value: name.substring(2, 4) > "cc"
  ge_lit:
    value: name.substring(a, b) >= "b"
  eq_field:
    value: name.substring(0, 3) == same_name
  same_name:
    value: name.substring(0, 3)
  lt_other:
    value: name.substring(a, b) < z.substring(0, 2)
  eq_empty:
    value: name.substring(3, 3) == ""
  to_i_lit:
    value: '"0123456789".substring(a, b).to_i'
    if: a < b and b <= 10
  to_i_lit_16:
    value: '"0123456789abcdef".substring(a, b).to_i(16)'
    if: a < b and b <= 16
  to_i_num:
    value: num.substring(1, 4).to_i
    if: num == "12345"
  to_i_num_ab:
    value: num.substring(a, b).to_i
    if: num == "12345" and a < b and b <= 5
  rev_sub:
    value: name.substring(1, 4).reverse
  sub_rev:
    value: name.reverse.substring(1, 4)
  plus_l:
    value: name.substring(0, 2) + "-"
  plus_r:
    value: '"<" + name.substring(a, b) + ">"'
  plus_two:
    value: name.substring(0, 2) + name.substring(4, 6)
  plus_z:
    value: z.substring(0, 2) + name.substring(a, b)
  fstr:
    value: f"[{name.substring(0, 2)}|{latin.substring(a, b)}|{a}]"
  cond_sub:
    value: 'sel > 5 ? name.substring(0, 2) : latin.substring(0, 2)'
  cond_sub_lit:
    value: 'sel > 5 ? name.substring(a, b) : "none"'
  cond_of_sub:
    value: '(sel > 5 ? name : latin).substring(1, 3)'
  cond_of_sub_lit:
    value: '(sel > 5 ? name : "literal").substring(a, 4)'
  cond_len:
    value: '(sel > 5 ? name.substring(0, 2) : "none").length'
  cond_eq:
    value: '(sel > 5 ? name.substring(0, 2) : "none") == "ab"'
  opt_sub:
    value: opt.substring(a - 3, 3)
    if: sel > 5
  opt_sub_len:
    value: opt.substring(1, 3).length
    if: sel > 5
  opt2_sub:
    value: opt2.substring(a - 3, 3)
    if: lo > 5
  opt_cond:
    value: 'lo > 5 ? opt2.substring(0, 2) : opt.substring(1, 3)'
  lo_cond:
    value: 'lo > 5 ? name.substring(0, 2) : latin.substring(0, 2)'
  lo_cond_lit:
    value: 'lo > 5 ? name.substring(a, b) : "none"'
  lo_cond_eq:
    value: '(lo > 5 ? name.substring(0, 2) : "none") == "ab"'
  guard_div:
    value: name.substring(0, 100 / d)
  guard_div_lt:
    value: name.substring(0, 100 / d) == "ab"
  guard_if:
    value: name.substring(0, 3)
    if: a < 200
  lit_pos:
    value: '"0123456789".substring(a, b)'
  lit_const:
    value: '"0123456789".substring(2, 7)'
  lit_eq:
    value: '"0123456789".substring(a, b) == "34"'
  lit_neg:
    value: '"0123456789".substring(-3, 100)'
  lit_utf8:
    value: '"aé€z".substring(1, 4)'
  lit_utf8_pos:
    value: '"aé€z".substring(a, b)'
  rev_lit_sub:
    value: '"0123456789".substring(2, 7).reverse'
  from_eq:
    value: tail.substring(a, b) == tail.substring(a, b)
