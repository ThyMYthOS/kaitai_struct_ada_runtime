# error: it is a parse instance with `valid`
#
# A parse instance that closes a cycle is parsed by an operation of the package `Deferred`, which cannot see the
# fields of the type that has it, so a `valid` that reads them cannot be checked there.
meta:
  id: cycle_instance_valid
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
        valid:
          expr: _.k != 0
  b:
    seq:
      - id: k
        type: u1
      - id: back
        type: a
