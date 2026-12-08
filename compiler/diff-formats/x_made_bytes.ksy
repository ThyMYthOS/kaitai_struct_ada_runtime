# bytes made from integers: literal and computed elements, one element, `size`, `first`, `last`, `min`, `max`,
# subscripts, comparisons in every relation, `to_s` of them, a conditional that holds or does not
meta:
  id: x_made_bytes
  encoding: ASCII
seq:
  - id: p
    type: u1
  - id: q
    type: u1
  - id: r
    type: u1
  - id: raw
    size: 3
instances:
  lit_mix:
    value: '[p, q, 0x4b].as<bytes>'
  masked:
    value: '[(p + q) & 0xff, p ^ q, r >> 1].as<bytes>'
  single:
    value: '[r].as<bytes>'
  with_zero:
    value: '[0, p, 0].as<bytes>'
  len:
    value: lit_mix.size
  first_b:
    value: lit_mix.first
  last_b:
    value: lit_mix.last
  min_b:
    value: masked.min
  max_b:
    value: masked.max
  second:
    value: lit_mix[1]
  third:
    value: masked[2]
  same:
    value: lit_mix == [p, q, 75].as<bytes>
  eq_raw:
    value: lit_mix == raw
  ne_raw:
    value: lit_mix != raw
  lt_raw:
    value: lit_mix < raw
  le_raw:
    value: lit_mix <= raw
  gt_raw:
    value: lit_mix > raw
  ge_raw:
    value: lit_mix >= raw
  lt_made:
    value: lit_mix < masked
  eq_lit:
    value: single == [0x41].as<bytes>
  as_str:
    value: '[0x41, 0x42, p & 0x3f | 0x40].as<bytes>.to_s("ASCII")'
  as_str_len:
    value: '[0x41, p & 0x3f | 0x40].as<bytes>.to_s("ASCII").length'
  by_p:
    value: lit_mix
    if: p > 100
  mix_sum:
    value: lit_mix.size + masked.size
