# error: it is a parse instance with `io`
#
# The stream of another field is not the stream that the operation of the package `Deferred`, which parses an instance
# that closes a cycle, is given.
meta:
  id: cycle_instance_window
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: len
        type: u1
      - id: body
        type: c
        size: len
    instances:
      far:
        io: body._io
        pos: 0
        type: b
  c:
    seq:
      - id: z
        type: u1
  b:
    seq:
      - id: k
        type: u1
      - id: back
        type: a
