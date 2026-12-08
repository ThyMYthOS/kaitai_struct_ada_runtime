meta:
  id: substring_values
  encoding: UTF-8
doc: |
  `substring` of strings: the characters from one position up to, not including, another. The part of a string that
  is a field is a part of the input, found by a function of the type and not copied, and works in `Parse` as well (the
  `size` of `body`). Where the string is UTF-8 the positions count characters, not bytes. A position that is negative
  counts from the end, and one beyond the end is the end, as in Python. The part of a string that the description
  makes (`code` with a literal) is made when the accessor is called, into the array of the caller.
seq:
  - id: code
    type: str
    size: 8
    encoding: ASCII
  - id: title
    type: str
    size: 14
  - id: first
    type: u1
  - id: last
    type: u1
  - id: body
    size: code.substring(6, 8).to_i
instances:
  kind:
    value: code.substring(0, 2)
  is_log:
    value: code.substring(0, 3) == "LOG"
  number:
    value: code.substring(3, 6).to_i
  between:
    value: title.substring(first, last)
  between_length:
    value: title.substring(first, last).length
  initial:
    value: title.substring(0, 1)
  ending:
    value: title.substring(-2, 100)
  short_code:
    value: ("<" + kind + ">" + code).substring(1, 6)
  headline:
    value: '"[" + title.substring(0, first) + "] " + code.substring(3, 6)'
  heading:
    value: 'first > 3 ? title.substring(0, 3) : "none"'
