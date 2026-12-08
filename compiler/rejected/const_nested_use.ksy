# error: instance `magic` of a nested value that is not an integer, a boolean or an enumeration
meta:
  id: const_nested_use
seq:
  - id: sub
    type: sub
instances:
  sub_size:
    value: sub.magic.size
types:
  sub:
    seq:
      - id: s
        type: u1
    instances:
      magic:
        value: '[7, 8]'
