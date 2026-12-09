# error: a field whose type is an integer of different kinds, chosen by a value, with a bit field as a case
# options: --read-write
#
# `Write` evaluates the `switch-on` again and writes the value with the width of the case that applies. A bit field
# as one of the cases would need the bit position of the writer as well, and its value is below 2**4, which the
# component, the widest of the cases, does not say.
meta:
  id: write_switch_int_bits
  endian: le
seq:
  - id: kind
    type: b2
  - id: pad
    type: b6
  - id: body
    type:
      switch-on: kind
      cases:
        0: b4
        1: u1
        2: u2
