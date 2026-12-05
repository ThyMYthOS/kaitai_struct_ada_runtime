# A record whose body type gets the header of the record as a parameter. The body keeps the header as a whole: it
# gives it out as `header_copy`, and reads `version` from it. See "A parameter of a user type that is used as a whole".
meta:
  id: shared_header
  endian: le
seq:
  - id: header
    type: header
  - id: body
    type: body(header)
types:
  header:
    seq:
      - id: kind
        type: u1
      - id: version
        type: u1
  body:
    params:
      - id: head
        type: header
    seq:
      - id: len
        type: u1
    instances:
      header_copy:
        value: head
      total:
        value: head.version + len
