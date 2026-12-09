# an opaque type cut out with a `terminator`, with a terminator that is not consumed, and with `size-eos`, written
# again from the bytes that it was parsed from. The type reads one byte; the bytes of the cut that it does not read
# are not written (the Python target writes zeros for them, see KNOWN_WRITE_DIFFERENCES in scripts/diff-python.sh)
meta:
  id: x_opaque_term
  endian: le
  ks-opaque-types: true
seq:
  - id: first
    type: hello_world
    terminator: 0x7c
  - id: third
    type: hello_world
    terminator: 0x7c
    consume: false
  - id: mark
    type: u1
  - id: rest
    type: hello_world
    size-eos: true
