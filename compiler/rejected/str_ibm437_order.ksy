# error: ordering of a string in IBM437, whose byte order is not the order of its characters
#
# `expr_str_encodings` of the Kaitai Struct tests has this: the shade U+2591 is the byte 0xB0 in IBM437 and the box
# character U+2524 is 0xB4, so the bytes compare the other way round than the code points that the other targets compare.
# Ordering the strings would take the table of the 256 characters of IBM437 in the library; equality needs none, because
# each byte is one character.
meta:
  id: str_ibm437_order
  endian: le
seq:
  - id: text
    type: str
    size: 3
    encoding: IBM437
instances:
  after_box:
    value: text > "┤"
