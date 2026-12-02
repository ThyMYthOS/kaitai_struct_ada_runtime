# error: `_index` outside of the element of a repetition whose elements are parsed one by one
#
# The key of `process` is evaluated by the procedure that undoes the processing of one element, which is given the
# element and not its number, so `_index` is not there. (`process_repeat_usertype_dynarg_xor` is of this kind, and uses
# `_io.pos` besides.)
meta:
  id: rep_process_index
seq:
  - id: bufs
    size: 2
    process: xor(_index + 1)
    repeat: expr
    repeat-expr: 2
