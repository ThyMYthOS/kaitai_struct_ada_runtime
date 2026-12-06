# Strings in Shift_JIS and IBM437 compared with literals: the compiler encodes the literal with the character set of the
# Java it runs in, and the bytes are compared. Only characters that Python decodes from the same bytes are accepted
# (not the yen sign, the overline, the dash U+2014 and U+2015 of Shift_JIS). The data of the mutations bring other bytes,
# which Python refuses and the Ada parser takes (a known difference, `encoding-not-checked`).
meta:
  id: x_str_sjis_437
  endian: le
seq:
  - id: len_s
    type: u1
  - id: s
    type: str
    size: len_s
    encoding: Shift_JIS
  - id: len_i
    type: u1
  - id: i
    type: str
    size: len_i
    encoding: IBM437
  - id: wave
    type: str
    size: 2
    encoding: Shift_JIS
  - id: half
    type: str
    size: 3
    encoding: Shift_JIS
instances:
  s_hello:
    value: s == "こんにちは"
  s_empty:
    value: s == ""
  s_mixed:
    value: s != "ABCこんにちは"
  s_ascii:
    value: s == "Some ASCII"
  i_shade:
    value: i == "░▒▓"
  i_box:
    value: i != "╔═╗"
  i_accent:
    value: i == "ñ"
  wave_ascii:
    value: wave == "ab"
  half_kana:
    value: half == "ｱｲｳ"
  half_hira:
    value: half != "ぁ"
  s_valid:
    value: s == "漢字"
