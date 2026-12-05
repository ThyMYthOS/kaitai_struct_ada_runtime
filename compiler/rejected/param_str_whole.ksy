# error: `s` has the type string; a value from outside is an integer, a boolean or an enumeration, or a parameter of a user type that is kept as a whole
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
