meta:
  id: late_instance
  title: A parse instance that closes a cycle
  endian: le
doc: |
  A record points to a block, and a block holds a record again (`record` and `block`). The instance `far` of `record`
  is a `block` at the position `ofs` says, and it is there only where `ofs` is not 0.

  `Parse` does not read an instance, so `record` does not need `block` for its own parse, but its operation, which
  would name the type `block`, cannot be declared before `block` has been, and `block` holds a `record`. The operation
  is `Deferred.Record_Far`, after both types. The position is worked out by `Record_Type.Far_Open`, a procedure of the
  type, since `ofs` is a field that `Deferred` cannot see.

  A value that is walked through its instances nests as deep as one that `Parse` reads, so all the types have the
  parameter `Depth`, and `Deferred.Record_Far` fails with `Limit_Exceeded` where it is 0. See "Types that contain each
  other" in docs/codegen.md.
seq:
  - id: head
    type: record
types:
  record:
    seq:
      - id: tag
        type: u1
      - id: ofs
        type: u1
    instances:
      far:
        pos: ofs
        type: block
        if: ofs != 0
  block:
    seq:
      - id: k
        type: u1
      - id: back
        type: record
