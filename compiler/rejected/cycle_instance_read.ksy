# error: it is a parse instance that an expression reads (or a member of it)
#
# An instance that an expression of the type reads is parsed once by `Parse` and kept, which a cycle cannot do: the
# type of the instance would have to be declared before the type that has it.
meta:
  id: cycle_instance_read
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: ofs
        type: u1
      - id: extra
        type: u1
        if: far.k == 1
    instances:
      far:
        pos: ofs
        type: b
  b:
    seq:
      - id: k
        type: u1
      - id: back
        type: a
