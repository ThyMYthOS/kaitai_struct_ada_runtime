# error: which is a repetition of a type that is cut from bytes
# options: --read-write
#
# The elements of `items` are cut out of the stream with a `size`, and their type `c` is written in the package
# Deferred, since `c` and `d` contain each other. Each element would need a writer of its own over the bytes it
# was cut from, with the size of the element, which can depend on the index; the loop over the cursor does not
# have one.
meta:
  id: write_cycle_cut_repeat
seq:
  - id: a
    type: a
types:
  a:
    seq:
      - id: n
        type: u1
      - id: items
        type: c
        size: 2
        repeat: expr
        repeat-expr: n
  c:
    seq:
      - id: kind
        type: u1
      - id: d
        type: d
        if: kind == 1
  d:
    seq:
      - id: k
        type: u1
      - id: back
        type: c
        if: k == 1
