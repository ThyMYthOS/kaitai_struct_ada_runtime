# error: string literal with a character that a string in Shift_JIS cannot hold
#
# Java encodes the yen sign U+00A5 in Shift_JIS as the byte 0x5C, which Python decodes as the backslash. The compiler
# accepts a character in a literal of Shift_JIS only if Java decodes the bytes it made back to the same character (the
# overline U+203E becomes 0x7E, the tilde, in the same way), so that a comparison of bytes is the comparison of the
# strings of the other targets.
meta:
  id: str_sjis_yen
  endian: le
seq:
  - id: price
    type: str
    size: 4
    encoding: Shift_JIS
instances:
  is_yen:
    value: price == "¥100"
