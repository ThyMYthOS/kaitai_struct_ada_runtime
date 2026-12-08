# strings in encodings other than UTF-8 that are made from fields: an ASCII literal and a field in ISO-8859-1 or
# IBM437 (the bytes of the field are kept), `reverse` by bytes for one byte per character, by characters for ASCII;
# a number and a field in ISO-8859-1
meta:
  id: x_made_enc
seq:
  - id: n
    type: u1
  - id: lat
    type: str
    size: 4
    encoding: ISO-8859-1
  - id: pc
    type: str
    size: 3
    encoding: IBM437
  - id: asc
    type: str
    size: 3
    encoding: ASCII
instances:
  lat_cat:
    value: '"[" + lat + "]"'
  lat_two:
    value: lat + lat
  lat_rev:
    value: lat.reverse
  lat_num:
    value: n.to_s + lat
  pc_cat:
    value: pc + "!"
  pc_rev:
    value: (pc + "-").reverse
  asc_cat:
    value: asc + n.to_s
  asc_rev:
    value: asc.reverse
  asc_fs:
    value: f"{asc}={n}"
  lat_eq:
    value: lat_cat == lat_cat
  lat_len:
    value: (lat + lat.reverse).length
