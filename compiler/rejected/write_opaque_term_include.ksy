# error: `--read-write` for the opaque type `hello_world` cut at a terminator that is included
# options: --read-write
#
# `Write` writes an opaque type from the bytes that its `Parse` read. With `include: true` the terminator is one of the
# bytes of the cut, and the type may not read it: the output would not have the terminator, and could not be parsed
# again.
meta:
  id: write_opaque_term_include
  endian: le
  ks-opaque-types: true
seq:
  - id: item
    type: hello_world
    terminator: 0x7c
    include: true
