# error: which is read from the processed bytes of this field
meta:
  id: root_io_processed
  endian: le
seq:
  - id: len_packed
    type: u1
  - id: packed
    size: len_packed
    process: xor(0x55)
    type: ref
types:
  ref:
    seq:
      - id: ofs
        type: u1
      - id: len
        type: u1
    instances:
      body:
        io: _root._io
        pos: ofs
        size: len
