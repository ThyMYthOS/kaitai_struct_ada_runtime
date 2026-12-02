# error: ordering of a string in UTF-16LE, whose byte order is not the order of its characters
#
# The least of strings is the one that comes first in the order of the characters (Python compares code points). The
# bytes of UTF-8 are in that order, those of UTF-16 are not (a character beyond the basic plane starts with a unit
# below those of U+E000 to U+FFFF, and in UTF-16LE the low byte of a unit comes first), so the elements cannot be
# compared as their bytes.
meta:
  id: rep_min_utf16
  endian: le
  encoding: UTF-16LE
seq:
  - id: words
    type: strz
    repeat: expr
    repeat-expr: 3
instances:
  smallest:
    value: words.min
