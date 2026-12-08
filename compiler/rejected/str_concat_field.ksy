# error: string concatenation of a string that is not known when the code is generated
meta:
  id: str_concat_field
  encoding: UTF-8
seq:
  - id: tag
    type: str
    size: 3
instances:
  prefixed:
    value: '"id-" + tag'
