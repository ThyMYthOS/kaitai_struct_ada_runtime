# Masks, shifts, and, or, xor and multiplication of bytes the way a packed decimal number does it: the bounds of
# Kaitai.Arithmetic.Bit_And, Bit_Or, Bit_Xor and Bit_Shift_Right are what makes the sums and products of the instances
# provable without a check, and the comparison with the Python target shows that the values are the same
meta:
  id: x_mask_shift
  endian: be
seq:
  - id: b1
    type: u1
  - id: b2
    type: u1
  - id: b3
    type: u1
  - id: b4
    type: u1
  - id: w
    type: u2
  - id: neg
    type: s1
instances:
  hi1:
    value: (b1 & 0xF0) >> 4
  lo1:
    value: b1 & 0x0F
  hi2:
    value: (b2 & 0xF0) >> 4
  lo2:
    value: b2 & 0x0F
  hi3:
    value: (b3 & 0xF0) >> 4
  lo3:
    value: b3 & 0x0F
  hi4:
    value: (b4 & 0xF0) >> 4
  lo4:
    value: b4 & 0x0F
  as_int:
    value: lo4 * 1 + hi4 * 10 + lo3 * 100 + hi3 * 1000 + lo2 * 10000 + hi2 * 100000 + lo1 * 1000000 + hi1 * 10000000
  as_int_direct:
    value: (b4 & 0x0F) * 1 + ((b4 & 0xF0) >> 4) * 10 + (b3 & 0x0F) * 100 + ((b3 & 0xF0) >> 4) * 1000 + (b2 & 0x0F) * 10000 + ((b2 & 0xF0) >> 4) * 100000 + (b1 & 0x0F) * 1000000 + ((b1 & 0xF0) >> 4) * 10000000
  joined_or:
    value: (b1 << 8) | b2
  joined_sum:
    value: (b1 << 24) + (b2 << 16) + (b3 << 8) + b4
  nibbles:
    value: ((b1 & 0x0F) << 4) | (b2 >> 4)
  mixed:
    value: (b1 ^ b2) * 1000 + (b3 | b4) * 10
  masked_w:
    value: (w & 0x0FFF) * 100000 + (w >> 12) * 7
  weight:
    value: (b1 & 0x7F) * 16777216 + (b2 & 0x7F) * 65536 + (b3 & 0x7F) * 256 + (b4 & 0x7F)
  sign_shift:
    value: (neg >> 1) * 3 + (neg & 0x0F)
  by_variable:
    value: (b4 >> (b1 & 7)) + (b3 & 0x0F)
