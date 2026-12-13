# error: of the imported description `x_root_io_imported`
meta:
  id: root_io_imported
  endian: le
  imports:
    - ../diff-formats/x_root_io_imported
seq:
  - id: lead
    size: 3
  - id: inner
    type: x_root_io_imported
    size: 8
