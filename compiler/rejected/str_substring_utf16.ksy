# error: `substring` of a string in UTF-16LE
meta:
  id: str_substring_utf16
seq:
  - id: name
    type: str
    size: 8
    encoding: UTF-16LE
instances:
  middle:
    value: name.substring(1, 3)
