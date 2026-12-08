# every instance that reads sel is repeated with lo (_lo) and with big (_hi), so that the other branch of each
# condition is taken, and opt2 exists where opt does not
# a conditional expression between the bytes of the input and the same kind of bytes with `process`: xor with an integer
# that is a literal, a field or an expression that may leave 0 .. 255, xor with bytes that the description gives, rol
# and ror with a literal and with a field; a field that exists only under `if`; processed bytes of the same field as the
# other branch; uses of the result; zlib, a custom process and bytes as the key are not generated in a condition
meta:
  id: x_cond_process
seq:
  - id: sel
    type: u1
  - id: lo
    type: u1
  - id: big
    type: u1
  - id: key
    type: u1
  - id: amt
    type: u1
  - id: plain
    size: 3
  - id: xored
    size: 3
    process: xor(0x5a)
  - id: xkey
    size: 3
    process: xor(key)
  - id: xrng
    size: 2
    process: xor(key - 100)
  - id: xmany
    size: 3
    process: xor([1, 2, 3])
  - id: rolled
    size: 3
    process: rol(3)
  - id: rolv
    size: 3
    process: ror(amt)
  - id: opt
    size: 2
    process: xor(0xff)
    if: sel > 100
  - id: opt2
    size: 2
    process: xor(0x0f)
    if: big > 100

instances:
  p_xor:
    value: 'sel > 5 ? plain : xored'
  p_xor_swap:
    value: 'sel > 5 ? xored : plain'
  p_key:
    value: 'sel > 5 ? xkey : plain'
  p_rng:
    value: 'sel > 5 ? xrng : plain'
  p_many:
    value: 'sel > 5 ? xmany : plain'
  p_rol:
    value: 'sel > 5 ? rolled : plain'
  p_ror:
    value: 'sel > 5 ? rolv : plain'
  p_both:
    value: 'sel > 5 ? xored : xkey'
  p_lit:
    value: 'sel > 5 ? xored : [1, 2, 3]'
  p_eq:
    value: '(sel > 5 ? plain : xored) == [0x5a, 0x5b, 0x5c]'
  p_first:
    value: '(sel > 5 ? plain : xmany).first'
  p_idx:
    value: '(sel > 5 ? plain : rolv)[2]'
  p_opt:
    value: 'sel > 100 ? opt : plain'
  p_xor_lo:
    value: 'lo > 5 ? plain : xored'
  p_xor_hi:
    value: 'big > 5 ? plain : xored'
  p_xor_swap_lo:
    value: 'lo > 5 ? xored : plain'
  p_xor_swap_hi:
    value: 'big > 5 ? xored : plain'
  p_key_lo:
    value: 'lo > 5 ? xkey : plain'
  p_key_hi:
    value: 'big > 5 ? xkey : plain'
  p_rng_lo:
    value: 'lo > 5 ? xrng : plain'
  p_rng_hi:
    value: 'big > 5 ? xrng : plain'
  p_many_lo:
    value: 'lo > 5 ? xmany : plain'
  p_many_hi:
    value: 'big > 5 ? xmany : plain'
  p_rol_lo:
    value: 'lo > 5 ? rolled : plain'
  p_rol_hi:
    value: 'big > 5 ? rolled : plain'
  p_ror_lo:
    value: 'lo > 5 ? rolv : plain'
  p_ror_hi:
    value: 'big > 5 ? rolv : plain'
  p_both_lo:
    value: 'lo > 5 ? xored : xkey'
  p_both_hi:
    value: 'big > 5 ? xored : xkey'
  p_lit_lo:
    value: 'lo > 5 ? xored : [1, 2, 3]'
  p_lit_hi:
    value: 'big > 5 ? xored : [1, 2, 3]'
  p_eq_lo:
    value: '(lo > 5 ? plain : xored) == [0x5a, 0x5b, 0x5c]'
  p_eq_hi:
    value: '(big > 5 ? plain : xored) == [0x5a, 0x5b, 0x5c]'
  p_first_lo:
    value: '(lo > 5 ? plain : xmany).first'
  p_first_hi:
    value: '(big > 5 ? plain : xmany).first'
  p_idx_lo:
    value: '(lo > 5 ? plain : rolv)[2]'
  p_idx_hi:
    value: '(big > 5 ? plain : rolv)[2]'
  p_opt_lo:
    value: 'lo > 100 ? opt : plain'
  p_opt_hi:
    value: 'big > 100 ? opt2 : plain'
  p_opt2_hi:
    value: 'big > 100 ? plain : opt2'
