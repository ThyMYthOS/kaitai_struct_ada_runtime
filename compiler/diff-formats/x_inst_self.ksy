meta:
  id: x_inst_self
  endian: le
doc: |
  Types that contain themselves only in a parse instance that `Parse` does not read, as `Write` has to write them: a
  chain of nodes in the stream of the type (`next`, absent where the offset is 0), and a tree whose nodes lie anywhere
  in the stream of the top-level value (`io: _root._io`, with two instances of the type of the node, as the entries of
  a directory have them). `Write_Instances` and `Write_Root_Instances` call themselves for the value of such an
  instance, one level of `Depth` lower. The data file has a chain of three nodes and a tree of four; the mutations
  reach a chain that is longer than the levels allow and one that points back to itself, where `Write` fails as the
  parse of the instance does.
seq:
  - id: head
    type: node
  - id: ofs_tree
    type: u1
  - id: tree
    type: holder
types:
  node:
    seq:
      - id: ofs_next
        type: u1
      - id: value
        type: u1
    instances:
      next:
        pos: ofs_next
        type: node
        if: ofs_next != 0
  holder:
    seq:
      - id: top
        type: branch
  branch:
    seq:
      - id: ofs_left
        type: u1
      - id: ofs_right
        type: u1
      - id: tag
        type: u1
    instances:
      left:
        io: _root._io
        pos: ofs_left
        type: branch
        if: ofs_left != 0
      right:
        io: _root._io
        pos: ofs_right
        type: branch
        if: ofs_right != 0
