meta:
  id: x_enum_one_label
doc: |
  Enumerations with one label: a negative number, zero and a positive one. The functions between the label and its
  number have one branch and nothing to choose from.
seq:
  - id: neg
    type: s1
    enum: below
  - id: zero
    type: u1
    enum: nothing
  - id: pos
    type: u1
    enum: above
enums:
  below:
    -2: minus_two
  nothing:
    0: none
  above:
    7: seven
