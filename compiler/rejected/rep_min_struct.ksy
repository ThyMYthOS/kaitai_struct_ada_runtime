# error: `.min` of the repeated member `items`, whose elements are not integers, floats or strings
#
# `.first`, `.last` and `x[constant]` of a repetition of structures, bytes or strings are kept by Parse. The least
# or largest of integers, floats and strings (in an encoding that is ordered as its bytes are) is generated; there is
# no order of structures, and none of bytes that a description of the tests uses.
meta:
  id: rep_min_struct
seq:
  - id: items
    type: item
    repeat: eos
instances:
  smallest:
    value: items.min
types:
  item:
    seq:
      - id: a
        type: u1
