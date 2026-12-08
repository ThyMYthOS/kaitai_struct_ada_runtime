# error: a conditional expression between a string in UTF-8
meta:
  id: cond_strings_encodings
seq:
  - id: flag
    type: u1
  - id: name
    type: str
    size: 3
    encoding: UTF-8
  - id: other
    type: str
    size: 4
    encoding: UTF-16LE
instances:
  pick:
    value: 'flag == 1 ? name : other'
