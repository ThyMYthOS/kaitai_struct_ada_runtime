# error: `_root.gruss` has the type string
meta:
  id: const_root_str_cond
  encoding: UTF-8
seq:
  - id: tag
    type: str
    size: 2
  - id: sub
    type: sub
instances:
  gruss:
    value: '"üß"'
types:
  sub:
    seq:
      - id: s
        type: u1
    instances:
      from_root:
        value: _root.gruss
        if: _root.tag == "ab"
