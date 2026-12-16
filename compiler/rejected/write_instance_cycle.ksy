# error: its type contains itself or is part of a cycle of types, so it is not written
# options: --read-write
meta:
  id: write_instance_cycle
  endian: le
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: ofs
        type: u1
    instances:
      far:
        pos: ofs
        type: b
        if: ofs != 0
  b:
    seq:
      - id: k
        type: u1
      - id: inner
        type: a
