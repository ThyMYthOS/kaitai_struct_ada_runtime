# error: no field of the cycle can be parsed late
#
# Every field of the cycle is read in every value, so none can be parsed when it is asked for. (The data would be
# of infinite length, but the compiler does not know that.)
meta:
  id: cycle_no_candidate
seq:
  - id: first
    type: a
types:
  a:
    seq:
      - id: b
        type: b
  b:
    seq:
      - id: a
        type: a
