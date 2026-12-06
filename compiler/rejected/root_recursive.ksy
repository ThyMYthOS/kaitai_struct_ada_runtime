# error: `_root` in a description whose top-level type contains itself
#
# This is `nav_root_recursive` of the test suite. The top-level type holds a value of its own type, and the nested
# value reads `_root.value`, which for a nested value is the field of the outermost value (the Python target passes
# `self._root` down). The nested `Parse` would have to be given that value, and the outermost `Parse` does not have it
# before it has read the field, so the top-level type would need two entry points. See "Types that contain each other"
# in docs/codegen.md.
meta:
  id: root_recursive
seq:
  - id: value
    type: u1
  - id: next
    type: root_recursive
    if: value == 0xff
instances:
  root_value:
    value: _root.value
