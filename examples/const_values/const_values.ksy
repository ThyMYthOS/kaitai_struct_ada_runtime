meta:
  id: const_values
  encoding: UTF-8
doc: |
  Instances whose value is a constant array of bytes or a constant string.  The generated package holds each constant
  once, and an instance hands it out with a procedure that copies it into a buffer of the caller.
seq:
  - id: tag
    type: str
    size: 3
instances:
  magic:
    value: '[0x4b, 0x53, 0x59]'
  greeting:
    value: '"gr\u00fc\u00dfe"'
  greeting_length:
    value: greeting.length
  joined:
    value: '"ab" + "cd"'
  magic_last:
    value: magic.last
  tag_is_magic:
    value: tag == "KSY"
