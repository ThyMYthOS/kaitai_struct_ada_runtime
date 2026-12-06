meta:
  id: x_cycle_process
  endian: le
doc: |
  Two types that contain each other where the way out of the cycle is a field with `process: xor(0x55)`: an `hx` holds
  its `xb` as the bytes with the processing undone later, and an `xb` that has a `kind` of 1 holds an `hx`. `Parse` of
  `hx` keeps the bytes and does not parse the `xb`; the accessor `Xb` does, with `Depth - 1`, and fails with
  `Limit_Exceeded` where `Depth` is 0. Each `hx` and each `xb` costs a level, so the data file nests 4 `hx`, as deep
  as `Max_Depth` 8 allows; changes of it go beyond.
seq:
  - id: top
    type: hx
types:
  hx:
    seq:
      - id: len
        type: u1
      - id: xb
        type: xb
        size: len
        process: xor(0x55)
  xb:
    seq:
      - id: kind
        type: u1
      - id: inner
        type: hx
        if: kind == 1
