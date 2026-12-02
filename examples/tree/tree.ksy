meta:
  id: tree
  title: Types that contain each other
  endian: le
doc: |
  Two pairs of types that contain each other, and a way out of each cycle.

  A directory holds entries, and an entry that is a directory holds a directory again (`dir` and `entry`). A
  repetition is parsed when it is asked for anyway, so the compiler leaves the elements of `entries` out of `dir`:
  it declares `dir` first, since `entry` holds a `dir`, and the cursor over the elements is in the package
  `Deferred`, which comes after both types.

  A link holds a tail, and a tail holds the next link if there is one (`link` and `tail`). No repetition is in the
  cycle, so the compiler takes the first field with an `if` that no expression reads, `next`: `tail` does not keep it,
  and `Deferred.Tail_Next` parses it when it is asked for.

  Both can be nested as deep as `Max_Depth` says. See "Types that contain each other" in docs/codegen.md.
seq:
  - id: root
    type: dir
  - id: first
    type: link
types:
  dir:
    doc: The entries of a directory
    seq:
      - id: num_entries
        type: u1
      - id: entries
        type: entry
        repeat: expr
        repeat-expr: num_entries
  entry:
    doc: A file or a directory
    seq:
      - id: kind
        type: u1
        doc: 0 for a file, 1 for a directory
      - id: name
        type: u1
        doc: A number that stands for the name
      - id: sub
        type: dir
        if: kind == 1
        doc: What the directory holds
  link:
    doc: A value, and the rest of the chain
    seq:
      - id: value
        type: u1
      - id: tail
        type: tail
  tail:
    doc: The rest of a chain
    seq:
      - id: more
        type: u1
        doc: 1 if another link follows
      - id: next
        type: link
        if: more == 1
        doc: The next link
