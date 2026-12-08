# made values in nested types and in repeated types: a value that reads the parent, one under `if`, in every
# element of a repetition, in a type that is the value of `size`
meta:
  id: x_made_nested
  encoding: UTF-8
seq:
  - id: ident
    type: u2le
  - id: name
    type: str
    size: 2
  - id: one
    type: item
  - id: items
    type: item
    repeat: expr
    repeat-expr: 3
  - id: boxed
    type: item
    size: 4
types:
  item:
    seq:
      - id: v
        type: s1
      - id: s
        type: str
        size: 1
    instances:
      text:
        value: v.to_s + s
      with_parent:
        value: '"#" + _parent.ident.to_s + "/" + s'
      only_neg:
        value: v.to_s + "!"
        if: v < 0
      rev:
        value: (s + v.to_s).reverse
      flagged:
        value: text == "1a"
