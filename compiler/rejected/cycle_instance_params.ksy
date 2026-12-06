# error: it is a parse instance whose type cycle_instance_params::b needs arguments
#
# The type of the instance needs an argument, which the operation of the package `Deferred` that parses an instance that
# closes a cycle cannot compute from the fields of the type that has it.
meta:
  id: cycle_instance_params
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
        type: b(ofs)
  b:
    params:
      - id: w
        type: u1
    seq:
      - id: k
        type: u1
      - id: back
        type: a
