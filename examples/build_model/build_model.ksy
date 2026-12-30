meta:
  id: build_model
  endian: le
doc: |
  A record that is built from nothing, field by field: the builder of the type says which field comes next and the
  proof of the caller checks the order, the length of the body and the number of the items.
seq:
  - id: magic
    contents: [0x42, 0x4d]
  - id: version
    type: u1
    valid:
      min: 1
      max: 3
  - id: kind
    type: u1
    enum: kind
    valid:
      in-enum: true
  - id: num_items
    type: u1
  - id: items
    type: item
    repeat: expr
    repeat-expr: num_items
  - id: flags
    type: u1
    doc: Not 0 if the extra number follows.
  - id: extra
    type: u2
    if: flags != 0
  - id: len_body
    type: u1
  - id: body
    type: body_t
    size: len_body
  - id: label
    type: str
    size: 4
    encoding: ASCII
  - id: trailer
    type: u1
types:
  item:
    doc: One element of the repetition, with a string that is as long as its own length field says.
    seq:
      - id: len
        type: u1
      - id: name
        type: str
        size: len
        encoding: ASCII
      - id: value
        type: u2
  body_t:
    doc: A value that is cut from the stream with a size and built on a writer of its own.
    seq:
      - id: a
        type: u2
      - id: b
        type: u1
enums:
  kind:
    type: u1
    values:
      1: plain
      2: packed
