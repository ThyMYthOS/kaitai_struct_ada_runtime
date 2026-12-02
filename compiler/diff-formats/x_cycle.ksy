meta:
  id: x_cycle
  endian: le
doc: |
  Types that contain each other, for the comparison with the Python target (scripts/diff-python.sh): a directory
  holds entries, an entry holds a directory if it is one. The repetition `entries` is parsed late (its elements
  are parsed when they are asked for), the field `sub` is kept. Nesting is limited to `Max_Depth`, which Python
  does not know: the data file nests exactly as deep as the Ada parser accepts, and changes of it go beyond.
seq:
  - id: root
    type: dir
types:
  dir:
    seq:
      - id: count
        type: u1
      - id: entries
        type: entry
        repeat: expr
        repeat-expr: count
  entry:
    seq:
      - id: kind
        type: u1
      - id: label
        type: u1
      - id: sub
        type: dir
        if: kind == 1
