# opaque types, parsed by the generated parsers of the descriptions of the same name (`hello_world`, `params_def` and
# `opaque_external_type_02_child` of the test suite) and written again from the bytes that they were parsed from: a
# field, a field cut out with a `size` that is larger than what the type reads, one with an `if`, one with `process`,
# a type with arguments, and a type that holds strings, inside a nested type
meta:
  id: x_opaque_field
  endian: le
  ks-opaque-types: true
seq:
  - id: k
    type: u1
  - id: plain
    type: hello_world
  - id: sized
    type: hello_world
    size: 2
  - id: cond
    type: hello_world
    if: k > 1
  - id: with_args
    type: params_def(3, k > 1)
  - id: hidden
    type: hello_world
    size: 1
    process: xor(3)
  - id: nested
    type: wrap
types:
  wrap:
    seq:
      - id: child
        type: opaque_external_type_02_child
