# a made value under `if`: the condition reads a string and the value no buffer, the reverse, both; a conditional
# string whose branch that is not taken would divide by zero; computed bytes that are above 255 for some inputs
meta:
  id: x_made_cond
  encoding: UTF-8
seq:
  - id: tag
    type: str
    size: 2
  - id: n
    type: u1
  - id: m
    type: s1
  - id: p
    type: u1
  - id: q
    type: u1
instances:
  by_tag:
    value: n.to_s
    if: tag == "ab"
  by_n:
    value: tag.reverse
    if: n > 5
  by_both:
    value: tag + n.to_s
    if: tag == "ab" and n > 5
  by_none:
    value: 'tag + "!"'
    if: 1 == 1
  guarded:
    value: 'n > 0 ? (100 / n).to_s : "zero"'
  guarded_mod:
    value: 'm > 0 ? (100 % m).to_s + tag : "negative"'
  guarded_len:
    value: guarded.length
  guarded_cmp:
    value: guarded == "14"
  over_sum:
    value: '[p + q].as<bytes>'
  over_pair:
    value: '[p, q + 100].as<bytes>'
  fits:
    value: '[(p + q) & 0xff, p - p].as<bytes>'
