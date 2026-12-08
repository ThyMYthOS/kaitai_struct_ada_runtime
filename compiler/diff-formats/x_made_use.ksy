# a made value that Parse itself needs: as a size, in `if`, in `valid`, as the count of `repeat-expr`, in a
# comparison of a field (the selector of a `switch-on` is in x_made_switch); the value of an instance that a later field uses
meta:
  id: x_made_use
  encoding: UTF-8
seq:
  - id: n
    type: u1
  - id: tag
    type: str
    size: 2
  - id: body
    size: (tag + "x").length + n % 3
  - id: opt
    type: u1
    if: (tag + "!") == "ab!"
  - id: checked
    type: u1
    valid:
      expr: _ == n.to_s.length
  - id: items
    type: u1
    repeat: expr
    repeat-expr: n.to_s.length
  - id: kind
    type: u1
  - id: tail
    size: 2
    if: tag.reverse == "ba"
instances:
  label:
    value: n.to_s + tag
  label_len:
    value: label.length
  after:
    value: 'label == "7ab" ? 1 : 2'
