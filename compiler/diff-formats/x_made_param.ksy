# a made value that a parameter of a nested type takes as its value (the length of a made string, a made integer),
# and the made values of the nested type that read the parameter
meta:
  id: x_made_param
  encoding: UTF-8
seq:
  - id: n
    type: u1
  - id: name
    type: str
    size: 3
  - id: kid
    type: kid(n.to_s.length, (name + "-").length)
types:
  kid:
    params:
      - id: digits
        type: u1
      - id: width
        type: u1
    seq:
      - id: body
        type: str
        size: width
    instances:
      shown:
        value: digits.to_s + "/" + width.to_s
      echoed:
        value: digits.to_s + body
