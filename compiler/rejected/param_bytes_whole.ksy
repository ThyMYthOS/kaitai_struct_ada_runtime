# error: `data` has the type bytes; only integers, booleans and enumerations can be passed
meta:
  id: param_bytes_whole
seq:
  - id: raw
    size: 2
  - id: use
    type: wants_bytes(raw)
types:
  wants_bytes:
    params:
      - id: data
        type: bytes
    instances:
      same:
        value: data
