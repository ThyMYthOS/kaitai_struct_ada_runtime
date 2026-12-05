# a parameter that is a value of a type: used as a whole (copied into the record), passed on over two levels,
# and also read member by member; a parameter of the type `struct` that is cast to one
meta:
  id: x_whole
  endian: le
seq:
  - id: head
    type: block
  - id: mid
    type: wrap(head)
  - id: deep
    type: outer(head)
  - id: loose
    type: any_of(head)
types:
  block:
    seq:
      - id: tag
        type: u1
      - id: note
        type: str
        size: 1
        encoding: ASCII
  wrap:
    params:
      - id: b
        type: block
    seq:
      - id: n
        type: u1
    instances:
      copy:
        value: b
      first_tag:
        value: b.tag
      tag_plus:
        value: b.tag + n
  outer:
    params:
      - id: b
        type: block
    seq:
      - id: inner
        type: wrap(b)
      - id: tail
        type: u1
    instances:
      seen:
        value: b.as<block>
      note_len:
        value: b.note.length + tail
  any_of:
    params:
      - id: o
        type: struct
    seq:
      - id: last
        type: u1
    instances:
      as_block:
        value: o.as<block>
      as_block_tag:
        value: o.as<block>.tag
