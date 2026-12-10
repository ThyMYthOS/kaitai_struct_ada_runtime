meta:
  id: x_set_size
  endian: le
seq:
  - id: len_data
    type: u1
  - id: data
    type: str
    size: len_data
    encoding: ASCII
  - id: len_text
    type: u2
  - id: text
    size: len_text - 1
  - id: has
    type: u1
  - id: len_tail
    type: u1
  - id: tail
    size: len_tail
    if: has != 0
  - id: last
    type: u1
