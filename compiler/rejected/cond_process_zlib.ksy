# error: `process: zlib` of the field `packed` in a conditional expression
meta:
  id: cond_process_zlib
seq:
  - id: flag
    type: u1
  - id: plain
    size: 3
  - id: packed
    size: 3
    process: zlib
instances:
  pick:
    value: 'flag == 1 ? plain : packed'
