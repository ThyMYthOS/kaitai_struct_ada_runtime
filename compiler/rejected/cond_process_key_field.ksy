# error: with a key that is a field of bytes or an empty array, in a conditional expression
meta:
  id: cond_process_key_field
seq:
  - id: flag
    type: u1
  - id: key
    size: 2
  - id: plain
    size: 3
  - id: packed
    size: 3
    process: xor(key)
instances:
  pick:
    value: 'flag == 1 ? plain : packed'
