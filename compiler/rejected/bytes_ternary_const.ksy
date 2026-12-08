# error: conditional expression that is not an integer or a boolean
meta:
  id: bytes_ternary_const
seq:
  - id: sel
    type: u1
  - id: data
    size: 3
instances:
  fallback:
    value: '[0x52, 0x6e, 0x44]'
  chosen:
    value: 'sel == 0 ? data : fallback'
