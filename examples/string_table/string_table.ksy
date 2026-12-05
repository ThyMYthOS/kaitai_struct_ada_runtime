# A table of entries whose names are stored in a pool of strings behind them. The entries are parsed before the pool
# is known: the name of an entry is an instance that reads from the window of the pool, which Parse of the root keeps.
meta:
  id: string_table
  endian: le
seq:
  - id: count
    type: u1
  - id: entries
    type: entry
    repeat: expr
    repeat-expr: count
  - id: pool
    type: strings
    size-eos: true
types:
  entry:
    seq:
      - id: name_offset
        type: u1
      - id: value
        type: u2
    instances:
      name:
        io: _root.pool._io
        pos: name_offset
        type: strz
        encoding: UTF-8
  strings:
    seq:
      - id: text
        type: strz
        encoding: UTF-8
        repeat: eos
