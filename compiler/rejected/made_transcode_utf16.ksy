# error: one would have to be converted to the encoding of the other
meta:
  id: made_transcode_utf16
  encoding: UTF-8
seq:
  - id: a
    type: str
    size: 3
  - id: b
    type: str
    size: 3
    encoding: UTF-16LE
instances:
  both:
    value: a + b
