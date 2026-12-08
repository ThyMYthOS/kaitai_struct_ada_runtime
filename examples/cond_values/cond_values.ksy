meta:
  id: cond_values
  encoding: UTF-8
doc: |
  Instances that choose between two values by a condition, where the values do not live in the same place: a field of
  the input and a literal, a field of the input and a value that the description makes, a field and a processed field.
  Nothing is made unless an accessor is called: the choice is made by the accessor, which copies the value that the
  condition selects into the array of the caller. Uses that need only part of the value (its length, a byte, a
  comparison) look at the selected branch where it is, without a copy.
seq:
  - id: sel
    type: u1
  - id: name
    type: str
    size: 4
  - id: raw
    size: 3
  - id: key
    type: u1
  - id: packed
    size: 3
    process: xor(key)
instances:
  title:
    value: 'sel == 1 ? name : "none"'
  title_length:
    value: title.length
  title_is_ada:
    value: '(sel == 1 ? name : "none") == "Ada!"'
  shown:
    value: 'sel == 1 ? name : "#" + sel.to_s'
  chosen:
    value: 'sel == 0 ? raw : packed'
  chosen_first:
    value: chosen.first
  fixed:
    value: 'true ? raw : [0, 0, 0]'
