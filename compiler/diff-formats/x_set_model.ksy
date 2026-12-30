meta:
  id: x_set_model
  endian: le
doc: |
  A record whose numbers can be changed in place: the Set_ procedures change a field, Check says whether the
  record can still be written, and Write requires it.
seq:
  - id: magic
    contents: [0x53, 0x4d]
  - id: version
    type: u1
    valid:
      min: 1
      max: 3
  - id: mode
    type: u1
    enum: mode
    valid:
      in-enum: true
  - id: has_note
    type: u1
    doc: Not 0 if the note follows. Check holds only where this agrees with whether the note is there.
  - id: note
    type: u2
    if: has_note != 0
  - id: low
    type: b4
  - id: high
    type: b4
  - id: offset
    type: s2
  - id: name
    type: str
    size: 4
    encoding: ASCII
  - id: lim
    type: limits
types:
  limits:
    doc: A value of another type, changed by its own setters and put back as a whole.
    seq:
      - id: lo
        type: u1
      - id: hi
        type: u1
        valid:
          max: 100
enums:
  mode:
    type: u1
    values:
      1: idle
      2: run
