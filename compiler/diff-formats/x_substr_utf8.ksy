# `substring` of strings in UTF-8, whose characters have one to four bytes: every pair of bounds between 0 and 6
# (the string has five characters), negative bounds, bounds from fields and expressions beyond the end, a string that
# ends at a zero byte, an empty string, a string of three-byte characters, and uses of the result (length,
# comparisons, `+`, `reverse`, `to_i`, a conditional expression, nesting, a literal with characters beyond ASCII)
meta:
  id: x_substr_utf8
  encoding: UTF-8
seq:
  - id: a
    type: u1
  - id: b
    type: u1
  - id: neg
    type: s1
  - id: sel
    type: u1
  - id: lo
    type: u1
  - id: d
    type: u1
  - id: u
    type: str
    size: 11
  - id: w
    type: str
    size: 9
  - id: n
    type: str
    size: 4
  - id: e
    type: str
    size: 0
  - id: z
    type: strz
instances:
  u_0_0:
    value: 'u.substring(0, 0)'
  u_0_1:
    value: 'u.substring(0, 1)'
  u_0_2:
    value: 'u.substring(0, 2)'
  u_0_3:
    value: 'u.substring(0, 3)'
  u_0_4:
    value: 'u.substring(0, 4)'
  u_0_5:
    value: 'u.substring(0, 5)'
  u_0_6:
    value: 'u.substring(0, 6)'
  u_1_1:
    value: 'u.substring(1, 1)'
  u_1_2:
    value: 'u.substring(1, 2)'
  u_1_3:
    value: 'u.substring(1, 3)'
  u_1_4:
    value: 'u.substring(1, 4)'
  u_1_5:
    value: 'u.substring(1, 5)'
  u_1_6:
    value: 'u.substring(1, 6)'
  u_2_2:
    value: 'u.substring(2, 2)'
  u_2_3:
    value: 'u.substring(2, 3)'
  u_2_4:
    value: 'u.substring(2, 4)'
  u_2_5:
    value: 'u.substring(2, 5)'
  u_2_6:
    value: 'u.substring(2, 6)'
  u_3_3:
    value: 'u.substring(3, 3)'
  u_3_4:
    value: 'u.substring(3, 4)'
  u_3_5:
    value: 'u.substring(3, 5)'
  u_3_6:
    value: 'u.substring(3, 6)'
  u_4_4:
    value: 'u.substring(4, 4)'
  u_4_5:
    value: 'u.substring(4, 5)'
  u_4_6:
    value: 'u.substring(4, 6)'
  u_5_5:
    value: 'u.substring(5, 5)'
  u_5_6:
    value: 'u.substring(5, 6)'
  u_6_6:
    value: 'u.substring(6, 6)'
  u_2_1:
    value: 'u.substring(2, 1)'
  u_5_0:
    value: 'u.substring(5, 0)'
  u_6_2:
    value: 'u.substring(6, 2)'
  u_m1_5:
    value: 'u.substring(-1, 5)'
  u_m2_m1:
    value: 'u.substring(-2, -1)'
  u_m9_3:
    value: 'u.substring(-9, 3)'
  u_m3_100:
    value: 'u.substring(-3, 100)'
  u_m5_m5:
    value: 'u.substring(-5, -5)'
  u_m6_6:
    value: 'u.substring(-6, 6)'
  u_m100_m1:
    value: 'u.substring(-100, -1)'
  fa:
    value: 'a % 9 - 2'
  fb:
    value: 'b % 9 - 2'
  u_fa_fb:
    value: 'u.substring(fa, fb)'
  w_fa_fb:
    value: 'w.substring(fa, fb)'
  z_fa_fb:
    value: 'z.substring(fa, fb)'
  u_fa_fb_len:
    value: 'u.substring(fa, fb).length'
  u_fa_fb_rev:
    value: 'u.substring(fa, fb).reverse'
  u_fa_fb_eq:
    value: 'u.substring(fa, fb) == "é"'
  a_made_fa_fb:
    value: '("<" + u + ">").substring(fa, fb)'
  a_made_fa_fb_rev:
    value: '("<" + u).reverse.substring(fa, fb)'
  a_made_len:
    value: '("<" + u + ">").substring(fa, fb).length'
  u_a_b:
    value: 'u.substring(a, b)'
  u_a_end:
    value: 'u.substring(a, 100)'
  u_0_b:
    value: 'u.substring(0, b)'
  u_neg_b:
    value: 'u.substring(neg, b)'
  u_neg_a:
    value: 'u.substring(neg, a)'
  u_exp:
    value: 'u.substring(a % 6, a % 6 + b % 3)'
  u_len:
    value: 'u.substring(a, b).length'
  u_len2:
    value: 'u.substring(1, 4).length'
  u_eq:
    value: 'u.substring(1, 3) == "é€"'
  u_ne:
    value: 'u.substring(a, b) != "é"'
  u_lt:
    value: 'u.substring(a, b) < "é"'
  u_ge:
    value: 'u.substring(1, 2) >= "é"'
  u_plus:
    value: '"<" + u.substring(a, b) + ">"'
  u_rev:
    value: 'u.substring(a, b).reverse'
  u_rev_all:
    value: 'u.substring(0, 5).reverse'
  u_nested:
    value: 'u.substring(1, 5).substring(1, 3)'
  u_nested_ab:
    value: 'u.substring(a, 5).substring(0, b)'
  u_nested_neg:
    value: 'u.substring(-4, 100).substring(-2, 3)'
  w_a_b:
    value: 'w.substring(a, b)'
  w_1_2:
    value: 'w.substring(1, 2)'
  w_len:
    value: 'w.substring(a, b).length'
  w_rev:
    value: 'w.substring(0, 3).reverse'
  w_eq:
    value: 'w.substring(1, 3) == "本語"'
  z_a_b:
    value: 'z.substring(a, b)'
  z_neg:
    value: 'z.substring(-2, 100)'
  z_len:
    value: 'z.substring(a, b).length'
  e_a_b:
    value: 'e.substring(a, b)'
  to_i_lit:
    value: '"0123456789".substring(a, b).to_i'
    if: a < b and b <= 10
  to_i_lit_const:
    value: '"0123456789".substring(2, 5).to_i'
  to_i_u:
    value: '("12" + u.substring(1, 2)).substring(0, 2).to_i'
  cond_sub:
    value: 'sel > 5 ? u.substring(0, 2) : w.substring(0, 1)'
  cond_sub_lit:
    value: 'sel > 5 ? u.substring(a, b) : "none"'
  cond_sub_lit2:
    value: 'lo > 5 ? u.substring(a, b) : "none"'
  cond_of_sub:
    value: '(sel > 5 ? u : w).substring(1, 3)'
  cond_of_sub2:
    value: '(lo > 5 ? u : w).substring(1, 3)'
  cond_of_lit:
    value: '(lo > 5 ? u : "ä€ö").substring(1, 3)'
  cond_len:
    value: '(sel > 5 ? u.substring(0, 2) : "none").length'
  sub_in_cond:
    value: 'u.substring(0, 1) == "a" ? w : u'
  guard_div:
    value: 'u.substring(0, 100 / d)'
  guard_if:
    value: 'u.substring(1, 3)'
    if: sel < 200
  lit_u:
    value: '"aé€z".substring(a, b)'
  lit_u_len:
    value: '"aé€z".substring(a, b).length'
  lit_u_const:
    value: '"aé€z".substring(1, 3)'
  lit_u_neg:
    value: '"aé€z".substring(-3, -1)'
  lit_u_rev:
    value: '"aé€z".substring(1, 4).reverse'
