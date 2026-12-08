# bytes and strings that the description gives (constants): non-ASCII text, escapes, comparison with a field in every
# relation, folding of what is constant, an empty constant
meta:
  id: x_const
  encoding: UTF-8
seq:
  - id: tag
    size: 3
  - id: sel
    type: u1
  - id: name
    type: str
    size-eos: true
instances:
  ack:
    value: '[65, 67, 75]'
  ack2:
    value: '[65, 67, 75, 50]'
  high:
    value: '[0x90, 67]'
  hello:
    value: '"héllo wörld ☺"'
  escapes:
    value: '"\0\1\a\b\n\r\t\v\f\e\75\7\u0024\u263b"'
  quotes:
    value: '"\"\u0022\42 \\ $foo ${foo} #{foo} @foo"'
  blank:
    value: '""'
  joined:
    value: '"ab" + "cd" + hello'
  fstr:
    value: 'f"n={7 + 1}, s={hello}, t={"x"}"'
  fstr_blank:
    value: 'f""'
  backwards:
    value: hello.reverse
  backwards_joined:
    value: ("ab" + "cd").reverse
  ascii_text:
    value: '[0x61, 0x62, 0x63].to_s("ASCII")'
  utf8_text:
    value: '[0xc3, 0xa9].to_s("UTF-8")'
  number_text:
    value: (7 + 35).to_s
  alias_ack:
    value: ack
  alias_hello:
    value: hello

  # a field with a constant, in every relation
  tag_eq:
    value: tag == ack
  tag_ne:
    value: tag != ack
  tag_lt:
    value: tag < ack2
  tag_le:
    value: tag <= ack2
  tag_gt:
    value: tag > ack2
  tag_ge:
    value: tag >= ack2
  high_gt:
    value: high > tag
  name_eq:
    value: name == hello
  name_ne:
    value: name != hello
  name_lt:
    value: name < hello
  name_le:
    value: name <= hello
  name_gt:
    value: name > hello
  name_ge:
    value: name >= hello
  name_eq_joined:
    value: name == joined

  # two constants
  consts_eq:
    value: ack == [65, 67, 75]
  consts_lt:
    value: ack < ack2
  consts_gt:
    value: high > ack
  strs_eq:
    value: hello == "héllo wörld ☺"
  strs_lt:
    value: joined < hello

  # what a constant tells
  ack_size:
    value: ack.size
  ack_first:
    value: ack.first
  ack_last:
    value: ack.last
  ack_min:
    value: ack.min
  ack_max:
    value: ack.max
  ack_mid:
    value: ack[1]
  ack_sel:
    value: ack[sel]
  high_sel:
    value: high[sel % 2]
  hello_len:
    value: hello.length
  escapes_len:
    value: escapes.length
  joined_len:
    value: joined.length
  number:
    value: '"0123".to_i'
  joined_number:
    value: ("12" + "34").to_i
