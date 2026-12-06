# error: string literal with a character that a string in Shift_JIS cannot hold
#
# The two-byte sequence 0x815C is the dash U+2015 in Python (the codec `shift_jis`) and U+2014 in Java, and Java encodes
# U+2015 not at all. The tables of the two differ at no other sequence of one or two bytes (checked for all of them), but
# a literal with this character could be compared with different bytes than the field holds, so it is rejected.
meta:
  id: str_sjis_dash
  endian: le
seq:
  - id: word
    type: str
    size: 2
    encoding: Shift_JIS
instances:
  is_dash:
    value: word == "―"
