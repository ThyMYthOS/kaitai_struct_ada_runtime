# error: `substring` of a string in Shift_JIS
meta:
  id: str_substring_shift_jis
seq:
  - id: name
    type: str
    size: 8
    encoding: Shift_JIS
instances:
  first:
    value: name.substring(0, 1)
