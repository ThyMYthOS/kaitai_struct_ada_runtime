# error: parse instance `entries` with `repeat` whose own expressions (`repeat-expr`, `repeat-until`, `valid`, an argument or a size) use the instance itself
#
# The other targets evaluate the property while the list is being built, with the elements up to the current one in it
# (`len(self.entries)` is the number of the element); here the instance is whole when an element is parsed.
meta:
  id: rep_inst_self
seq:
  - id: ofs
    type: u1
instances:
  entries:
    pos: ofs
    size: 1
    repeat: until
    repeat-until: entries.size >= 2
