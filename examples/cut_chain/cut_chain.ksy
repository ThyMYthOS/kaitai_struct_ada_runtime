meta:
  id: cut_chain
  title: Types that contain each other, with a field that is cut out
  endian: le
doc: |
  Two pairs of types that contain each other, where the field that makes the way out is cut out of the bytes.

  A frame holds a body, and a body that has a `len` holds a frame in `len` bytes (`frame` and `body`). The field is
  not kept as a value: the record keeps the bytes it was cut from (a slice of the input, 16 bytes, where a stream
  would be 32), and `Deferred.Body_Inner` parses the frame from them when it is asked for.

  A sealed frame holds a sealed body, which holds a frame again in `len` bytes with `process: xor(0x55)` (`sealed`
  and `vault`). `Parse` keeps the processed bytes as they are in the input; `Deferred.Vault_Inner` undoes the
  processing into an array of the caller and parses from there. A key that reads a value of the type could not be
  seen by `Deferred`, so only a literal is accepted.

  Both can be nested as deep as `Max_Depth` says. See "Types that contain each other" in docs/codegen.md.
seq:
  - id: plain
    type: frame
  - id: hidden
    type: sealed
types:
  frame:
    seq:
      - id: tag
        type: u1
      - id: body
        type: body
  body:
    seq:
      - id: len
        type: u1
      - id: inner
        type: frame
        size: len
        if: len != 0
  sealed:
    seq:
      - id: tag
        type: u1
      - id: vault
        type: vault
  vault:
    seq:
      - id: len
        type: u1
      - id: inner
        type: sealed
        size: len
        process: xor(0x55)
        if: len != 0
