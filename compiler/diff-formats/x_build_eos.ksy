meta:
  id: x_build_eos
  endian: le
doc: |
  Records that go on to the end of the stream: the builder ends such a repetition with a step of its own.
seq:
  - id: head
    type: u1
  - id: records
    type: rec
    repeat: eos
types:
  rec:
    seq:
      - id: a
        type: u1
      - id: b
        type: u2
