# error: a value cut from bytes with a size and a terminator or padding
# options: --read-write
#
# `a` holds a `b` that is cut out with a `size` and a `terminator`, and `b` holds an `a` late. The bytes before the
# terminator are the value, and the rest of the `size` is padding after the terminator. `Write` of such a field
# would have to write the value, the terminator and the padding of the size where the statements of the late type
# cannot see the fields; outside a cycle `Write` does it.
meta:
  id: write_cycle_size_term
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: len
        type: u1
      - id: b
        type: b
        size: len
        terminator: 0
  b:
    seq:
      - id: kind
        type: u1
      - id: a
        type: a
        if: kind == 1
