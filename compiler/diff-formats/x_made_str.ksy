# strings made from strings: concatenation with literals and between fields, empty parts, nesting, `reverse` of ASCII,
# of text with characters of 2 to 4 bytes and of a string that is not valid UTF-8, an f-string with strings, a
# conditional string, a string of unbounded size
meta:
  id: x_made_str
  encoding: UTF-8
seq:
  - id: flag
    type: u1
  - id: a
    type: str
    size: 3
  - id: b
    type: str
    size: 2
  - id: empty
    type: str
    size: 0
  - id: z
    type: strz
instances:
  cat1:
    value: '"<" + a + ">"'
  cat2:
    value: a + b
  cat_empty:
    value: a + empty
  cat_lit_empty:
    value: '"" + empty + ""'
  nested:
    value: (a + b) + (b + a)
  deep:
    value: ((a + "1") + ("2" + b)) + (("3" + a) + (b + "4"))
  rev_a:
    value: a.reverse
  rev_cat:
    value: (a + b).reverse
  rev_rev:
    value: a.reverse.reverse
  cat_rev:
    value: '"x" + a.reverse + "y"'
  rev_empty:
    value: empty.reverse
  fs:
    value: f"<{a}|{flag}|{b}>"
  fs_only:
    value: f"{a}"
  pick:
    value: 'flag == 1 ? "yes" + a : "no" + b'
  pick_made:
    value: 'flag > 100 ? a.reverse : (a + b)'
  by_flag:
    value: a + b
    if: flag > 3
  zcat:
    value: '"z=" + z'
  zrev:
    value: z.reverse
  zcat_a:
    value: z + a
  len_cat:
    value: (a + b + "-").length
  len_rev:
    value: a.reverse.length
  size_pick:
    value: '(flag == 1 ? "yes" + a : "no" + b).length'
  lt:
    value: a + b < b + a
  eq_cat:
    value: cat1 == "<abc>"
  ne_field:
    value: cat_empty != a
  eq_field:
    value: cat_empty == a
  ge_lit:
    value: rev_a >= "b"
  gt_cat:
    value: cat2 > cat1
  le_cat:
    value: cat2 <= cat1
