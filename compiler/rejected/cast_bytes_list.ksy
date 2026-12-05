# error: cast to `bytes` of a list whose elements are not literal bytes
meta:
  id: cast_bytes_list
seq:
  - id: one
    type: u1
  - id: two
    type: u1
instances:
  calc_bytes:
    value: '[one, two].as<bytes>'
