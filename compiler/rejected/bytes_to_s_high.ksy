# error: `to_s` of constant bytes with a byte above 127 in the encoding ASCII
meta:
  id: bytes_to_s_high
instances:
  text:
    value: '[0x61, 0xe9].to_s("ASCII")'
