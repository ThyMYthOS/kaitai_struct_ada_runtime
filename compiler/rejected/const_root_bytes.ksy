# error: `_root.magic` has the type bytes
meta:
  id: const_root_bytes
seq:
  - id: sub
    type: sub
instances:
  magic:
    value: '[1, 2, 3]'
types:
  sub:
    seq:
      - id: s
        type: u1
    instances:
      from_root:
        value: _root.magic
