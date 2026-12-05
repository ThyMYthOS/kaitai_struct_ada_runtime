# error: `_parent.factor` has the type float; a value from outside is an integer, a boolean or an enumeration, or a parameter of a user type that is kept as a whole
meta:
  id: float_outside
  endian: le
seq:
  - id: factor
    type: f8
  - id: inner
    type: item
types:
  item:
    seq:
      - id: v
        type: u1
    instances:
      scaled:
        value: v * _parent.factor
