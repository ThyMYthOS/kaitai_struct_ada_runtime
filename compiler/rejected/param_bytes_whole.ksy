# error: `data` has the type bytes; a value from outside is an integer, a boolean or an enumeration, or a parameter of a user type that is kept as a whole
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
