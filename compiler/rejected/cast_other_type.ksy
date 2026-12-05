# error: cast of a value of the type `cast_other_type::one` to the type `two`: a record of one type cannot be read as another
meta:
  id: cast_other_type
seq:
  - id: x
    type: one
instances:
  y:
    value: x.as<two>
types:
  one:
    seq:
      - id: n
        type: u1
  two:
    seq:
      - id: n
        type: u1
