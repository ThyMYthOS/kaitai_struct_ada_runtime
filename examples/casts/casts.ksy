meta:
  id: casts
  endian: le
  title: Casts of values
doc: |
  A cast tells the compiler which type a value has; it does not change the
  value. The field `body` of an operation is a number or a text, depending on
  `code`. `ops[0].body.as<num>` is the number, where the first operation is
  one. Where it is not, the instance has no value: `Has_First_Num` is false.
  An instance that is a value of a type is not copied: `head_copy` gives
  `head`, and `trailer_op` parses `trailer` again at every call.
seq:
  - id: ops
    type: op
    repeat: expr
    repeat-expr: 2
  - id: head
    type: op
instances:
  first_num:
    value: ops[0].body.as<num>
  first_num_value:
    value: ops[0].body.as<num>.value
  second_text:
    value: ops[1].body.as<text>.letters
  head_copy:
    value: head
  head_code:
    value: head.as<op>.code.as<u1>
  trailer:
    pos: 9
    type: op
  trailer_op:
    value: trailer.as<op>
types:
  op:
    seq:
      - id: code
        type: u1
      - id: body
        type:
          switch-on: code
          cases:
            1: num
            2: text
  num:
    seq:
      - id: value
        type: u2
  text:
    seq:
      - id: letters
        type: str
        size: 2
        encoding: ASCII
