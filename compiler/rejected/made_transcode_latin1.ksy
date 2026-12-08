# error: one would have to be converted to the encoding of the other
meta:
  id: made_transcode_latin1
seq:
  - id: name
    type: str
    size: 3
    encoding: ISO-8859-1
instances:
  mixed:
    value: '"é" + name'
