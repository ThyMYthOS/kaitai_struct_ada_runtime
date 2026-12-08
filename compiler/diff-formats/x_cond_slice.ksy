# the fields lo, mid, big and zero let the other branch of each condition be taken: each instance that reads sel
# is repeated with lo (_lo) and with big (_hi), and opt2 exists where opt does not
# a conditional expression between values that are not in the same place: two slices of the input, a slice and a
# literal, a slice and bytes that are made, a branch that does not exist where the other is chosen, nested conditions,
# a condition that reads a string, and uses of the result (length, comparisons, subscript, first, min, `+`)
meta:
  id: x_cond_slice
  encoding: UTF-8
seq:
  - id: sel
    type: u1
  - id: lo
    type: u1
  - id: mid
    type: u1
  - id: big
    type: u1
  - id: zero
    type: u1
  - id: name
    type: str
    size: 3
  - id: alt
    type: str
    size: 3
  - id: raw1
    size: 2
  - id: raw2
    size: 2
  - id: rest
    terminator: 0x7c
  - id: opt
    size: 2
    if: sel > 100
  - id: opt2
    size: 2
    if: big > 100

instances:
  s_slice:
    value: 'sel > 5 ? name : alt'
  s_swap:
    value: 'sel > 5 ? alt : name'
  s_lit:
    value: 'sel > 5 ? name : "none"'
  s_lit2:
    value: 'sel > 5 ? "none" : name'
  s_lit_len:
    value: '(sel > 5 ? name : "none").length'
  s_lit_eq:
    value: '(sel > 5 ? name : "none") == "none"'
  s_lit_ne:
    value: '(sel > 5 ? name : "none") != alt'
  s_lit_lt:
    value: '(sel > 5 ? name : "none") < "abc"'
  s_slice_eq:
    value: '(sel > 5 ? name : alt) == "abc"'
  s_slice_cmp:
    value: '(sel > 5 ? name : alt) < alt'
  s_plus:
    value: '(sel > 5 ? name : alt) + "!"'
  s_plus2:
    value: '"<" + (sel > 5 ? name : "none") + ">"'
  s_rev:
    value: '(sel > 5 ? name : "none").reverse'
  s_cond_str:
    value: 'name == "abc" ? alt : "other"'
  s_nested:
    value: 'sel > 5 ? (sel > 8 ? name : alt) : "zz"'
  s_nested2:
    value: 'sel > 5 ? name : (sel > 2 ? alt : "zz")'
  s_in_cond:
    value: '(sel > 5 ? name : "none") == "none" ? alt : name'
  b_slice:
    value: 'sel > 5 ? raw1 : raw2'
  b_swap:
    value: 'sel > 5 ? raw2 : raw1'
  b_lit:
    value: 'sel > 5 ? raw1 : [1, 2, 3]'
  b_lit2:
    value: 'sel > 5 ? [1, 2, 3] : raw1'
  b_len:
    value: '(sel > 5 ? raw1 : [1, 2, 3]).size'
  b_eq:
    value: '(sel > 5 ? raw1 : [1, 2, 3]) == [1, 2, 3]'
  b_eq_slice:
    value: '(sel > 5 ? raw1 : [1, 2]) == raw2'
  b_first:
    value: '(sel > 5 ? raw1 : [7, 8]).first'
  b_last:
    value: '(sel > 5 ? raw1 : [7, 8]).last'
  b_min:
    value: '(sel > 5 ? raw1 : [7, 8]).min'
  b_idx:
    value: '(sel > 5 ? raw1 : [7, 8])[1]'
  b_term:
    value: 'sel > 5 ? rest : [9]'
  b_term_eq:
    value: '(sel > 5 ? rest : [9]) == [9]'
  b_term_len:
    value: '(sel > 5 ? rest : [9]).size'
  b_term_first:
    value: '(sel > 5 ? rest : [9, 10]).first'
  g_opt:
    value: 'sel > 100 ? opt : raw1'
  g_opt_len:
    value: '(sel > 100 ? opt : raw1).size'
  g_if:
    value: 'sel > 5 ? raw1 : raw2'
    if: sel < 200
  g_div:
    value: 'sel > 0 ? (100 / sel).to_s : "zero"'
  s_slice_lo:
    value: 'lo > 5 ? name : alt'
  s_slice_hi:
    value: 'big > 5 ? name : alt'
  s_swap_lo:
    value: 'lo > 5 ? alt : name'
  s_swap_hi:
    value: 'big > 5 ? alt : name'
  s_lit_lo:
    value: 'lo > 5 ? name : "none"'
  s_lit_hi:
    value: 'big > 5 ? name : "none"'
  s_lit2_lo:
    value: 'lo > 5 ? "none" : name'
  s_lit2_hi:
    value: 'big > 5 ? "none" : name'
  s_lit_len_lo:
    value: '(lo > 5 ? name : "none").length'
  s_lit_len_hi:
    value: '(big > 5 ? name : "none").length'
  s_lit_eq_lo:
    value: '(lo > 5 ? name : "none") == "none"'
  s_lit_eq_hi:
    value: '(big > 5 ? name : "none") == "none"'
  s_lit_ne_lo:
    value: '(lo > 5 ? name : "none") != alt'
  s_lit_ne_hi:
    value: '(big > 5 ? name : "none") != alt'
  s_lit_lt_lo:
    value: '(lo > 5 ? name : "none") < "abc"'
  s_lit_lt_hi:
    value: '(big > 5 ? name : "none") < "abc"'
  s_slice_eq_lo:
    value: '(lo > 5 ? name : alt) == "abc"'
  s_slice_eq_hi:
    value: '(big > 5 ? name : alt) == "abc"'
  s_slice_cmp_lo:
    value: '(lo > 5 ? name : alt) < alt'
  s_slice_cmp_hi:
    value: '(big > 5 ? name : alt) < alt'
  s_plus_lo:
    value: '(lo > 5 ? name : alt) + "!"'
  s_plus_hi:
    value: '(big > 5 ? name : alt) + "!"'
  s_plus2_lo:
    value: '"<" + (lo > 5 ? name : "none") + ">"'
  s_plus2_hi:
    value: '"<" + (big > 5 ? name : "none") + ">"'
  s_rev_lo:
    value: '(lo > 5 ? name : "none").reverse'
  s_rev_hi:
    value: '(big > 5 ? name : "none").reverse'
  s_nested_lo:
    value: 'lo > 5 ? (lo > 8 ? name : alt) : "zz"'
  s_nested_hi:
    value: 'big > 5 ? (big > 8 ? name : alt) : "zz"'
  s_nested2_lo:
    value: 'lo > 5 ? name : (lo > 2 ? alt : "zz")'
  s_nested2_hi:
    value: 'big > 5 ? name : (big > 2 ? alt : "zz")'
  s_in_cond_lo:
    value: '(lo > 5 ? name : "none") == "none" ? alt : name'
  s_in_cond_hi:
    value: '(big > 5 ? name : "none") == "none" ? alt : name'
  b_slice_lo:
    value: 'lo > 5 ? raw1 : raw2'
  b_slice_hi:
    value: 'big > 5 ? raw1 : raw2'
  b_swap_lo:
    value: 'lo > 5 ? raw2 : raw1'
  b_swap_hi:
    value: 'big > 5 ? raw2 : raw1'
  b_lit_lo:
    value: 'lo > 5 ? raw1 : [1, 2, 3]'
  b_lit_hi:
    value: 'big > 5 ? raw1 : [1, 2, 3]'
  b_lit2_lo:
    value: 'lo > 5 ? [1, 2, 3] : raw1'
  b_lit2_hi:
    value: 'big > 5 ? [1, 2, 3] : raw1'
  b_len_lo:
    value: '(lo > 5 ? raw1 : [1, 2, 3]).size'
  b_len_hi:
    value: '(big > 5 ? raw1 : [1, 2, 3]).size'
  b_eq_lo:
    value: '(lo > 5 ? raw1 : [1, 2, 3]) == [1, 2, 3]'
  b_eq_hi:
    value: '(big > 5 ? raw1 : [1, 2, 3]) == [1, 2, 3]'
  b_eq_slice_lo:
    value: '(lo > 5 ? raw1 : [1, 2]) == raw2'
  b_eq_slice_hi:
    value: '(big > 5 ? raw1 : [1, 2]) == raw2'
  b_first_lo:
    value: '(lo > 5 ? raw1 : [7, 8]).first'
  b_first_hi:
    value: '(big > 5 ? raw1 : [7, 8]).first'
  b_last_lo:
    value: '(lo > 5 ? raw1 : [7, 8]).last'
  b_last_hi:
    value: '(big > 5 ? raw1 : [7, 8]).last'
  b_min_lo:
    value: '(lo > 5 ? raw1 : [7, 8]).min'
  b_min_hi:
    value: '(big > 5 ? raw1 : [7, 8]).min'
  b_idx_lo:
    value: '(lo > 5 ? raw1 : [7, 8])[1]'
  b_idx_hi:
    value: '(big > 5 ? raw1 : [7, 8])[1]'
  b_term_lo:
    value: 'lo > 5 ? rest : [9]'
  b_term_hi:
    value: 'big > 5 ? rest : [9]'
  b_term_eq_lo:
    value: '(lo > 5 ? rest : [9]) == [9]'
  b_term_eq_hi:
    value: '(big > 5 ? rest : [9]) == [9]'
  b_term_len_lo:
    value: '(lo > 5 ? rest : [9]).size'
  b_term_len_hi:
    value: '(big > 5 ? rest : [9]).size'
  b_term_first_lo:
    value: '(lo > 5 ? rest : [9, 10]).first'
  b_term_first_hi:
    value: '(big > 5 ? rest : [9, 10]).first'
  g_opt_lo:
    value: 'lo > 100 ? opt : raw1'
  g_opt_hi:
    value: 'big > 100 ? opt2 : raw1'
  g_opt_len_lo:
    value: '(lo > 100 ? opt : raw1).size'
  g_opt_len_hi:
    value: '(big > 100 ? opt2 : raw1).size'
  g_opt2_hi:
    value: 'big > 100 ? raw1 : opt2'
  g_if_lo:
    value: 'lo > 5 ? raw1 : raw2'
    if: lo < 200
  g_if_hi:
    value: 'big > 5 ? raw1 : raw2'
    if: big < 200
  g_div_lo:
    value: 'lo > 0 ? (100 / lo).to_s : "zero"'
  g_div_hi:
    value: 'big > 0 ? (100 / big).to_s : "zero"'
  s_nested2_mid:
    value: 'lo > 5 ? name : (mid > 2 ? alt : "zz")'
  s_cond_str_alt:
    value: 'alt == "abc" ? name : "other"'
  g_div_zero:
    value: 'zero > 0 ? (100 / zero).to_s : "zero"'
  s_lit_lt2:
    value: '(sel > 5 ? name : "none") < "abd"'
  s_lit_lt2_lo:
    value: '(lo > 5 ? name : "none") < "zzz"'
