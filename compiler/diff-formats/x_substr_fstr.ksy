# `substring` of an f-string. The Python target writes `f"<{name}>".substring(a, b)` as `"<" + name + ">"[a:b]`, which
# slices the last piece only, so that its value is not the substring of the string; the Ada value is the right one, and
# the difference is a known one of scripts/diff-python.sh (it shows for a that is not 0)
meta:
  id: x_substr_fstr
  encoding: UTF-8
seq:
  - id: a
    type: u1
  - id: b
    type: u1
  - id: n
    type: u2le
  - id: name
    type: str
    size: 3
instances:
  f_sub:
    value: f"<{name}|{n}>".substring(a, b)
  f_const:
    value: f"<{name}|{n}>".substring(1, 6)
  f_from_0:
    value: f"<{name}|{n}>".substring(0, 5)
