meta:
  id: x_inst_param_back
  endian: le
doc: |
  Parse instances whose type has a parameter of the type that has the instance (`_root` as an argument). The type of
  the instance reaches the type that has it only through the parameter, which holds nothing that `Write` of the
  instance writes, so the instances are written from the bytes of the input as any other: one of a type with a `seq`,
  with an instance of its own that lies elsewhere, one with `if`, a repeated one, and one that reads nothing where its
  position is beyond the data. `back` uses a field of the parameter in a value instance and in the position of its
  own instance.
seq:
  - id: a
    type: u1
  - id: n
    type: u1
  - id: tail
    type: u1
    repeat: eos
instances:
  first:
    pos: 2
    type: back(_root)
  second:
    pos: n
    type: back(_root)
    if: n > 1
  rows:
    pos: 3
    type: back(_root)
    repeat: expr
    repeat-expr: 2
  beyond:
    pos: n + 20
    type: empty(_root)
types:
  back:
    params:
      - id: top
        type: x_inst_param_back
    seq:
      - id: x
        type: u1
    instances:
      same:
        value: top.a == x
      near:
        pos: top.a
        type: u1
  empty:
    params:
      - id: top
        type: x_inst_param_back
    instances:
      is_a:
        value: top.a == 3
