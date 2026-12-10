# Members named like the parameters and variables of the operations that write (`w`, `target`, `back`, `sub`,
# `outcome`, `position`, `number`, `inst_result`, ...) and of the names that the generated code uses for itself (`write`,
# `valid`, `next`, `buffer`, `this`): parse instances, some of them repeated, a kept one that the seq
# uses as a size, in the type and in a nested type that lies in the stream of its parent. The calls of their procedures
# in `Write` are qualified by the package where a variable of `Write` has the name
meta:
  id: x_inst_names
  endian: le
seq:
  - id: head
    type: u1
  - id: kid
    type: kid
  - id: rest
    size: element_size
  - id: kids
    type: kid
    repeat: expr
    repeat-expr: 2
instances:
  element_size:
    pos: 1
    type: u1
  element:
    pos: 2
    type: cell
    repeat: expr
    repeat-expr: 2
  w:
    pos: 0
    type: u1
  target:
    pos: 1
    type: u1
  back:
    pos: 2
    type: u1
  sub:
    pos: 3
    type: u1
  sub_2:
    pos: 4
    type: u1
  outcome:
    pos: 5
    type: u1
  position:
    pos: 0
    type: u1
  number:
    pos: 1
    type: u1
  inst_result:
    pos: 2
    type: u1
  read_at:
    pos: 3
    type: u1
  write_at:
    pos: 4
    type: u1
  cut:
    pos: 5
    type: u1
  cut_tmp:
    pos: 0
    type: u1
  cut_start:
    pos: 1
    type: u1
  depth:
    pos: 2
    type: u1
  this:
    pos: 3
    type: u1
  buffer:
    pos: 4
    type: u1
  s:
    pos: 5
    type: u1
  order:
    pos: 0
    type: u1
  l:
    pos: 1
    type: u1
  result:
    pos: 2
    type: u1
  value:
    pos: 3
    type: u1
  write:
    pos: 2
    type: cell
    repeat: expr
    repeat-expr: 2
  valid:
    pos: 3
    type: cell
    repeat: expr
    repeat-expr: 2
  next:
    pos: 1
    type: cell
    repeat: expr
    repeat-expr: 2
types:
  kid:
    seq:
      - id: ofs
        type: u1
    instances:
      position:
        pos: ofs
        type: u1
      element:
        pos: ofs
        type: cell
        repeat: expr
        repeat-expr: 2
      target:
        pos: ofs
        type: u2
      w:
        pos: 0
        type: cell
      back:
        pos: 1
        size: 2
      outcome:
        pos: 2
        type: u1
  cell:
    seq:
      - id: x
        type: u1
