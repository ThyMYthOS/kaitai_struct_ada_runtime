# error: `.length` of a value that is made from fields
meta:
  id: made_length_unbounded
  encoding: UTF-8
seq:
  - id: name
    type: strz
  - id: body
    size: ("id-" + name).length
