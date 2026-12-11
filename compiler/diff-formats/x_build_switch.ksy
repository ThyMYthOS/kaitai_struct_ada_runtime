meta:
  id: x_build_switch
  endian: le
doc: |
  A nested value whose type depends on an integer put before it, with a case for another value and a field that is
  not there when no case applies: the builder checks that the case begun is the one that the integer selects.
seq:
  - id: kind
    type: u1
  - id: payload
    type:
      switch-on: kind
      cases:
        1: small
        2: wide
        3: small
  - id: tail
    type: u1
types:
  small:
    seq:
      - id: v
        type: u1
  wide:
    seq:
      - id: lo
        type: u2
      - id: hi
        type: u2
