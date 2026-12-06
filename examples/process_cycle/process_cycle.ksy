meta:
  id: process_cycle
  title: Types that contain each other through a field with process
  endian: le
doc: |
  A block holds a body of `len_body` bytes with `process: xor(0x55)`, and a body that has a `kind` of 1 holds a block.
  `Parse` of a block keeps the processed bytes (`Body_Raw`) and does not parse the body; the procedure `Body_Field`
  undoes the processing into an array of the caller and parses the body from there, with `Depth - 1`. Each block and
  each body costs a level, and at `Depth` 0 the procedure fails with `Limit_Exceeded`.

  See "Types that contain each other" in docs/codegen.md.
seq:
  - id: top
    type: block
types:
  block:
    seq:
      - id: len_body
        type: u1
      - id: body
        type: body
        size: len_body
        process: xor(0x55)
  body:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: block
        if: kind == 1
