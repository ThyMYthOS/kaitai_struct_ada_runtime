# error: `s` has the type string; only integers, booleans and enumerations can be passed
meta:
  id: param_str_whole
seq:
  - id: text
    type: str
    size: 2
    encoding: ASCII
  - id: use
    type: wants_str(text)
types:
  wants_str:
    params:
      - id: s
        type: str
    instances:
      same:
        value: s
