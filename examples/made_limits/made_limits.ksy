meta:
  id: made_limits
  encoding: UTF-8
doc: |
  What a made value may be at most: a string whose size the description does not bound (`word` ends at a zero byte),
  one that it bounds below the limit of a value of its own (1024 bytes, `short`) and one that it bounds above it (`long`).
  The accessor procedure is generated in every case; the function that returns a value of its own only up to the limit.
seq:
  - id: word
    type: strz
  - id: short
    type: str
    size: 3
  - id: long
    type: str
    size: 1100
instances:
  framed:
    value: '"<" + word + ">"'
  short_framed:
    value: '"<" + short + ">"'
  long_framed:
    value: '"<" + long + ">"'
