meta:
  id: made_values
  encoding: UTF-8
doc: |
  Instances whose bytes or string the description makes from fields: the decimal text of an integer, a concatenation,
  an f-string, the characters of a string in reverse order and bytes that are computed from integers. Nothing of them
  is kept in the parsed value: each accessor makes the value when it is called, in the array of the caller (a
  procedure) or as a value of the size that the description bounds (a function).
seq:
  - id: id
    type: u2le
  - id: temperature
    type: s1
  - id: name
    type: str
    size: 4
  - id: mark
    type: str
    size: 5
instances:
  label:
    value: 'id.to_s + ":" + name'
  temperature_text:
    value: temperature.to_s
  backwards:
    value: name.reverse
  line:
    value: f"{name}={temperature}"
  frame:
    value: '[0x02, id & 0xff, id >> 8, 0x03].as<bytes>'
  label_length:
    value: label.length
  frame_last:
    value: frame.last
  is_marked:
    value: '"#" + name == mark'
