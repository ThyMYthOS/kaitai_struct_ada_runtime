# a made value as the selector of a `switch-on`: the number of characters of a string that is made from an integer and a
# field decides which integer follows (`Write` evaluates the selector again to write the integer of the same kind)
meta:
  id: x_made_switch
  encoding: UTF-8
seq:
  - id: n
    type: u1
  - id: tag
    type: str
    size: 2
  - id: sw
    type:
      switch-on: (n.to_s + tag).length
      cases:
        3: u1
        4: u2le
        5: u4le
