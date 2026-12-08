# every instance that reads sel is repeated with lo (_lo) and with big (_hi), so that the other branch of each
# condition is taken, and c2 exists where c does not
# a conditional expression between two values of the same type, which lie at different places in the input; one that
# is known when the code is generated chooses its branch, and the branch that is not chosen is not read
meta:
  id: x_cond_types
seq:
  - id: sel
    type: u1
  - id: lo
    type: u1
  - id: big
    type: u1
  - id: a
    type: item
  - id: b
    type: item
  - id: c
    type: item
    if: sel > 100
  - id: c2
    type: item
    if: big > 100
  - id: inner
    type: item
    size: 2
instances:
  known:
    value: true
  pick:
    value: 'sel > 5 ? a : b'
  pick_swap:
    value: 'sel > 5 ? b : a'
  pick_v:
    value: '(sel > 5 ? a : b).v'
  pick_w:
    value: '(sel > 5 ? a : b).w + 1'
  pick_sum:
    value: '(sel > 5 ? a : b).v + (sel > 2 ? b : a).w'
  pick_opt:
    value: 'sel > 100 ? c : a'
  pick_opt_v:
    value: '(sel > 100 ? c : a).v'
  pick_nested:
    value: 'sel > 5 ? (sel > 8 ? a : b) : inner'
  pick_const:
    value: 'known ? a : b'
  pick_const_not:
    value: 'not known ? c : b'
  pick_const_lit:
    value: 'false ? c : a'
  pick_const_v:
    value: '(true ? a : c).w'
  pick_if:
    value: 'sel > 5 ? a : b'
    if: sel < 200
  pick_lo:
    value: 'lo > 5 ? a : b'
  pick_hi:
    value: 'big > 5 ? a : b'
  pick_swap_lo:
    value: 'lo > 5 ? b : a'
  pick_swap_hi:
    value: 'big > 5 ? b : a'
  pick_v_lo:
    value: '(lo > 5 ? a : b).v'
  pick_v_hi:
    value: '(big > 5 ? a : b).v'
  pick_w_lo:
    value: '(lo > 5 ? a : b).w + 1'
  pick_w_hi:
    value: '(big > 5 ? a : b).w + 1'
  pick_sum_lo:
    value: '(lo > 5 ? a : b).v + (lo > 2 ? b : a).w'
  pick_sum_hi:
    value: '(big > 5 ? a : b).v + (big > 2 ? b : a).w'
  pick_opt_lo:
    value: 'lo > 100 ? c : a'
  pick_opt_hi:
    value: 'big > 100 ? c2 : a'
  pick_opt_v_lo:
    value: '(lo > 100 ? c : a).v'
  pick_opt_v_hi:
    value: '(big > 100 ? c2 : a).v'
  pick_opt2_hi:
    value: 'big > 100 ? a : c2'
  pick_nested_lo:
    value: 'lo > 5 ? (lo > 8 ? a : b) : inner'
  pick_nested_hi:
    value: 'big > 5 ? (big > 8 ? a : b) : inner'
  pick_if_lo:
    value: 'lo > 5 ? a : b'
    if: lo < 200
  pick_if_hi:
    value: 'big > 5 ? a : b'
    if: big < 200
types:
  item:
    seq:
      - id: v
        type: u1
      - id: w
        type: u1
