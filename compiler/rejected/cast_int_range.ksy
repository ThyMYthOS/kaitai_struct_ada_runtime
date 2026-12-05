# error: cast to `u1` of an integer whose value can lie outside `u1` (from 0 to 65535)
meta:
  id: cast_int_range
  endian: le
seq:
  - id: a
    type: u2
instances:
  narrow:
    value: a.as<u1>
