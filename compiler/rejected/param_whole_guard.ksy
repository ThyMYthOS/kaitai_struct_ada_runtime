# error: is a value that may not exist
meta:
  id: param_whole_guard
  endian: le
seq:
  - id: flag
    type: u1
  - id: maybe
    type: block
    if: flag != 0
  - id: use
    type: wants(maybe)
types:
  block:
    seq:
      - id: tag
        type: u1
  wants:
    params:
      - id: b
        type: block
    instances:
      copy:
        value: b
