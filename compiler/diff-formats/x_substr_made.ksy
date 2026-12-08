# `substring` of strings that are made: the parts of a concatenation, an integer as text, a reversed string, an
# f-string, a conditional string, a literal with offsets that are fields, in ASCII, UTF-8 and ISO-8859-1; the result
# in turn as an operand of `+`, `reverse`, `to_i`, a comparison, a conditional expression and of another `substring`;
# a made value whose size has no bound, and bounds that are fields, expressions and negative
meta:
  id: x_substr_made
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
  - id: n
    type: u2le
  - id: name
    type: str
    size: 3
    encoding: ISO-8859-1
  - id: tag
    type: str
    size: 2
    encoding: ISO-8859-1
  - id: u
    type: str
    size: 6
  - id: latin
    type: str
    size: 3
    encoding: ISO-8859-1
  - id: z
    type: strz
    encoding: ISO-8859-1
instances:
  m_cat:
    value: (name + "-" + tag).substring(1, 4)
  m_cat_ab:
    value: (name + tag).substring(a, b)
  m_cat_neg:
    value: (name + tag).substring(neg, 100)
  m_cat_after:
    value: (name + tag).substring(4, 1)
  m_cat_all:
    value: (name + tag).substring(0, 5)
  m_cat_beyond:
    value: (name + tag).substring(3, 100)
  m_cat_empty:
    value: (name + tag).substring(2, 2)
  m_to_s:
    value: n.to_s.substring(1, 3)
  m_to_s_neg:
    value: n.to_s.substring(-2, 10)
  m_to_s_ab:
    value: n.to_s.substring(a, b)
  m_neg_n:
    value: (n - 40000).to_s.substring(1, 4)
  m_rev:
    value: name.reverse.substring(1, 3)
  m_sub_rev:
    value: (name + tag).substring(1, 4).reverse
  m_rev_ab:
    value: (name + tag).reverse.substring(a, b)
  m_lit:
    value: '"0123456789".substring(a, b)'
  m_lit_neg:
    value: '"0123456789".substring(neg, b)'
  m_lit_exp:
    value: '"0123456789".substring(n % 5, n % 5 + 3)'
  m_lit_inst:
    value: '"0123456789".substring(from_inst, to_inst)'
  from_inst:
    value: a % 4
  to_inst:
    value: from_inst + b % 5
  m_lit_len:
    value: '"0123456789".substring(a, b).length'
  m_lit_eq:
    value: '"0123456789".substring(a, b) == "345"'
  m_lit_lt:
    value: '"0123456789".substring(a, b) < "5"'
  m_lit_to_i:
    value: '"0123456789".substring(a, b).to_i'
    if: a < b and b <= 10
  m_lit_to_i_u:
    value: '("1" + name.substring(0, 0) + "23456").substring(a, b).to_i'
    if: a < b and b <= 6
  m_cond:
    value: '(sel > 5 ? name + tag : "none").substring(1, 3)'
  m_cond2:
    value: '(lo > 5 ? name + tag : "none").substring(a, b)'
  m_sub_cond:
    value: 'sel > 5 ? (name + tag).substring(0, 2) : "none"'
  m_sub_cond2:
    value: 'lo > 5 ? (name + tag).substring(a, b) : (tag + name).substring(0, 1)'
  m_nested:
    value: (name + tag).substring(1, 5).substring(1, 3)
  m_nested_ab:
    value: (name + tag).substring(a, 5).substring(0, b)
  m_nested_made:
    value: ((name + tag).substring(0, 4) + "!").substring(2, 6)
  m_nested_neg:
    value: (name + tag).substring(-4, 100).substring(-2, 3)
  m_len:
    value: (name + tag).substring(a, b).length
  m_len_nested:
    value: (name + tag).substring(1, 5).substring(1, 3).length
  m_eq:
    value: (name + tag).substring(0, 3) == "abc"
  m_eq_name:
    value: (name + tag).substring(0, 3) == name
  m_ne:
    value: (name + tag).substring(a, b) != "ab"
  m_lt:
    value: (name + tag).substring(a, b) < "b"
  m_ge:
    value: (name + tag).substring(a, b) >= "b"
  m_cmp_made:
    value: (name + tag).substring(a, b) < (tag + name).substring(0, 2)
  m_plus:
    value: (name + tag).substring(0, 2) + (tag + name).substring(1, 3)
  m_plus_lit:
    value: '"[" + (name + tag).substring(a, b) + "]"'
  m_fstr_sub:
    value: f"{(name + tag).substring(a, b)}|{name.substring(a, b)}"
  m_rev_sub:
    value: (name + tag).substring(a, b).reverse
  m_to_i:
    value: ("1" + n.to_s).substring(0, 3).to_i
  m_to_i_ab:
    value: n.to_s.substring(a, b).to_i
    if: a < b and b <= 3 and a >= 0 and n >= 100 and n <= 999
  m_utf8:
    value: (u + "é").substring(1, 4)
  m_utf8_ab:
    value: (u + "é").substring(a, b)
  m_utf8_neg:
    value: (u + "é").substring(-3, 100)
  m_utf8_len:
    value: (u + "é").substring(a, b).length
  m_utf8_rev:
    value: (u + "x").substring(a, b).reverse
  m_utf8_eq:
    value: (u + "é").substring(1, 3) == "é€"
  m_utf8_plus:
    value: '"ö" + (u + "é").substring(2, 5)'
  m_utf8_nested:
    value: (u + u).substring(1, 8).substring(2, 4)
  m_utf8_lit:
    value: '("ä€" + u).substring(a, b)'
  m_iso:
    value: (latin + "x").substring(1, 3)
  m_iso_ab:
    value: (latin + "x").substring(a, b)
  m_iso_rev:
    value: (latin + "x").substring(a, b).reverse
  m_guard:
    value: (name + (100 / d).to_s).substring(0, 4)
  m_guard_off:
    value: (name + tag).substring(0, 100 / d)
  m_if:
    value: (name + tag).substring(0, 2)
    if: sel < 200
  fa:
    value: a % 9 - 2
  fb:
    value: b % 9 - 2
  m_fa_fb:
    value: (name + tag).substring(fa, fb)
  m_fa_fb_len:
    value: (name + tag).substring(fa, fb).length
  m_fa_fb_rev:
    value: (name + tag).substring(fa, fb).reverse
  m_to_s_fa_fb:
    value: n.to_s.substring(fa, fb)
  m_u_fa_fb:
    value: (u + "é").substring(fa, fb)
  m_if_lo:
    value: (name + tag).substring(a, b)
    if: lo > 5
  m_z:
    value: (z + name).substring(a, b)
  m_z_neg:
    value: (name + z).substring(-3, 100)
  m_z_rev:
    value: z.reverse.substring(1, 3)
  m_zz:
    value: z.substring(1, 3) + name
