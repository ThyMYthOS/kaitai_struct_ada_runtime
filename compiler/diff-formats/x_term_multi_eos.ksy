# Strings that end at the end of their stream and at a terminator of more than one byte (`strz` in UTF-16 or UTF-32
# with `size-eos`), with `include` and with `pad-right`, which is stripped before the terminator is looked for unless
# it is the last byte of the terminator; every one is in a window of 12 bytes, where the writer pads up to the end
meta:
  id: x_term_multi_eos
  endian: le
  encoding: UTF-16LE
seq:
  - id: plain
    type: eos_plain
    size: 12
  - id: incl
    type: eos_incl
    size: 12
  - id: pad
    type: eos_pad
    size: 12
  - id: pad_zero
    type: eos_pad_zero
    size: 12
  - id: pad_incl
    type: eos_pad_incl
    size: 12
  - id: wide
    type: eos_wide
    size: 12
types:
  eos_plain:
    seq:
      - id: s
        type: strz
        size-eos: true
  eos_incl:
    seq:
      - id: s
        type: strz
        size-eos: true
        include: true
  eos_pad:
    seq:
      - id: s
        type: strz
        size-eos: true
        pad-right: 0x2b
  eos_pad_zero:
    seq:
      - id: s
        type: strz
        size-eos: true
        pad-right: 0
  eos_pad_incl:
    seq:
      - id: s
        type: strz
        size-eos: true
        include: true
        pad-right: 0x2b
  eos_wide:
    seq:
      - id: s
        type: strz
        size-eos: true
        encoding: UTF-32BE
