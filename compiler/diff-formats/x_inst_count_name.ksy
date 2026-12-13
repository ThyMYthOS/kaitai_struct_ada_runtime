meta:
  id: x_inst_count_name
  endian: le
doc: |
  A repeated parse instance `entries` whose count is the field `entries_count`: the field has the name that the
  generated code derives for the count of the instance, and is renamed.
seq:
  - id: sub
    type: table
types:
  table:
    seq:
      - id: ofs
        type: u1
      - id: entries_count
        type: u1
    instances:
      entries:
        pos: ofs
        type: pair
        repeat: expr
        repeat-expr: entries_count
  pair:
    seq:
      - id: a
        type: u1
      - id: b
        type: u1
