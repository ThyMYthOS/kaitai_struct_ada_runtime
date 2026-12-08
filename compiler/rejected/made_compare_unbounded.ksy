# error: comparison of a value that is made from fields
meta:
  id: made_compare_unbounded
  encoding: UTF-8
seq:
  - id: name
    type: strz
  - id: count
    type: u1
    if: name.reverse == "cba"
