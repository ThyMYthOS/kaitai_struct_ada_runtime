meta:
  id: x_set_nest_deep
  endian: le
doc: |
  A value that is cut out with a size holds values of other types, two levels down, one of them without a number that
  could be set. Each of them has to say how many bytes it reads, or the parent cannot show that the cut is large enough.
seq:
  - id: len
    type: u1
  - id: body
    type: body
    size: len
  - id: tail
    type: u1
types:
  body:
    seq:
      - id: p
        type: u2
      - id: dirs
        type: dirs
      - id: tag
        type: tag
  dirs:
    seq:
      - id: first
        type: dir
      - id: second
        type: dir
  dir:
    seq:
      - id: addr
        type: u4
      - id: size
        type: u4
  tag:
    seq:
      - id: name
        size: 3
