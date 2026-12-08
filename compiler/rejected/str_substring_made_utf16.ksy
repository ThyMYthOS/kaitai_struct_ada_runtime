# error: `substring` of a string in UTF-16BE
meta:
  id: str_substring_made_utf16
seq:
  - id: a
    type: str
    size: 4
    encoding: UTF-16BE
  - id: b
    type: str
    size: 4
    encoding: UTF-16BE
instances:
  middle:
    value: (a + b).substring(1, 3)
