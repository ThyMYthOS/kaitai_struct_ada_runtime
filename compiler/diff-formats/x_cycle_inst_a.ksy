meta:
  id: x_cycle_inst_a
  endian: le
  imports:
    - x_cycle_inst_b
doc: |
  Two descriptions that import each other where only a parse instance can open the cycle: the instance `far` of the
  top-level type of this one is a `x_cycle_inst_b` at the position that `ofs` gives, and that one holds this type again.
  The operation that parses the instance is in the child package `X_Cycle_Inst_A.Deferred`, and the type, being the
  top-level one of its description, shows its private part to it.
seq:
  - id: tag
    type: u1
  - id: ofs
    type: u1
instances:
  far:
    pos: ofs
    type: x_cycle_inst_b
    if: ofs != 0
