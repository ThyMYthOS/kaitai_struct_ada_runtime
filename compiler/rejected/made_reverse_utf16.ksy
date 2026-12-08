# error: only strings in ASCII, UTF-8 and the encodings of one byte per character
meta:
  id: made_reverse_utf16
seq:
  - id: name
    type: str
    size: 4
    encoding: UTF-16LE
instances:
  backwards:
    value: name.reverse
