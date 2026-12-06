# Strings in UTF-32: the check of the bytes (a multiple of four, no surrogate, nothing above U+10FFFF), the terminator
# of four bytes, lengths (a character beyond the first plane counts once) and comparisons with literals
meta:
  id: x_utf32
  endian: le
seq:
  - id: len_a
    type: u1
  - id: a
    type: str
    size: len_a
    encoding: UTF-32LE
  - id: b
    type: str
    size: 8
    encoding: UTF-32BE
  - id: d
    type: strz
    encoding: UTF-32LE
  - id: c
    type: str
    size-eos: true
    encoding: UTF-32LE
instances:
  a_len:
    value: a.length
  b_len:
    value: b.length
  c_len:
    value: c.length
  d_len:
    value: d.length
  a_is_euro:
    value: a == "A€"
  a_is_empty:
    value: a == ""
  b_is_e_euro:
    value: b == "é€"
  b_is_not_a:
    value: b != "A€"
  d_is_hi:
    value: d == "hi"
  c_is_x:
    value: c == "x"
