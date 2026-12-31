# Generated code

How the Kaitai Struct compiler translates a `.ksy` description into Ada that
uses this library. `examples/showcase` shows every rule of this document in
one parser; it is tested and proven in the CI. Where a rule rests on a
measurement, the figure is given.

The generated code is the *zero-copy variant*: it runs on a light run-time
library, uses neither heap nor exceptions, and never copies input. A parsed
value refers to the buffer it was parsed from wherever that saves a copy.

## Names

An identifier of the description becomes an Ada identifier with every word
capitalised: `len_of_1` becomes `Len_Of_1`.

| In the description | In Ada |
|---|---|
| the description `foo` | package `Foo`, in `foo.ads` and `foo.adb` |
| type `bar` | nested package `Bar_Type` |
| enumeration `baz` | type `Baz_Enum` with literals `Baz_<Label>` |
| field or instance `qux` | function or procedure `Qux` |

The suffixes keep a field apart from a type or an enumeration of the same
name, which descriptions have all the time (`header` of type `header`).

A name gets the suffix `_Field` if it is
- a reserved word of Ada,
- used by the generated code itself (`T`, `Parse`, `Valid`, `Belongs_To`,
  `Next`, `Has_Element`, `Remaining`, `Max_Depth`, `Depth`, `Deferred`, `Is_Valid`, `Io`, and the
  names `This`, `Buffer`, `S`, `Order` of parameters),
- `Kaitai`, the name of the package of an imported description, the first name of a package of foreign code (an
  opaque type, a custom `process`; see "Foreign code"), or an identifier of package Standard that the code uses
  (`Boolean`, `True`, `False`, `Natural`, `Positive`, `Integer`, `String`,
  `Character`, `Standard`),
- the name of the enclosing top-level package.

A parameter of a type also avoids the names of the local variables of
`Parse` (`Sub`, `Bit`, `Element`, `Done`, `Value`, …). Only the name of the
accessor and of the component get the suffix; the names derived from it
(`Body_Case`, `Has_Body`, `Body_Count`) are built from the plain name. A
description whose own id is `kaitai` or a reserved word is rejected.

Names that the generated code derives from an identifier keep their form:
`Has_X`, `X_Count`, `X_First`, `X_Cursor`, `X_Value`, `X_Bits`, `X_Case`,
`X_Kind`, `X_As_Y`, `X_Is_Y`, `X_Raw`, `Get_X`, `Parent_X`, `Root_X`, `X_Type`,
`X_Enum`, the literals of an
enumeration. If one of them would equal a name that comes directly from an
identifier of the description in the same declarative region, the name from
the description gets the suffix `_Field`. A parameter `has_trailer` next to a
field `trailer` with a condition becomes `Has_Trailer_Field`, and the function
that tells whether the field exists stays `Has_Trailer`. The compiler collects
the derived names of a type first and renames afterwards.
Where `X_Field` is the name of another member or a derived name, the member is
`X_Field_2`, or the next number that is free: beside a field `x` with `process`,
whose bytes are `X_Raw`, a field `x_raw` is `X_Raw_Field`, and it is `X_Raw_Field_2`
if the description has a field `x_raw_field` as well (`x_field_names`). The
members are gone over in the order of the description, parameters first, then
the `seq`, then the instances.

## Names of the library

Generated code does not rely on `use` clauses for the library: a declaration
of the generated package hides a use-visible name of the same identifier (a
function `Length` hides the type `Kaitai.Types.Length`). A unit has
`with Kaitai.Streams;`, `with Kaitai.Types;` and so on for what it uses, and
writes every entity with its full name: `Kaitai.Types.U8`,
`Kaitai.Streams.Read_U1 (Buffer, S, This.X)`,
`Kaitai.Arithmetic.Add_OK (A, B)`, `Kaitai.Types.Arithmetic_Error`. The
examples of this document leave the prefixes out to stay short.

Operators are not names. Right after its `is`, the library-level package has
a `use type` clause for each type of `Kaitai.Types` whose operators the unit
uses (`S64` for `+` and `=`, `Length` for the arithmetic of indexes,
`Status_Kind`, `Byte_Order`, `U64`). A clause for a type that no operator
needs would be a warning, so the compiler lists only the used ones.

## Shape of a type

Every type of the description becomes a package, the description itself the
library-level one and each nested type a nested package of the package of
its parent, before anything that uses it:

```ada
package Header_Type is
   type T is private;

   function Valid (This : T) return Boolean;
   function Belongs_To (This : T; Buffer : Bytes) return Boolean;

   procedure Parse (This : out T; Buffer : Bytes; S : in out Stream)
   with
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Is_Valid (S, Buffer)
       and then Advanced (S'Old, S)
       and then Valid (This) = OK (S)
       and then Belongs_To (This, Buffer);

   function Version (This : T) return U8
   with Pre => Valid (This);
private
   ...
end Header_Type;
```

- `T` is a record without pointers. All its components have defaults. It can
  be copied and needs no clean-up.
- `Valid (This)` tells whether `This` holds the result of a successful
  `Parse`. Every accessor has it as its precondition, so that nothing can be
  read from a result that was never parsed. It is an expression function:
  the validity flag of `This`, and that every nested value held in `This` is
  valid as well.
- `Belongs_To (This, Buffer)` tells that everything in `This` that refers to
  the buffer lies within `Buffer`. `Parse` establishes it for the buffer it
  read from. A type gets this function only if it or a value nested in it
  holds a slice or a stream.
- `Parse` takes the result, the buffer, the stream and the parameters of the
  type, in that order. It never raises. After it, `Valid (This) = OK (S)`; the reason for
  a failure is `Status (S)`. `Advanced` says that the stream covers the same
  bytes as before, has not moved back, and has still failed if it had failed
  before; nested parsers compose through it.
- `This` is the first parameter of every operation of the visible part that
  has it: `Parse (This : out T; Buffer; S; ...)`, `Write (This; ...)`, the
  accessors (`X (This)`, `X (This, Buffer, Index)`), `Next (This, Buffer,
  Position, Element)`, `Get_X (This, Buffer, Index, Element)`, the
  procedures of instances and of processed fields (`X (This, Buffer, Result,
  Outcome)`). The other parameters keep their order: the buffer before the
  rest, then what the operation takes besides. What is not about the value
  `This` keeps its own object first: `Belongs_To (Position, Buffer)`,
  `Remaining (Position)`, `Has_Element (Position)`, `X_First (This)`, and the
  functions that take no value (`Is_X_Enum (Value)`). The reason is the
  prefixed notation, see "Prefixed notation of the caller" below.
- All functions of the private part are expression functions, which lets
  GNATprove see through them in the code that uses the parser.

### `Parse`

```ada
procedure Parse (This : out T; Buffer : Bytes; S : in out Stream) is
begin
   Read_U1 (Buffer, S, This.Version);
   Read_U1 (Buffer, S, This.Flags);
   This.Is_Valid := OK (S);
end Parse;
```

`Parse` reads through its stream parameter. A copy of the stream in a local
variable, which the compiler can keep in registers, pays off only where one
procedure reads many fields in a loop of its own; a parser that is called
once per value pays more for the copy than it saves. Measured with run-time
checks left out, for a type of four fields: 61 instructions per value when
reading through the parameter and 70 through a local copy on x86-64, 63 and
82 on a Cortex-M4. It is the same for one to eight fields.

Every component of `This` is assigned on every path. Where that is not so by
itself, because a field has a condition or `This` is handed on as a whole
before `Parse` is done, `Parse` starts with `This := (others => <>);`. It
does not do so otherwise, as GNATprove would report an assignment without
effect.

The precondition of `Parse` is `Is_Valid (S, Buffer)`. It has a second part,
that no bits are left, where the type starts with bit fields and is entered at
a byte boundary; see Fields.

Nothing in `Parse` returns early. After a failure the remaining reads do
nothing, since a failed stream stays failed, and the values they deliver are
zero or empty.

A `Parse` with a loop, an `if` or a `case` that reads from the stream declares a
ghost constant `S_Entry`, the stream as it was on entry, and states
`pragma Assert (Advanced (S_Entry, S));` after each such statement and after
the last statement that reads. The postcondition says the same about the
stream at the end. Proved in one piece, it needs the facts of every read, loop
and failure at once. Measured without the proof cache, with a time limit of
30 s (steps of the most expensive prover): the postcondition of `Parse` of the
example `showcase` (ten fields, two loops) took 3400 steps and 1.1 s, and the
one of `write_model` 3900 steps, so that both reached the limit of 1 s on a
loaded machine. With the statements each of them is at most 0.4 s. A `Parse`
of 24 fields without loops needs 900 steps and gets none. The statements are
for the proof only: `pragma Assertion_Policy (Ghost => Ignore, Assert =>
Ignore)` keeps them and `S_Entry` out of the object code, also where
assertions are enabled. With one statement after every field and the
assertions executed, the embedded test program did not fit its flash (it
overflowed by 24220 bytes).

### Prefixed notation of the caller

`This` comes first so that a caller can write the object before the name of the
operation, as for the objects of a tagged type: `V.Parse (Buffer, S)`,
`V.Valid`, `V.Samples (Buffer, I)`, `V.Next (Buffer, Position, Element)`. For
the types of generated code, which are untagged, this is an extension of GNAT
and not standard Ada. The caller switches it on, in the unit that uses it, with
`pragma Extensions_Allowed (On);` before the context clause, or for the whole
build with the switch `-gnatX`. Generated code itself is plain Ada 2012 and
does not use it; a caller that does not switch the extension on writes
`Parse (V, Buffer, S)` and `Samples (V, Buffer, I)`.

```ada
pragma Extensions_Allowed (On);

with Kaitai.Streams;
with Showcase;

procedure Example (Buffer : Kaitai.Types.Bytes) is
   S        : Kaitai.Streams.Stream := Kaitai.Streams.Open (Buffer);
   V        : Showcase.T;
   Position : Showcase.Entries_Cursor;
   Element  : Showcase.Entry_Type.T;
begin
   V.Parse (Buffer, S, 3);                -- Showcase.Parse (V, Buffer, S, 3)
   if V.Valid then                        -- Showcase.Valid (V)
      Position := V.Entries_First;
      while Position.Has_Element loop     -- Showcase.Has_Element (Position)
         V.Next (Buffer, Position, Element);
         exit when not Element.Valid;     -- Showcase.Entry_Type.Valid (Element)
      end loop;
   end if;
end Example;
```

What the notation does and does not do:

- The operation is looked for in the package of the type of the object, that is
  where generated code declares it. `V.Samples (Buffer, I)` finds `Samples`
  of `Showcase`; an operation that the caller declares for the type itself, or
  that another package declares, is not found (GNAT: `no selector "X" for private
  type "T"`). Those are called as before, `X (V)`. So are the operations whose
  object is not their first parameter, `Belongs_To (Position, Buffer)` being the
  cursor's: `Position.Belongs_To (Buffer)` works, `Buffer.Belongs_To (Position)`
  does not.
- The object can be a call of an accessor: `V.Header.Version` is
  `Showcase.Header_Type.Version (Showcase.Header (V))`, since `Version` is in the
  package of the type that `Header` returns.
- The preconditions and postconditions are those of the called operation. GNATprove
  proves a caller that uses the notation as it proves one that does not; `Valid`
  is still required where the contract says so. `tests/src/prefixed_use.adb` is a
  SPARK caller that is proven, `tests/src/prefixed_tests.adb` one that runs on the
  development machine and on the simulated STM32F4.
- `gnatformat` formats such code, and GNATdoc documents the packages that it
  calls as before: the notation is a different spelling of the same call.
- Code that is written for another compiler than GNAT cannot use it.

## Fields

| In the description | In `Parse` | Component |
|---|---|---|
| `u1` … `u8`, `s1` … `s8` with fixed byte order | `Read_U4le (Buffer, S, This.X)` and the like | `U8` … `U64`, `S8` … `S64` |
| the same with byte order decided at run time | `Read_U4 (Buffer, S, Order, This.X)` | as above |
| `f4`, `f8` | read as `u4`, `u8` | `U32`, `U64`; accessors `X_Bits`, and `X` with the precondition `Is_Finite` |
| `b1` | `Read_Bits_Int_Be (Buffer, S, 1, Bit); This.X := Bit /= 0;` | `Boolean` |
| `bN` | `Read_Bits_Int_Be (Buffer, S, N, This.X)` or `…_Le` | `U64` |
| bytes with `size` | `Read_Bytes (S, To_Size (Size), This.X)` | `Slice` |
| bytes with `size-eos` | `Read_Bytes_Full (S, This.X)` | `Slice` |
| bytes or string with `terminator` | `Read_Bytes_Term (Buffer, S, Term, Include, Consume, EOS_Error, This.X)` | `Slice` |
| `pad-right`, `terminator` on bytes with a size | `This.X := Strip_Right (Buffer, This.X, Pad)`, `Terminate_At (…)` after the read | `Slice` |
| string | as bytes, then `if not Strings.Is_Valid (Buffer, This.X, UTF_8) then Fail (S, Illegal_Sequence); end if;` | `Slice` |
| `contents` | `Read_Contents (Buffer, S, Expected)` | none; `Expected` is a constant of the body |
| field of a type | `Foo_Type.Parse (This.X, Buffer, S, Arguments)` | `Foo_Type.T` |
| field of a type with `size` | `Substream (Buffer, S, To_Size (Size), Sub); Foo_Type.Parse (This.X, Buffer, Sub); Join (S, Sub);` | `Foo_Type.T` |
| field with `enum` | as the integer | the integer; see Enumerations |

A size is the value of an expression and goes through `To_Size`. A value
that is negative or that no buffer can have then makes the read fail with
`End_Of_Stream`, without a check in the parser.

The component that holds a bit field is a plain `Kaitai.Types.U64`, and so is
what the accessor returns. Where an expression uses a bit field of N bits (N
below 64), the test that the translator makes for every unsigned 64-bit value,
which says that it fits `S64`, says `X <= 2**N - 1` instead of
`Kaitai.Arithmetic.Fits (X)`. It costs the same, and it is what lets the proof
know the bound where nothing else says it: the accessor of a value instance
runs after `Parse`, and the record is all that it knows of the field, so
`n + 1` over a `b4` could not be proven not to overflow while the translator,
which knows the width, asks no question. For a parameter of a bit type, which
a caller of `Parse` can give any value, it is a real test: an expression that
uses a parameter above its bits has no value. (A range on the component,
`U64 range 0 .. 2**N - 1`, proves the accessors too, but each read then ends
with a range check: 4 to 13 instructions more for each `Parse` of the benchmark
parsers of bit fields with run-time checks on, on x86-64 and on a Cortex-M4,
and none less without.)

A caller of the generated package knows the bound through `Valid`: for each bit
field of N bits (N below 64) that the record holds, `Valid (This)` includes
`This.X <= 2**N - 1`. `Parse` establishes it, as do `Build` and the setters,
whose preconditions ask for the range. With a valid value in hand a caller
proves `Has_V (This)` of a value instance `v` that computes with the field, and
that `X (This)` is in its range, for example to convert it to a narrower type.
`Valid` is the place for it rather than a postcondition of `Parse`, because a
subprogram that is handed the value has `Valid` as its precondition and nothing
of the `Parse` that made it. It costs no instruction in `Parse`; `Valid` itself
makes one comparison more for each such field where it is executed. The guard
of a parameter of a bit type is not covered: the caller of `Parse` chooses the
value.

The description language has no signed bit field. For a signed quantity in a
`bN`, `Kaitai.Arithmetic.Sign_Extend (X (This), N)` gives the value of the bits
as a two's complement, with the range -2**(N-1) .. 2**(N-1) - 1 in its
postcondition.

The element of a repetition of bit fields has the subtype described under
"Bit fields" of Repetitions, and the guard is left as `Fits` there, since a
test that a value of the subtype is below 2**N is always true. A bit field of
64 bits has no bound below `Fits`.

A run of bit fields goes on in the byte that the bit fields before it left
open. Reads that are not bit fields align by themselves. Where a type that
starts with bit fields is certainly entered at a byte boundary, its `Parse`
starts with `Align_To_Byte (S)`, which does nothing there but lets the
compiler resolve the constant widths, and has the precondition
`(if Kaitai.Streams.OK (S) then Kaitai.Streams.Bits_Left (S) = 0)`, which
every caller proves.

A type is entered at a byte boundary if each of its uses in the stream of
a type of the same description (a field of the type, or of a case of a
`switch-on`) is not repeated, is not a field of the own type, and either
directly follows a field without condition and repetition that is read as
whole bytes, or is the first field of a type that is entered at a byte
boundary. A field of the own type is parsed again from a stream that was
kept for it, of which nothing is known. A field with `size` or `terminator`
is not a use in the stream: it opens one of its own at a byte boundary, as
does an instance with a position. The top-level type of a description counts
as entered at a byte boundary through its public `Parse`.

A type that starts with bit fields and is not entered at a byte boundary has
neither the precondition nor the `Align_To_Byte`: its bit fields go on where
the stream is, also from one element of a repetition to the next. The
precondition is given to the types that start with bit fields and to those
whose first field is a type that has it, and to no other. A top-level type is
generated the same wherever it is used, so a description that uses the
top-level type of another description, one that has the precondition, where
the stream may be inside a byte is rejected.

The bit order changes only at a byte boundary. `Kaitai.Streams` keeps how many bits of the last byte are left, not
their values, and takes the bits of the next field from that byte as the order of this field sees it: the most
significant ones left in big-endian order, the least significant ones in little-endian order. After a read of the other
order those are the bits that the earlier read took. The runtimes of Python, Java and C++ keep the value of the bits
that are left and give those to the next field, so that the two disagree on a bit field of one order read where a
field of the other order left bits (`b4be` then `b4le` of the byte `0xA5` gives 5 in Python and 10 in Ada). The
compiler rejects such a field with an error that names it ("bit field `n` of little-endian bit order where bits of a
big-endian read may be left"; `compiler/rejected/bit_order_*.ksy`). It follows the state of the stream through the
fields of each type: at a byte boundary, or with 1 to 7 bits left by a big-endian or by a little-endian field, the
bits counted modulo 8, so that `b6` and `b10` of the same order are two whole bytes and the order may change after
them. A field under `if`, a repetition whose count is not a literal (or is above 64) and the cases of a `switch-on`
join the states they can leave. A type is followed in every state in which it is entered: after the fields before it
in each of its uses, at a byte boundary where it is the top-level type, is read through a substream (`size`,
`terminator`, `process`) or by an instance with a position. A field that reads whole bytes ends in a byte boundary.
The parser of an opaque type is taken to do the same. A description that changes the order only at byte boundaries
that the compiler can count (`compiler/diff-formats/x_bit_order.ksy`) is generated as before, and so is every
description without a bit field of the other order. The analysis has no knowledge of the values: an order that changes
in the middle of a byte only for some data is rejected, as is a count that the data decides.

A string is a slice like a byte array; only its encoding is checked.

### Conditions

A field with `if` has a second component `Has_X` and a function of that
name, which is the precondition of the accessor:

```ada
if Bit_And (S64 (This.Flags), 1) /= 0 then
   This.Has_Extra := True;
   Read_U1 (Buffer, S, This.Extra);
end if;
```

### Enumerations

```ada
type Kind_Enum is (Kind_Small, Kind_Big);

function Is_Kind_Enum (Value : S64) return Boolean
is (Value in 1 | 2);

function To_Kind_Enum (Value : S64) return Kind_Enum
with Pre => Is_Kind_Enum (Value);

function To_Integer (Value : Kind_Enum) return S64;
```

An enumeration with a value above the largest S64 (up to 2**64-1, and no negative value) has `Is_Kind_Enum`,
`To_Kind_Enum` and `To_Integer` on `U64` instead of `S64`. It is supported on fields and parse instances of unsigned
integers, which hand the integer on as it was read (`Is_Kind_Enum (F4_Value (This))`); a signed field, a value
instance, a parameter and `valid: in-enum` with such an enumeration are rejected.

A field with an enumeration keeps the integer that was read, because a value
that the enumeration does not name is not an error. It has two accessors:
`Kind_Value` for the integer and `Kind` for the literal, with
`Is_Kind_Enum (S64 (Kind_Value (This)))` as precondition. Expressions compare
the integers.

### Types that depend on a value

A field whose type is chosen by `switch-on` becomes a record with variants:

```ada
type Body_Kind is (Body_Is_Point, Body_Is_Text, Body_Is_None);

function Body_Case (This : T) return Body_Kind
with Pre => Valid (This);

function Body_As_Point (This : T) return Point_Type.T
with Pre => Valid (This) and then Body_Case (This) = Body_Is_Point, Post => Point_Type.Valid (Body_As_Point'Result);
```

`Body_Is_None` stands for a value that no case covers. `Parse` reads each
case into a local value and assigns the record as a whole:

```ada
case This.Code is
   when 1 =>
      declare
         Value : Point_Type.T;
      begin
         Point_Type.Parse (Value, Buffer, S);
         This.Body_F := (Kind => Body_Is_Point, Point => Value);
      end;
   ...
   when others =>
      This.Body_F := (Kind => Body_Is_None);
end case;
```

Cases that are all integers share one component of the widest type instead.

A `switch-on` over a Boolean that has both the case `true` and the case `false` is complete: one of them applies
whatever the value is. The generated `case` has no `when others`, which GNAT would warn of as redundant. A `_` case of
the description is never reached and is not generated. The field has no `Has_X` function and no value of it is
`X_Is_None`, and `Parse` does not initialise `This` for it.

## Repetitions

No repetition is stored element by element, since that would need memory
that grows with the input. What is stored is where the elements are.

### Elements of a fixed size

Integers, floats and byte arrays of a constant size stay in the buffer as
one slice. `Read_Elements (S, Count, Element_Size, This.X)` reads them for
`repeat: expr`, `Read_Elements_Full (S, Element_Size, This.X)` for
`repeat: eos`. The accessors decode on demand:

```ada
function Samples_Count (This : T) return Length
with Pre => Valid (This);

function Samples (This : T; Buffer : Bytes; Index : Length) return U16
with Pre => Valid (This) and then Belongs_To (This, Buffer) and then Index < Samples_Count (This);
```

`Valid` includes that the size of the slice is a multiple of the element
size, which is what proves the access to the buffer.

### Other elements

For a repetition of a type, `Parse` walks over the elements once to check
them and to find the end, and keeps the stream as it was before the first
one and the number of elements:

```ada
This.Entries_Io := S;
This.Entries_Count := To_Count (S64 (This.Num_Entries));
for I in 1 .. This.Entries_Count loop
   Parse_Entries_Element (Buffer, S, This, Element);
   exit when not Entry_Type.Valid (Element);
   pragma Loop_Invariant (Is_Valid (S, Buffer) and then Advanced (S'Loop_Entry, S));
end loop;
```

`Parse_Entries_Element` is a procedure of the body that parses one element,
with its substream, arguments and whatever else the field asks for. The
accessors parse again:

```ada
type Entries_Cursor is private;

function Entries_Count (This : T) return Length;
function Entries_First (This : T) return Entries_Cursor;
function Remaining (Position : Entries_Cursor) return Length;
function Has_Element (Position : Entries_Cursor) return Boolean;

procedure Next (This : T; Buffer : Bytes; Position : in out Entries_Cursor; Element : out Entry_Type.T);

procedure Get_Entries (This : T; Buffer : Bytes; Index : Length; Element : out Entry_Type.T);
```

`Next` delivers the element at the cursor and moves on; `Remaining` gets
smaller with every call, which is the variant of a loop over the elements.
`Get_Entries` delivers the element with an index and parses those before it
on the way. An element that `Parse` accepted is accepted again as long as
the buffer has not changed. That is not proven, so the caller checks
`Valid (Element)`.

`repeat: eos` and `repeat: until` run as long as the stream has bytes, at
most once per byte that was left when the loop began. This bound is what
makes the loop terminate, and no element can be empty for it to be reached.
If it is reached, the stream fails with `Limit_Exceeded`.

`repeat: expr` runs as often as its count says, and the count comes from the
data. Elements that take at least one byte each end the loop when the stream
ends. Elements that may read nothing (a type whose fields all have a size
from an expression, for example) do not, so `Parse` leaves the loop at the
first element that read nothing: every element after it starts in the same
state and reads nothing either. The count stays what the expression says.
`Get_X` stops in the same way, at the first element that read nothing, and
delivers it; so does `Write` at an element that neither read nor wrote
anything. Without this a count of billions in a file of a few bytes would keep
the parser busy for minutes. A loop of the caller over all elements with
`Next` still runs as often as the count says, and the comment of `Next` says so.

A count is the value of an expression and goes through `To_Count`: a
negative value means no element.

#### Bit fields

A repetition of `bN` or `b1` (an enumeration over them too) has a cursor like
the other elements. The element is a `U64` (a `Boolean` for `b1`, the integer
of the enumeration), and the stream of the cursor carries the bit position, so
the next element goes on in the byte that the one before left open. An element
reads at least a bit and fails at the end of the data, so the loop of `repeat:
expr` is bounded by the data and needs no early exit. The `for` loop of
`repeat: eos` and of `repeat: until` has `8 * Remaining + 8` turns (`Length'Last`
where that would pass it, which no stream reaches): `Remaining` bytes and the
7 bits that the byte at the position may still have hold at most `8 * Remaining + 7`
elements, and the turn that finds the end of the data is the last one, as with
elements of a byte, where the bound is `Remaining + 1`. It is the same number for
both, so the bound of `until` does not add one more turn. The cost of `Parse` is
the number of elements, at most 8 times the bytes that are left; of `Next`, a few
instructions; of `Get_X`, the index.

The element of a bit field of N bits (N below 64) has a subtype of its own,
`X_Element`, in the visible part of the package: `Kaitai.Types.U64` range
`0 .. 2**N - 1`. The `Element` of `Next` and `Get_X`, the element that the
procedure of the body reads, the one that `Parse` holds in a loop and the
elements that `Parse` keeps for expressions (`X_First_Element` and the others)
all have it, so the proof knows the bound where the value is used: `nib.first + 1`
and `_ + 1` in a condition ask no overflow question. A bit field of 64 bits and
a `b1` (a `Boolean`) have no such subtype.

#### `_index`

`_index` is a parameter of the procedure of the body that parses one element,
`Parse_X_Element (Buffer, S, [This,] Index, Element)`, of type `Length`. `Parse`
passes the number of the loop, `Next` the number that the cursor holds (the
cursor has a component `Index` then, which `X_First` sets to 0 and `Next` raises
by one), so `Get_X` and a loop of the caller with `Next` parse an element as
`Parse` did. A slice of `This` that the expressions of the element decode
(`sizes[_index]`) must lie in the buffer: the element procedure has it as a
precondition (`Within (This.Sizes, Buffer)`) and `Next` has `Belongs_To (This,
Buffer)` as a precondition.

The rule that an element which read nothing ends the loop (above, in `Parse`,
`Write` and `Get_X`) holds only if every element after it starts in the same
state. With `_index` in the expressions of an element it does not, so these
loops run to the end of the count. What bounds them:

- a count that is a literal, or elements that read at least a byte (or a bit):
  the count, or the data;
- the size of the element is `x[_index]` where `x` is a repetition of integers of
  a fixed size of the same type: the element with the number that `x` has no
  element for makes the stream fail (`Arithmetic_Error`), so at most as many
  elements are parsed as `x` has, and `x` is part of the data;
- otherwise (a count from the data and elements that may read nothing) the
  description is rejected, since nothing bounds the loop: with `00 FF FF FF FF`
  it would run 4294967295 times.

`repeat: until` takes `_index` in its condition as the number of the element
just read, `I - 1`. `_index` in the expressions of a repetition of integers of a
fixed size (a slice, which has no element procedure) is rejected, and so is every
subscript of a repetition of structures, bytes or strings, `x[_index - 1]`
included: such an access would parse the elements before it again for each
element.

The previous element could be had in constant time (the cursor would hold the element it has just read and pass it to
the next), and it was considered for `vlq_base128_le`, the one description of the survey that needs it (`imports_abs`).
It was not built: that description also passes
`_index == 9 ? 0x8000_0000_0000_0000 : groups[_index - 1].multiplier * 128` as an argument, a conditional of a number
above the largest S64 and an S64 expression, which the translator, computing in S64, cannot type; with that and the
subscript replaced by numbers the description is generated, so the subscript alone would not move it.
`compiler/rejected/rep_prev_element.ksy` is the subscript with a description that is otherwise generated.

#### Elements whose type depends on a value

A repeated field with `switch-on` has a cursor like the others. The element is a variant record of the visible
type `X_Element`, with the kinds `X_Is_<Case>` and `X_Is_None`, `X_Case (Element)` and `X_As_<Case> (Element)` as for
a field of such a type (see "Types that depend on a value"), and the functions `Valid (Element)` (where a case is a
structure) and `Belongs_To (Element, Buffer)` (where a case holds a slice). `Next` and `Get_X` deliver it. The record
is wrapped in one without a discriminant, so that a procedure with an `out` parameter of the type may assign any case.

The value that is switched on is evaluated once per element, in the procedure of the body that parses it, so `_index`
is the number of the element and `codes[_index]` is the code of an earlier repetition at the same number. A switch on
an earlier field or on `_index` itself is the same. The cases are chosen as for a field (`case`, or `if` for a
negative choice, strings and bytes compared one after the other).

What the other targets do, and so what is generated:

- Every other target reads each element with the same `if`/`elif` chain and appends what it read. An element for
  which no case applies is appended as the bytes of the size, if the field has one (the compiler adds that case
  itself): `else: self.body.append(self._io.read_bytes(4))`, which is `X_Is_Bytes` here. Without a size and without a
  `_` case nothing is appended at all, so the elements after it are numbered one lower and `x.size` is smaller than
  the count. `Parse` counts every turn of its loop, so such a description is rejected with an error that says so.
- A switch whose cases are all integers has no type for the elements and is rejected; `valid` on a repetition of a
  field of this kind is rejected as it is for structures.
- A case that is the type itself, a `process` in a case and a float in `switch-on` are rejected as for a field.

A case that has a size reads at least that many bytes, so a repetition whose cases all have a size that is a number and
that has a `_` case or a size on the field (which gives the `_` case) is bounded by the data like any other whose
elements read a byte. A switch with a case that may read nothing (a type without fields, a size from an expression) is
treated as elements that may read nothing: with a count from the data, `Parse` and `Get_X` end at the first element that
reads nothing, and the description is rejected if the value that is switched on uses `_index` too (the elements after an
empty one are then not all the same).

Cost: as for a repetition of structures, plus the selection of the case once per element (a `case` on an integer or a
few comparisons); `T` is no larger, since the elements are not kept (`x.first` of such a field is rejected, with the
message that the type of the elements depends on a value).

#### Values of a whole repetition in expressions

`x.size` is the number of elements. `x.first`, `x.last` and `x[k]` with a constant `k` are an element and have no value
if there is none (the expression is not defined, as a division by zero is not). `x.min` and `x.max` are the least and
largest of integers or floats of a fixed size, and of strings. A subscript with an index that comes from the data is generated only for integers
of a fixed size, which are a slice; for the others it is rejected, since finding the element would parse those before it
at every use.

- Integers of a fixed size are a slice: `.first`, `.last` and `x[k]` decode one element from the buffer, in constant
  time. `.min` and `.max` call `Kaitai.Decoding.Min_Element` or `Max_Element`, which go over all elements: the cost is
  the number of elements at every evaluation, and an expression that is evaluated for every element of a repetition
  makes the cost grow with the square of the count. Unsigned integers of 8 bytes are rejected for them, since the result
  may not fit the signed 64 bits that expressions compute in.
- Floats of a fixed size are a slice as well. `.first`, `.last` and `x[k]` decode the bits of one element, and the value
  is defined only if they are finite, as for a float field (`Kaitai.Floats.Is_Finite`). `.min` and `.max` call
  `Kaitai.Decoding.Min_Float` or `Max_Float`, an `F64` (an `f4` is widened), and are **defined only if every element is
  finite**: the guard is `Kaitai.Decoding.Floats_Finite`, a second pass over the elements, so an evaluation costs two
  walks. The other targets disagree about a not-a-number among the elements (Python: `min([nan, 1.0])` is `nan` and
  `min([1.0, nan])` is `1.0`, the result depends on the order; Java compares as `Double.compareTo` does, in which
  not-a-number is the largest value, so `max` is not-a-number whatever the order and `min` ignores it), so the one
  definition that is exact is that of every float expression here, which has no infinity and no not-a-number in it.
  An infinity among the elements makes the expression undefined as well, although the other targets give a value. Of
  elements that compare equal, as `0.0` and `-0.0`, the result is the first, as the `min` and `max` of Python are (Java
  orders `-0.0` below `0.0`; the two numbers are equal in every expression of this backend, and differ only in the sign
  bit of the value of an instance that is just `x.min`). The result is not claimed to be an `f4` for an `f4`: an
  operation on it asks `Add_OK` and the like as for any `f8`.
  Like the integers, the value is computed when it is asked for and not kept by `Parse`. Measured on models of the two
  ways (500 `f8` elements in one slice, `-O2 -gnatn`, checks left out, instructions per element): on x86-64
  (Valgrind) `Floats_Finite` 30, `Min_Float` 37, `Min_Element` of `s8` 30, and a loop in `Parse` that decodes every
  element, tests it and keeps the least 46; on a Cortex-M4 (Renode, `light-stm32f4`, where an `f8` is compared in
  software) `Min_Float` 66, `Min_Element` 14 and that loop 71. An evaluation costs the guard and the walk, 67 on x86-64,
  and keeping would cost 46 once in every `Parse` that has the field, used or not, so the difference is too small to
  decide for keeping; the cost of an evaluation is stated above.
- Structures, bytes, strings and bit fields: `Parse` keeps the elements that the description uses in the record,
  `X_First_Element` for `.first` and `x[0]`, `X_Last_Element` for `.last` and `X_Element_K` for `x[K]`, so that an
  expression that needs one is a component, in a value instance, in the condition of a `repeat-until` or elsewhere, and
  costs nothing per use. `Parse` copies the element into the component: one copy per element for `.last`, a test of the
  number per element for each of the others and one copy for it. `T` is as much larger as the elements kept, which is a
  slice for bytes and strings and the record of the element for a structure. A structure that contains the type that has
  the repetition cannot be kept (the record would contain itself). The decision to keep and not to parse again follows a
  measurement of models of this code (`bench/src/rep_use`, `last_get` against `last_kept`): to find the last element by
  walking again costs a second walk for every use (about 118 instructions per element on x86-64 and 112 on a Cortex-M4,
  as much as the parse itself), keeping it costs 3 instructions per element (2 on the Cortex-M4), and a use inside a
  loop, such as `repeat-until: _ == records1.last`, would make the walk grow with the square of the count.
- The least and the largest of strings are kept the same way (`X_Min_Element`, `X_Max_Element`), by one comparison of
  each element with the kept one in `Parse` (`Kaitai.Byte_Arrays.Compare`, strictly less or greater, so the first of
  equal strings stays). They are generated only in encodings whose byte order is the order of the characters (ASCII,
  UTF-8, ISO-8859-1), the rule of the comparison `a < b`; a string in another encoding, as UTF-16, is rejected with
  a message that names the encoding. In UTF-8 the order of the bytes is the order of the code points, which is what Python
  compares (U+FFFF is below U+10000), where Java compares UTF-16 units and puts U+10000 below U+FFFF. `.min` and `.max` of
  bytes and of structures stay rejected.
- An element kept has `Valid` (and `Belongs_To`) in the `Valid` and `Belongs_To` of the record if the field has at least
  that many elements; the components are set to their defaults at the start of `Parse`, so the ones that are not reached
  are not left undefined.
- A value instance that is only the name of a repeated field (`value: items`) has no accessor of its own: the accessors of
  the field are its accessors, and `x.first` through it is the same as `items.first`. A value instance that is the first
  or last element of a repetition of structures returns the record, with the postcondition that it is valid.
- An element with a number from `x[_index - 1]` stays rejected as before.

## Expressions

Integer expressions are computed in `S64`. Every operand is converted to it,
and a `u8` that does not fit makes the expression undefined.

| In the description | In Ada |
|---|---|
| `a + b`, `a - b` | `A + B`, `A - B`, defined if `Add_OK (A, B)`, `Subtract_OK (A, B)` |
| `a * b` | `Multiply (A, B)`, defined if `Multiply_OK (A, B)` |
| `a / b`, `a % b` | `Divide (A, B)`, `Modulo (A, B)`, defined if `Divide_OK (A, B)`, `Modulo_OK (B)` |
| `-a` | `-A`, defined if `Negate_OK (A)` |
| `a & b`, `a \| b`, `a ^ b` | `Bit_And (A, B)`, `Bit_Or (A, B)`, `Bit_Xor (A, B)` |
| `a << b`, `a >> b` | `Bit_Shift_Left (A, B)`, `Bit_Shift_Right (A, B)`, defined if `Shift_OK (B)` |
| comparisons, `and`, `or`, `not` | `=`, `/=`, `<`, …, `and then`, `or else`, `not` |
| `c ? a : b` | `(if C then A else B)` |
| `foo::bar` | the integer of the literal |
| a field of this type | `This.X`, converted |
| a field `x.y` of a nested value | `Foo_Type.Y (This.X)`, defined if `Foo_Type.Valid (This.X)` |
| bytes `==`, `<` | `Byte_Arrays.Equal`, `Byte_Arrays.Compare` |
| `s.length` | `Strings.Character_Count (Buffer, S, Encoding)`; the size of the slice for an encoding of one byte per character |
| `x.size` of a repetition | `X_Count` |
| `_io.size`, `_io.pos`, `_io.eof` | `Size (S)`, `Pos (S)`, `Is_EOF (S)`; in a value instance of the stream that `Parse` left (see "`_io` in a value instance") |
| `sizeof<t>`, `_sizeof`, `x._sizeof` | the size in bytes, a constant of the compiler; a begun byte counts as a whole one, and a type or value of dynamic size is an error of the compiler, as in the other targets |

An integer above the largest S64, up to 2**64-1, is not an S64 and takes part in no arithmetic. It is accepted as an
operand of a comparison with an unsigned integer field (`u1` .. `u8`, `bN`) or with another literal, and the
comparison is made in `U64`: `This.Uint64 /= Kaitai.Types.U64 (18446744073709551615)`. The field is not converted to
`S64`, so the comparison needs no condition that it fits, and it is true or false for every value of the field, also
`valid` with `eq`, `min`, `max`, `any-of` and `range`. Compared with a signed value or an expression, such a literal is
rejected. A value instance that is such a literal is a function that returns `U64`; it cannot be used in other
expressions.

Every expression has a condition under which it is defined, the conjunction
of what the table names for its parts, in the order of evaluation and joined
by `and then`. Where an expression is used in `Parse`, the parser asks first:

```ada
if Subtract_OK (S64 (This.Len_Name), 3) then
   Read_Bytes (S, To_Size (S64 (This.Len_Name) - 3), This.Name);
else
   Fail (S, Arithmetic_Error);
end if;
```

A condition that is always true is left out together with the `if`.

### Masks and shifts

What the provers know about an expression that is not asked first is what its parts say about themselves. The functions
of `Kaitai.Arithmetic` state the bounds that the bit operations keep, so that a sum of masked and shifted bytes is proven
without a question:

| Function | Postcondition |
|---|---|
| `Bit_And (A, B)` | `0 .. A` if `A >= 0`, and `0 .. B` if `B >= 0` |
| `Bit_Or (A, B)` | for `A >= 0` and `B >= 0`: not below `A` or `B`, and `Bit_Or (A, B) - A <= B` |
| `Bit_Xor (A, B)` | for `A >= 0` and `B >= 0`: not negative, and `Bit_Xor (A, B) - A <= B` |
| `Bit_Shift_Right (A, N)` | `0 .. A` if `A >= 0`, and `A .. -1` otherwise |

`(b & 0xF0) >> 4` of a `u1` is therefore in `0 .. 240` for the prover, and `digit * 10_000_000` and the sum of eight such
products are in `S64` (`compiler/diff-formats/x_mask_shift.ksy`, which is the value of a packed decimal number as the
test format `bcd_user_type_be` computes it). Without these postconditions 42 of the 151 checks of that expression did
not prove at `--level=1 --timeout=5`.

`a << n` with a literal `n` of at most 62 and an operand whose known range stays in `S64` after the shift is generated
as `Multiply (A, 2**N)`: no bit is lost then, the result is the same, and the provers know a product but not a shift
to the left. `Bit_Shift_Left (A, N)` is generated where the range does not settle it; it has no postcondition, because
the bound of a shift by a distance that is not known needs a power of two with a variable exponent, which the provers
do not handle.

Measured: asking first costs about 20 instructions per record with two
expressions on x86-64, and about 105 on a Cortex-M4 if a product has an
operand wider than 32 bits. Carrying a validity flag along with the value or
passing a flag through procedures costs the same. The compiler drops the
questions that the types answer.

### Casts

`x.as<t>` tells the compiler the type of a value and changes nothing else: the Python target returns the value itself,
and so does this one wherever the value already has the type.

- An integer cast to an integer type is itself, if the range that the translator knows for it lies within the type
  (`(a + 1).as<s2>` of a `u1`). Where it may not, the cast is rejected: Python keeps the value, the targets that
  convert cut it. A boolean, bytes or a string cast to its own kind is itself.
- A value of a type cast to that type is itself, `head.as<item>`; a value of one type cast to another is rejected, since a
  record of one type is not one of another.
- The field of a `switch-on` cast to the type of one of its cases is that case: `Body_As_<Case> (X)`, defined where
  `Body_Case (X) in Body_Is_<Case>`. Where the field is another case, or no case, the expression has no value, as an
  expression with an `if` that does not hold has none. The other targets do not agree: Python returns the object of the
  case that the value is, so that `x.body.as<q>.n` is the member `n` of a `p`, Java raises a `ClassCastException`, C++
  reads the bytes of one as the other. The one definition that is the same for every input is that the cast has a value
  where it is right (`compiler/diff-formats/x_cast_wrong.ksy`, a known difference of `scripts/diff-python.sh`). A switch
  with several cases of the type, or with none, or whose cases are all integers, is rejected with a message that names
  it.
- A value instance that is a value of a type is not copied to a heap, and its accessor does not parse it again if `Parse`
  has it. It is a function that returns the value `T` where `Parse` holds it (a field, a kept element, a case of a switch
  of such a value, another value instance), with the postcondition `Valid`, and `Belongs_To` where the value is a
  component of `This`. For a case of the switch of a nested value, `Belongs_To` of the result is not part of the
  contract (the private part of the other type is not visible), and the caller asks it. A value instance that is a
  parse instance that `Parse` does not hold (`header_casted: header.as<foo>`) is a procedure of the shape of the instance
  itself and parses at every call, as the instance does.
- A cast of a list that is made of values (`[one, two].as<bytes>`) makes bytes when it is asked for ("Made from
  fields"); the bytes of the instance are not a slice of the buffer then.

### Floating-point numbers

An expression with a float is computed in `Kaitai.Floats.F64`, a 64-bit float, whatever the operands were read as. An
`f4` is widened to it (`From_F32`), an integer next to a float is converted to it (`From_S64`: the nearest `F64`, and
the one with the even mantissa if two are equally near, which is what Python and Java do), and the result is an `F64`.
An unsigned 64-bit field above 2**63-1 next to a float makes the expression undefined, because `From_S64` takes an
`S64`; the other targets convert it.
The operations are those of `Kaitai.Float_Arithmetic`:

| In the description | In Ada |
|---|---|
| `1.5`, `-2.7` | `1.5`, `-2.7`; a literal that no `F64` holds (`1.0e400`, `1.0e-400`) is an error of the compiler |
| a field `f4`, `f8` | `From_F32 (To_F32 (This.X))`, `To_F64 (This.X)`, defined if `Floats.Is_Finite (This.X)` |
| `a + b`, `a - b`, `a * b` | `Add (A, B)`, `Subtract (A, B)`, `Multiply (A, B)`, defined if `Add_OK (A, B)`, `Subtract_OK (A, B)`, `Multiply_OK (A, B)` |
| `-a` | `-A` |
| the six comparisons | `=`, `/=`, `<`, `<=`, `>`, `>=` on two `F64`; an integer operand is converted first |
| `c ? a : b` | `(if C then A else B)`; if one branch is an integer it is converted |
| `a.to_i` | `Truncate (A)`, defined if `Truncate_OK (A)`: the places after the point are cut off, so the `to_i` of -2.7 is -2 and that of 1.9 is 1 |
| `a / b`, `a % b`, and `<<`, `&` and the like on a float | rejected |

An expression is defined only if its result is finite. A result that would be infinity, as in `1e200 * 1e200`, makes
the expression undefined, as an integer that does not fit makes one undefined: the function `Has_X` of a value
instance is false, and `Parse` fails with `Arithmetic_Error` where it needs the value. A field that is infinity or
not-a-number is read and kept (the accessor `X_Bits` gives its bits), but an expression that uses it is undefined,
because `X` has the precondition `Is_Finite`; that is why every use of a float field adds `Is_Finite (This.X)` to the
condition. Underflow is not an error: a result too small for a normal number is a denormal number or zero. There is
no division, and so no division by zero: the quotient of two floats is finite only under a condition that GNATprove
does not prove at level 1 with a margin that a loaded machine can rely on (a first version of it was proven only when the machine was idle), so `/` of floats is rejected with a message that says so.

The compiler asks `Add_OK`, `Multiply_OK` and `Truncate_OK` only where the sizes that it knows do not answer. It tracks
an upper bound of the magnitude of every part of an expression: a literal is its own bound, an `f4` is at most
3.4028234663852886E+38, an integer at most 2**63, an `f8` is only known to be finite, and the bound of a sum or a product
follows from those of its operands. A sum is not asked about if both operands are at most 2**1022 in magnitude, a product if
one operand is at most 1 or both are at most 2**200, a `to_i` if the number is below 2**63. So `celsius + 273.15` and
`(celsius + 0.5) * fraction - 2.0` with `f4` fields ask nothing but `Is_Finite`, while
`gain * gain` with an `f8` field asks `Multiply_OK`:

```ada
function Has_Blend (This : T) return Boolean
is (Kaitai.Floats.Is_Finite (This.Celsius) and then Kaitai.Floats.Is_Finite (This.Fraction));

function Has_Gain_Squared (This : T) return Boolean
is (Kaitai.Floats.Is_Finite (This.Gain)
    and then Kaitai.Float_Arithmetic.Multiply_OK (Kaitai.Floats.To_F64 (This.Gain), Kaitai.Floats.To_F64 (This.Gain)));
```

(This is `examples/float_reading`.) The prover shows the questions that are left out from the types alone: `From_F32` and
`From_S64` return subtypes with the bounds above, and `Add`, `Multiply` have `L op R` as their postcondition. The
`_OK` functions are stricter than the exact condition for operands of immense magnitude, because the exact conditions
are not proven at level 1; `Kaitai.Float_Arithmetic` says for each where. They accept every operation whose operands are
at most 2**500 (about 3.3E150) in magnitude. An operation that has an operand above that may be refused although its
result is finite, for example `1E160 * 1E150`, or a sum of two numbers of the same sign of which one is above 2**1022
(about 4.5E307).

An expression with more than eight operations on floats (`+`, `-`, `*`, `to_i`; the value instances that it uses
count, they are written into it) is rejected with a message that says so (`compiler/rejected/float_long_chain.ksy`). The
translation of a chain of operations grows with the square of their number, because every question that is asked
repeats the operations below it, and the proof grows with it: at `--level=1`, in one run for each length, a sum of `f4`
fields with 7 operations was proved and one with 11 was not (4 checks), a product of `f4` fields with 15 operations
was proved and one with 23 was not (5 checks), and sums and products of `f8` fields, where every operation is asked
about, were proved up to 23; a chain of 31 `f4` in a condition gives a line that is longer than the compiler of Ada takes (32766
characters). A product of eight `f4` fields was not proved in two runs (3 checks) while products were not asked about
below 2**500; with the limit at 2**200, so that from the third factor on each product is asked about, products of up to
15 operations were.

A `valid` on a float field compares as the other targets do, also for the values that expressions cannot use. A
not-a-number is not at least and not at most anything, so it fails `min` and `max` (`Validation_Less_Than` if `min` or
`range` comes first, else `Validation_Greater_Than`); plus infinity fails `max`, minus infinity fails `min`; `eq` and
`any-of` fail for every infinity and not-a-number. `valid: expr` is an expression like the others: a float that is not
finite makes it undefined, and `Parse` fails with `Arithmetic_Error`. The comparison with the limits is in `F64`, and
it is made by a function of its own (see "Float steps of a procedure" below):

```ada
function Eval_Fraction_Min (This : T) return Boolean is
begin
   return
     (if not Kaitai.Floats.Is_Finite (This.Fraction) then This.Fraction /= 16#7F80_0000#
      else Kaitai.Float_Arithmetic.From_F32 (Kaitai.Floats.To_F32 (This.Fraction)) < 0.0);
end Eval_Fraction_Min;
```

It tells whether the check fails, and `Parse` fails with `Validation_Less_Than` if it does.

A value instance of float type is a function that returns `Kaitai.Floats.F64` (`Has_X` as for integers). The type
of an instance in the description is not looked at: `f4` or `f8`, the result is an `F64`. A float is not an argument
of a type, a parameter, or the value of a nested instance (`child.x` of a float instance); those are rejected. Floats
are written by `--read-write` as before, as their bits.

### Float steps of a procedure

An expression with a float that a procedure evaluates is not written into the procedure. This holds for every place
where a procedure with a stream contract evaluates an expression: `if`, `size`, `repeat-expr`, `repeat-until`, `valid`
(the limits and `expr`), `pos`, `switch-on`, the arguments of a type and the byte order of a calculated endianness,
in `Parse`, in the procedure that parses one element of a cursor, in the procedures of instances with a position and in
`Write`. Each such expression, a "float step", is a subprogram of its own in the body of the package, declared before
`Parse` with `Global => null` and without a postcondition. If the expression is defined only under conditions (the
`Is_Finite` and `_OK` questions above) the subprogram is a procedure that tells whether the expression is defined and
what its value is, and the procedure that evaluates it branches on the two:

```ada
procedure Eval_Label_Size
  (This : T; Eval_Defined : out Boolean; Eval_Result : out Kaitai.Types.S64)
with Global => null;

...
Eval_Label_Size (This, Eval_Defined, Eval_Value);
if Eval_Defined then
   Kaitai.Streams.Read_Bytes (S, Kaitai.Types.To_Size (Eval_Value), This.Label);
else
   Kaitai.Streams.Fail (S, Kaitai.Types.Arithmetic_Error);
end if;
```

(This is `examples/float_steps`.) If the expression has no such condition, as the limits of `valid` on a float field, the
subprogram is a function that returns the value. The three variables are declared once in each procedure and shared by
its steps, which is what the prover takes best. The element of a repetition of a type that `_` stands for is a
parameter `Item`, with the precondition that it is valid, and `_index` is a parameter `Index`.

For `Parse` a call of such a subprogram is a call of a subprogram without a contract, whose results can be anything,
so the bit and float operations of the step are not in the context of the checks that follow, and GNATprove proves the
subprogram of each step by itself, with one to five checks. A float expression that is written into `Parse` is in the
context of every later check, and at `--level=1`, where each prover has a second for a check, the provers reach their
time limit on checks that have nothing to do with floats (`Kaitai.Streams.Is_Valid (S, Buffer)` in the postcondition,
the precondition of the next `Read_...`). Checks that were not proved in each of three runs without the cache, on
descriptions with `if`, `size`, `repeat-expr`, `valid: expr` and `repeat-until` in turn, the float steps written into
`Parse` and as subprograms:

| Float steps in `Parse` | written into `Parse` | subprograms |
|---|---|---|
| 4 | 0, 0, 0 | 0, 0, 0 |
| 4, of other kinds (`repeat-until`, `valid: expr`, `size`, `if`) | 2, 2, 2 | 0, 0, 0 |
| 8 | 6, 6, 7 | 0, 0, 0 |
| 16 | 33, 32, 32 | 4, 2, 2 |

The 16 steps are more than a `Parse` of this kind proves at all: the same description with integers instead of floats
(`u4` for `f4`, `l * 2` for `(l * 2.0).to_i`, every step inline, no floats) has 3, 3, 3 checks that are not proved, so
it is the size of `Parse` that sets the limit there, not the floats. The example `float_steps` has nine steps in one
`Parse` and proves completely in each of three runs.

What a step costs in executed instructions, per `Parse` (x86-64 under Valgrind, `-O2 -gnatn`, checks left out; Cortex-M4
`light-stm32f4`, same switches, in Renode), with the expressions written into `Parse` and as subprograms:

| `Parse` of | x86-64 | Cortex-M4 |
|---|---|---|
| 4 steps of other kinds (see above) | 396, 400 | 1280.1, 1280.1 |
| 8 steps, five kinds in turn | 718, 715 | 4189.1, 4195.1 |
| `float_steps` (9 steps) | 659, 674 | 3684.1, 3695.1 |

The compiler inlines the subprograms (they are not in the executable). Two shapes that were measured and not taken: two
functions, one for the condition and one for the value, which evaluate the condition twice (`float_steps` with three steps more: 811 instructions written into `Parse`, 915 with the functions, and 4040.1 and 4603.1 on
the Cortex-M4); and a function
that returns a record of both, which is returned in memory (the four steps of other kinds: 396 and 530, 1280.1 and 2266.0). A variable for each
step instead of the three shared ones was not taken either: `float_steps` with three steps more was not proved
with it in three runs, and was with the three shared variables in two of three.

The names are `Eval_`, the field and the kind of the step (`If`, `Size`, `Count`, `Until`, `Min`, `Max`, `Valid`,
`Pos`, `On`, `Order`, `Arg`), numbered if there are several; the description cannot have a field whose name begins with
`Eval_` (it becomes `Eval_X_Field`). They are in the body and not in the interface. An expression that is the same in
`Parse` and in `Write` has one subprogram.

An expression stays where it is if it uses the buffer (an element of a repetition of floats, `samples[0]`), the stream
(`_io.pos`) or a variable of the procedure other than `_` and `_index` of the loop that is being parsed, and so does
the expression of a value instance (`Has_X`, `X`), which is an expression function.

## Instances

An instance with a value is a function. If its expression is not always
defined, a second function tells whether it is, and is the precondition:

```ada
function Has_Total (This : T) return Boolean
with Pre => Valid (This);

function Total (This : T) return S64
with Pre => Valid (This) and then Has_Total (This);
```

The value is computed whenever it is asked for.

An instance with a position is parsed when it is asked for and is not kept
in `This`. For that, `T` keeps the stream as it was when `Parse` began. The
accessor is a procedure, because it reads from the buffer:

```ada
procedure First_Entry (This : T; Buffer : Bytes; Result : out Entry_Type.T; Outcome : out Status_Kind)
with
  Pre  => Valid (This) and then Belongs_To (This, Buffer),
  Post => Entry_Type.Valid (Result) = (Outcome = Success) and then Entry_Type.Belongs_To (Result, Buffer);
```

Asking twice parses twice. The caller keeps the result if it needs it again.

`io: _root._io` on an instance of the top-level type is the stream of that type, so the instance is one without `io`:
it reads from `This.Io`, the stream that `Parse` was given. In every type under the top-level type it is a stream
over the whole buffer, `Open (Buffer)` (the entries of a table that say where in the file their data is:
`game/quake_pak`, `archive/android_dto`, `filesystem/gpt_partition_table`), and `_root._io.size` is `Buffer'Length`
in every type. That is what the other targets give where the top-level value was parsed from a stream over the whole
buffer, which is what the generated code assumes of `_root._io` in the types under the top-level type. Two uses are
rejected, because the buffer of the type is not the input there
and the other targets read something else (measured with `scripts/diff-python.sh` before the check existed: the
bytes of the wrong buffer, without an error):

- a type that is read from the processed bytes of a field (`process` with a `type`), or a type under it: its `Buffer`
  is the storage of the processed bytes (`compiler/rejected/root_io_processed.ksy`);
- a type of an imported description: `_root` is the top-level value of that description, which is the field of the
  importing type, and `_root._io` is the stream that the field is read from, a part of the input
  (`compiler/rejected/root_io_imported.ksy`). The imported description is generated on its own as before; the
  description that imports it is rejected.

With `--read-write`, an instance with `io: _root._io` in a type under the top-level type, and one that reads the
window of a field (`io: x._io`, `io: _root.x._io`), is written by a pass of its own (see "Writing", "Instances that
read the stream of the top-level value or the window of a field"). A description with an instance that has any other
`io`, or with one that the pass does not reach, is rejected: `Write` does not write such an instance, and the bytes
that only the instance reads would be missing in the output (see "Writing", "Not written").

A position at or beyond the end of the data is not an error in the other targets, only a read from it is (`seek` is not
checked there, and `read_bytes (0)` and a type that reads nothing succeed). The procedure of an instance that can read
nothing (a `size` that is not a positive literal, `size-eos`, a type whose fields can all be absent) puts the stream
there with `Kaitai.Streams.Seek_Or_End (L, Position)`, which goes to the end if the position is beyond it and fails only
if it is negative, where the other targets raise an error. A read from the end fails with `End_Of_Stream` as before.
An instance that certainly reads something (an integer, a `size` that is a positive literal, a type with a field that is
always there) keeps `Seek`, which fails at once: the read would fail at the same place with the same reason. The
instance that `Parse` keeps (see below) and the `X_Open` of an instance in a cycle follow the same rule, and so does a
kept instance with `repeat`, whose count may be zero. Measured on the procedure of an instance with `size: len`
(Valgrind, `-O2 -gnatn`, checks left out, instructions per call): 60 with `Seek` and 60 with `Seek_Or_End` for a `pos`
that is a `u2`, 67 and 65 for one that is an `s2`; an instance that reads something has the same code as before.
(`compiler/diff-formats/x_inst_beyond.ksy`, `x_inst_beyond_neg.ksy`.)

`Seek_Or_End` leaves the stream at its end, where the other targets leave it at the position that was asked for. That
is the same for everything but `_io.pos`. An instance whose type, or a type that is read in the same stream within it,
asks `_io.pos` therefore keeps `Seek` also where it can read nothing, and fails beyond the end of the data where the
other targets succeed: a failure rather than another number (`compiler/diff-formats/x_inst_beyond_pos.ksy`, the known
difference `position-beyond-end-observed` of `scripts/diff-python.sh`).

#### The window of a field as `io`

`io: X._io` and `io: _root.X._io` read an instance from the stream that the field `X` of a type was parsed from, that
is, from the bytes that `size` or `size-eos` cut for it. The value does not know its stream here, so the window is
kept: the type that has the field has a component and a function `X_Window (This) return Slice`, which `Parse` fills
with `Rest (Sub)` right after it opens the substream of the field. The procedure of the instance opens its stream over
that window, `Open (Buffer, Window)`, and `pos` counts from its start, as in the other targets.

- If the instance is in the type that has the field (`io: X._io`), the procedure takes the window from `This`.
- If the field is of the root (`io: _root.X._io`) and the instance is in another type, the root is parsed after the
  type of the instance (the entries come before the pool that holds their names), so the window cannot be in the
  value of the instance. The procedure takes it as an argument, `Root_X_Window`, with the precondition
  `Within (Root_X_Window, Buffer)`, and the caller gives it `X_Window` of the root:

```ada
Entry_Type.Name (Item, Buffer, Pool_Window (Root), Text, Outcome);
```

  `Belongs_To` of the type that has the field includes `Within (This.X_Window, Buffer)`, so that a caller that has
  `Belongs_To (Root, Buffer)` can satisfy the precondition.

The kept window costs 16 bytes in the record of the type (two lengths); a `Stream` would cost 32. The alternative of
deriving the window again at every access by parsing what comes before the field was measured: for
`instance_io_user` a name costs about 400 instructions with the kept window, and 24,000 (100 entries) or 71,000 (300
entries) when the root is parsed again, growing with the number of entries (valgrind, `-O2`). Only the field of a type
with `size` or `size-eos`, without `if` and `repeat`, whose type does not contain the type of the field, has a window;
an `io` of `_parent`, of an element, of an instance or of an expression, `_io` in an expression of such an instance, an
instance with `repeat`, and a value instance that is such an instance with a window of another type are rejected with
a message (`compiler/rejected/io_*.ksy`). Examples: `examples/string_table`,
`compiler/diff-formats/x_io_window.ksy` (the window of two levels, an own window, an empty one and ones that end
inside a value).

### An instance that an expression of the `seq` needs

An instance with a position that an expression of the `seq` needs (a `size`, a
`repeat-expr`, a `repeat-until`, an `if`, a `valid`, a `switch-on`, an argument
of a type, a value instance that uses it, another such instance) is not a
procedure. `Parse` reads it once, at the place where an expression first needs
it, and keeps it in `T`, as the other targets do, where the expression is what
triggers the read. Its accessor is a function that returns the kept value:

```ada
function Header (This : T) return Header_Obj_Type.T
with Pre => Valid (This), Post => Header_Obj_Type.Valid (Header'Result);
```

The value is read from a copy of the stream, so that `Parse` stays where it
was, and the copy is joined to the stream afterwards (`Kaitai.Streams.Join`):
if the instance cannot be read, or its `valid` does not hold, the stream fails
with that reason, and `Parse` fails. `Valid (This)` includes the validity of
the kept value, and `Belongs_To` what it refers to.

- `_io.pos` and `_io.eof` in the expressions of such an instance are the
  position and end of the stream at the place of the first use, as in the other
  targets: for `pos: _io.pos + 12` in the `repeat-until` of a field, the
  position after the first element. (In an instance that no expression of the
  `seq` needs they stay rejected, since the accessor would have to guess where
  the stream is when it is first asked.)
- The first use comes before the field is read (in `if`, `size`, `repeat-expr`,
  arguments, `switch-on`), after the first element (`repeat-until`) or after
  the field (`valid`). An instance that the `if` of a field first needs is read
  before the condition is evaluated.
- An instance whose position does not depend on `_io.pos` or `_io.eof` and that
  is first needed by a `repeat-until` or a `valid` is read before the loop, or
  before the check. That differs from the other targets only if two things fail
  in one input, the field and the instance: they report the field, `Parse`
  reports the instance. An instance that does depend on them and is first
  needed by a `repeat-until` is read inside the loop, in the first turn, and
  `T` has a component `Has_X` that tells that it has been read: one test per
  turn.
- The accessor is a function, so every kept instance must be read on every way
  through `Parse`. An instance whose first use is where it may not be
  evaluated (an expression of a field that has an `if`, of each element of a
  repetition, or in some case of a `switch-on`) is rejected with a message that
  says so, unless an earlier use certainly reads it; so is an instance that
  needs a field that is read at the same place or after its first use, one with
  `if`, `repeat`, `process`, a float, or an `io` other than `_root._io`, and one
  whose `valid` or `pos` needs `_io.pos` where it would be taken after the field.
- A value instance that uses a kept instance is an expression function of the
  kept values, and can be used in `Parse`.
- `Write` writes the instance at its position, from its value, before the
  instances that `Parse` does not keep (see "Parse instances" under Writing).
  With `--read-write`, an instance whose position depends on `_io.pos` or
  `_io.eof` (itself, or through an instance or a value instance that it needs)
  has the component `X_At` in `T`, the position of the stream where `Parse` read
  it (`Kaitai.Streams.Pos` of the copy, after the move), and `Write` writes it
  there; the component is not generated without the option. Where `Write`
  cannot write the instance (an `io` other than the stream of the type, a
  position that depends on `_io.size` in a type that keeps no stream, a type
  with bit fields that is not the top-level type, a type in a cycle of types, a
  type of the instance that writes bytes that it does not read), the type is
  rejected with `--read-write`: what was written would not agree with the
  count, size or condition that was computed from the instance.

Cost: one read of the instance per `Parse`, and a copy of the stream (a few
words) for it; in the loop a test of `Has_X` per element. Measured with
hand-written models of the generated code (`bench/src/bench_inst_*_d2`): a
header that is needed by a count and an end condition is 54 % (x86-64) and 61 %
(Cortex-M4) cheaper per record than parsing it at every use, and the accessor
costs 0 to 3 instructions instead of 70 to 96. `T` grows by the kept value:
4 to 32 bytes in the models.

### An instance with `repeat`

An instance with `pos` and `repeat` is, in the other targets, a property that reads all its elements when it is first
asked for and keeps them (`self._m_entries = []`, a loop with `append`, then the stream is put back where it was), and
that raises where an element cannot be read or fails its `valid`. There are two cases here, as for an instance of a
single value.

**An instance that no expression of the `seq` needs** is a procedure that reads at every call, as the instance of a single value is
(see above). It checks all its elements, as `Parse` checks the elements of a field, and gives the position of the first:

```ada
procedure Entries (This : T; Buffer : Bytes; Position : out Entries_Cursor; Outcome : out Status_Kind)
with
  Pre  => Valid (This) and then Belongs_To (This, Buffer),
  Post => Belongs_To (Position, Buffer) and then (if Outcome /= Success then not Has_Element (Position));
```

`Position` is the cursor of a repeated field (see "Other elements"): `Remaining (Position)` is the number of elements,
`Has_Element` and `Next (This, Buffer, Position, Element)` go through them, and `Element` is the same as for a field:
a slice for bytes and strings, the record of the structure. `Outcome` is the status of the stream after the loop: the
reason why an element could not be read or does not satisfy its `valid` or `contents`, or `Success`. If it is not
`Success`, `Position` has no element, so a caller that does not look at it does not go through elements that were not
checked. The elements are parsed again by `Next`, and a caller must check that each is valid, as for a field. There is no
`Get_X` and no `X_Count`: the count is evaluated by the procedure, which may fail, and an access by number would parse
the elements before it at every call (measured for fields in `bench/src/rep_use`: `Get_Items` costs about 160 + 118 per
element before the one asked for, `Next` 118 per element in all). The loops are those of `Parse` (the same text, with the
count in a local variable, and the stream a copy of `This.Io` or `Open (Buffer)`), so the same bounds hold: a count that
comes from the data with elements that may read nothing ends at the first element that reads nothing, `eos` and `until`
are bounded by the bytes that are left, and the cost of a call is the number of elements that the data hold. An
instance that has an `if` has `Has_X (This)` as a precondition, as an instance of a single value has.

A position beyond the end of the data is not an error in the other targets, only a read from it is (`seek` is not
checked, and `read_bytes (0)` and a loop that reads nothing succeed there). The procedure puts the stream at the end then
(`Length'Min (pos, Size (S))`), so that a read fails with `End_Of_Stream` and a repetition that reads nothing succeeds, as
there. A negative position fails in the other targets (`seek` raises) and here it is the end of the data too, which
differs where nothing is read. (An instance of a single value that can read nothing, `size: 0` at such a position,
succeeds as well; there a negative position fails, as in the other targets.)

**An instance that an expression of the `seq` needs** is read by `Parse` where it is first needed and kept in `This` (see
above). With `repeat` it is kept if its elements are integers, enumerations or booleans of a fixed size and the repetition is
`repeat-expr` or `repeat-eos`: `T` holds the slice of the buffer that has them (`valid` of each element is checked as it
is read, with a failure ending `Parse`), and the accessors are those of a repeated field of such elements,
`X_Count (This)` and `X (This, Buffer, Index)`. `inst.size` is `X_Count`. The instance that is kept and has `repeat-until`, or
elements that are not of a fixed size, is rejected with a message that names it: its elements would have to be kept as
a cursor in `T`, and no description needs it. An unkept instance whose elements are integers of a fixed size is rejected
too: the cursor does not hold integers, and a slice has no place in `This` for an instance that `Parse` does not read.

An instance whose own expressions (`repeat-expr`, `repeat-until`, `valid`, an argument or a size) name the instance
itself is rejected: the other targets evaluate the property while the list is being built, with the elements up to the
current one, and here the instance is whole.

### `_io` in a value instance

In a value instance `_io.size`, `_io.pos` and `_io.eof` are those of the stream of the type. The accessor is called
after `Parse`, so that stream is no longer there. The record of a type that has such an instance holds a copy of the stream as
it was when `Parse` was done (`Io_End`, set before `Is_Valid`), and the accessors ask it: `Size (This.Io_End)`,
`Pos (This.Io_End)`, `Is_EOF (This.Io_End)`. The other targets take the stream of the object (Python: `self._io`) and
ask it when the instance is first used, which is after the parse for a type that nothing in its own `seq` asks them in
(a value instance is computed once and kept by Python, Java and C++ at the first use).

Two cases would give another number than the other targets and are rejected, with a message that names the instance:

- `_io.pos` and `_io.eof` of a type that is also read in the stream of its parent (a field or parse instance without
  `size`, also as a case of a `switch-on`). The stream is that of the parent, and the other targets ask it where the
  parent has got to when the instance is first used; a copy cannot know that. A type with `size` or `size-eos`, and the
  top-level type, have a stream of their own. `_io.size` is the size of the whole stream everywhere and is always
  accepted.
- `_io.pos` and `_io.eof` of a value instance (or of one that it uses) that an expression of the `seq` or of a parse
  instance of the same type uses. The other targets keep the value of the first use, in the middle of the parse, and the
  accessor would give the end of it. An instance that only other types use is accepted: they ask it after the parse.

`(c ? a : b)._io` stays rejected (`expr_io_ternary`): the two fields are of different types, so the conditional has no
type in Ada, and a stream is not a value that the generated code passes around. `a._io.size` of a field is accepted as
before, in every expression.

The copy is five words. A record of three components (`Io_Size`, `Io_Pos`, `Io_Eof`, set at the end of `Parse`) was
measured as the other design: it needs 24 bytes against 40, but `Parse` of a type of two `u2` with the three instances
takes 113 instructions against 68 for the copy (62 without any instance), and an accessor takes the same 13 in both.
`compiler/diff-formats/x_io_value.ksy` holds all of it, as substreams of a type, of the top-level type, with bits, with
`if` and with an instance of a nested value.

## Parameters

The parameters of a type that are integers, booleans or enumerations are
parameters of its `Parse`, after the stream, and are kept in
`T`, where instances and repetitions find them again. Each has an accessor.

A parameter of another type (a string, bytes, a user type, an array, a
stream) is not a parameter of `Parse`. The type gets what it uses of the
value as a value from outside, as described in the next section: a parameter
`hdr` of a user type that the type uses as `hdr.width` becomes the integer
`Hdr_Width`, which the caller computes from the argument it gives for `hdr`.
A parameter that the type uses as a whole value is rejected with an error
that names it, as long as no rule below keeps it.

### A parameter of a user type that is used as a whole

A parameter of a user type, or of the type `struct` that the type casts to one
(`hw_param.as<hello_world>`), that the type uses as a whole value (its bare
name, or the name cast to the type, for example in a value instance
`value: hw_param.as<hello_world>`) is kept in the record: `Parse` takes it as
a parameter `B : Block_Type.T`, after the integer parameters and before the values
from outside, copies it into `T`, and the accessor `B (This)` returns the copy.

```ada
procedure Parse (This : out T; Buffer : Bytes; S : in out Stream; B : Block_Type.T)
with Pre => Is_Valid (S, Buffer) and then (if OK (S) then Block_Type.Valid (B))
            and then Block_Type.Belongs_To (B, Buffer);
```

The value has to be valid where the stream has not failed (a field that failed
to parse is passed on like any other, and the callee reads nothing then), and
`Belongs_To` of the type includes `Belongs_To (This.B, Buffer)`. The argument is
the value of the caller as it is (`wrap(head)` passes `This.Head`; passing over
two levels, `outer(b)` calling `wrap(b)`, passes the copy of the middle type),
so a value that may not exist (a field with `if`, a case that the value is not)
or a field that is parsed later is rejected: the other targets do not fail where
the callee does not look at the argument, and there is no value to give.

A parameter that the type only reads members of (`hdr.width`) is not copied. The
copy costs the size of `T` of the parameter in the record, on the stack of the
caller, and in the instructions of the assignment; the integers that are read cost
nothing more than their own size. Measured with a parameter that has an
integer and a string of 3 bytes: the record of the callee is 24 bits when only
`b.tag` is read (reduced) and 272 bits when `b` is also kept; 100 parses of a
record with 200 such elements cost 829,256 instructions reduced and 908,970 with
the copy (about 10 % more). The model passes only what is read where that is
all there is, and copies where the whole value is needed. A parameter of the type
`struct` that is cast to two types, a parameter that is bytes or a string used as
a whole (a slice of the buffer that the callee would have to keep and check; for a
string also its encoding, which the parameter does not carry), and an argument
that may not exist are rejected with a message (`compiler/rejected/param_*.ksy`).
A parameter that is an array is reduced as before (`ns[0]`, `ns.size`);
`params_pass_array_*` need a value instance that is an array, which is rejected
on its own.

`enum_to_i_class_border_1` and `_2` contain each other only through a parameter
of a user type of which the type reads `parent.some_dog.to_i`. The parameter is
not a type of the Ada package (the callee gets the integer `Parent_Some_Dog`), so
the parameter is not an edge of the graph of types that contain each other, and
the two descriptions are no cycle. A value instance with `enum` is passed as an
S64 enumeration (`Parent_Some_Dog : S64`), like any value that is an enumeration.
Examples: `examples/shared_header`, `compiler/diff-formats/x_whole.ksy`, `imports_cast_to_imported2`.

## Processing

A field with `process` is kept as the bytes that are in the input. The
processing is undone when the field is asked for, into an array of the
caller, since a parser has no memory of its own:

```ada
function Secret_Raw (This : T) return Slice
with Pre => Valid (This);

procedure Secret (This : T; Buffer : Bytes; Target : in out Bytes; Last : out Length; Outcome : out Status_Kind);

procedure Packed
  (This : T; Buffer : Bytes; Storage : in out Bytes; Result : out Inner_Type.T; Outcome : out Status_Kind);
```

`Secret` is for a byte array: the result is `Target (Target'First .. Last)`.
`Packed` is for a field of a type: the bytes are processed into `Storage`
and the value is parsed from there, so that what it refers to lies in
`Storage`. Both report `Capacity_Exceeded` if the array is too small. The
bytes that `Secret_Raw` delivers are those after `terminator` and `pad-right`
were applied, as in the other targets.

| In the description | In the accessor |
|---|---|
| `xor(k)` with an integer | `Processing.Xor_One`; a key outside 0 .. 255 gives `Arithmetic_Error` |
| `xor(k)` with bytes, a field or a literal | `Processing.Xor_Many`, the key taken from `Buffer`; an empty key gives `Arithmetic_Error` |
| `rol(n)` | `Processing.Rotate_Left (…, n)` |
| `ror(n)` | `Processing.Rotate_Left (…, 8 - n)` |
| `zlib` | `Zlib.Inflate`; `Target_Full` is `Capacity_Exceeded`, `Corrupt` is `Illegal_Sequence` |

A value inside processed bytes is therefore parsed only when it is asked
for, and an error in it shows only then. `Parse` cannot use such a value;
the compiler rejects a description in which an expression, a `valid`, a
`switch-on` or another field depends on one. A process of a string, of a
field whose type depends on a value, and of a parse instance are rejected;
a repeated field with `process` is described below.

### A repeated field with `process`

In the other targets each element is cut from the input as raw bytes (`self._raw_bufs.append(read_bytes (5))`) and
the element of the list is its processed copy, or the structure parsed from it. Here every element is a copy of the
same few bytes that the processing would produce, and no element needs a buffer of its own: the cursor of the
repetition (see "Other elements") delivers the raw bytes, a slice of the input, and a procedure that has the name of the
field undoes the processing of *one* of them into an array that the caller gives, the same as for a field of a single
value. The caller uses one array for one element at a time and may reuse it for the next; an element that has to stay is
copied out of it, as a processed value has to be (the array is the caller's, not `This`'s).

```ada
procedure Next (This : T; Buffer : Bytes; Position : in out Bufs_Cursor; Element : out Slice);

procedure Bufs (This : T; Buffer : Bytes; Raw : Slice; Target : in out Bytes; Last : out Length; Outcome : out Status_Kind)
with Pre => Valid (This) and then Belongs_To (This, Buffer) and then Within (Raw, Buffer) and then Target'First >= 1;

procedure Blocks
  (This : T; Buffer : Bytes; Raw : Slice; Storage : in out Bytes; Result : out Block_Type.T; Outcome : out Status_Kind);
```

`Raw` is an element that `Next` or `Get_X` of the field delivered. `Parse` goes over the raw elements as it does over
those of a field of bytes (the loops, their bounds and the stop at an element that reads nothing are the same), and
does not process them, as for a field of a single value; so an error in the processing or in the structure shows when
the procedure is called. The keys and amounts of the processing are the same for every element: an expression that uses
`_index` or `_io` (`process_repeat_usertype_dynarg_*` are of this kind) is rejected. `Write` writes the raw bytes of the
elements, as it does for a field of a single value; the processed value is not written back, so `--read-write` of such
a field is generated and a round trip gives the input. `valid` on such a field, a use of an element in an expression
(`x[k]`, `x.first`) and a process of strings stay rejected. `x.size` is the number of elements.

One thing of a processed value an expression may use: a byte, `x[i]` of bytes
with `xor` or `rol`/`ror`. These work byte by byte, so the byte `i` is computed
from the byte `i` of the input (`Processing.Xor_Byte`, `Xor_Many_Byte`,
`Rotate_Byte`), in a constant number of instructions and without memory.
The index is checked against the size of the bytes and an integer key against
0 .. 255: outside of them the expression is undefined. The amount of a rotation
is taken modulo 8, as the accessor of the field takes it.
A value instance that is such a byte is an ordinary function; where Python
fails at `Parse` because the key is invalid, the instance is undefined here.
`zlib` and a custom process are rejected, as is every other use: the whole
processed value is an array that a parser does not have (`x == y`, `x.size`
of the processed bytes and the like, and the choice between a processed and an
unprocessed field, `c ? plain : processed`, which would be a value that is
the one or the other).

A custom process (`process: my_custom_fx(key, true)`) is undone by code that
is not generated; see "Foreign code". Its accessor has the same form as that
of `zlib`.

`examples/extras` shows this and the next two sections.

## Made bytes and strings

Most bytes and strings of a description are slices of the input. Some are made: `x.to_s` of an integer, `a + b` of
strings, an f-string, `s.reverse`, `[a, b, 0x4b].as<bytes>`. They have no place in the input, and a parser has no
memory of its own, so the library has what a value is made in. It is in two packages that need no heap, no secondary
stack and no exception, and that all of the proofs of the repository cover. The compiler uses them for the constants
and for the values made from fields that are described below, and this section is the contract that generated code
follows.

The interface for a made value, which the owner of the repository decided on after measuring three designs:

- An accessor of such a value is a procedure that takes the array it makes the value in, as the accessors of fields with
  `process` do (`Storage : in out Bytes; Last : out Length; Outcome : out Status_Kind`). The value is
  `Storage (Storage'First .. Last)`. An array that is too small gives `Capacity_Exceeded`, never an exception. The
  value is made at every call, as the value of a value instance is. `Parse` and the type stay as they are for a
  description that makes no value.
- Where the size follows from the description (the digits of a `u1`, a string of three characters), the accessor is
  also a function that returns a `Kaitai.Texts.Text (N)`, a bounded value of the capacity that the description gives.
  It needs no array of the caller and no `Outcome`.
- `Parse` makes a value that it needs itself (as a `size` or in an `if`) in a local array of a size that the
  description bounds.

### `Kaitai.Composing`

A value is written piece by piece to an array, `Work`. The part that is written is `Work (Work'First .. Last)`, and
every operation appends after `Last`. `OK` is sticky: an operation that finds it `False` does nothing, so the code for
a value is a flat list of appends and one test of `OK`. An append that does not fit changes neither `Work` nor `Last`
and sets `OK` to `False`. The postconditions say what was written: the bytes before `Last` are unchanged, and the
bytes appended are those of the source.

| In the description | Operation |
|---|---|
| a byte array literal or a computed byte | `Append_Bytes (Work, Last, Source, OK)` |
| a field or other slice of the input | `Append_Slice (Work, Last, Buffer, Item, OK)` |
| a string literal, one byte for each character | `Append_Literal (Work, Last, Literal, OK)` |
| `x.to_s` of an integer | `Append_Integer (Work, Last, Value, OK)`, `Decimal_Size (Value)` bytes |
| a part of the value made so far, once more | `Append_Copy (Work, Last, Item, OK)` |
| `s.reverse` | `Append_Slice`, then `Reverse_Characters (Work, Item)` on the part that was appended |

```ada
procedure Key (This : T; Buffer : Bytes; Storage : in out Bytes; Last : out Length; Outcome : out Status_Kind)
with Pre => Valid (This) and then Storage'First >= 1
is
   OK : Boolean := True;
begin
   Last := Storage'First - 1;
   Append_Literal (Storage, Last, "v", OK);
   Append_Integer (Storage, Last, S64 (Version (This)), OK);
   Append_Literal (Storage, Last, "-", OK);
   Append_Slice (Storage, Last, Buffer, Tag_Raw (This), OK);
   if not OK then
      Last := Storage'First - 1;
   end if;
   Outcome := (if OK then Success else Capacity_Exceeded);
end Key;
```

`Decimal_Size` and `Append_Integer` give what `to_s` gives in the other targets: the digits without leading zeros, a
`-` in front of a negative number and no `+`: `0` is `0`, -5 is `-5`, and the least `S64` is `-9223372036854775808`
(20 bytes; no value needs more). Python's `str` gives the same. `Append_Integer` writes the digits in place; formatting
with `Kaitai.Strings.Put_Integer` and appending the result takes 213 instead of 149 instructions per integer of eight
digits on x86-64.

`Reverse_Characters` reverses by characters (code points), as the Python, Java, JavaScript and Ruby targets do, not by
bytes as C++, Lua and PHP do, which make invalid UTF-8 of any text that is not ASCII. The string is ASCII or UTF-8.
It does not fail and does not raise on bytes that are not well formed UTF-8: every byte that is not a continuation
byte (`16#80# .. 16#BF#`) begins a unit that is that byte and the continuation bytes behind it, continuation bytes at
the start are a unit of their own, and the units are written in the opposite order, each with its bytes in order. For
a well formed string the units are the characters. A string in another encoding (UTF-16, UTF-32) is not covered
by this operation.

An accessor that makes a value in an array of its caller states `Storage'First >= 1` in its precondition, as the
accessors of fields with `process` do, and needs no more. An empty array can have any bounds, also a last index below
the first minus one (`Bytes (5 .. 1)`); the append operations take such an array: their precondition, `Is_Cursor (Work,
Last)`, and the room they report, `Room (Work, Last)`, are written with `Work'Length`, not with `Work'Last`, so that
nothing can be appended to it and an empty value fits. `Kaitai.Strings.To_UTF_8` and `Kaitai.Zlib.Decompress` ask for
`Target'Last >= Target'First - 1` in addition, because their postconditions say `Last in Target'First - 1 ..
Target'Last`.

The array that a made value is in holds copies of what was read from the input. If the input is personal data (and a
name, a date or a vendor string in a file often is, for instance in the sense of the GDPR), so is the array: erase it
when it is no longer needed and do not log it.

### `Kaitai.Texts`

`Text (Capacity)` is a byte array or a string of at most `Capacity` bytes as a value of its own: `Size` and
`Data (1 .. Size)`. One type serves both, as a `Slice` does: the description says whether a value is bytes or a string
and in which encoding, so the code picks `Kaitai.Byte_Arrays` or `Kaitai.Strings` for what depends on it. A function
that returns a `Text` of a constrained subtype (`subtype Key_Text is Text (24);`) needs neither heap nor secondary
stack, also on a light run-time library; one that returns an unconstrained `Text` would.

| Operation | |
|---|---|
| `Assign (Item, Source)`, `Assign (Item, Buffer, Slice)` | make `Item` hold the bytes of an array or a slice; they must fit |
| `Content (Item)` | the bytes as a `Slice` of `Item.Data`, for the operations of `Kaitai.Strings` and `Kaitai.Byte_Arrays` |
| `Left = Right` | the same bytes; the capacities may differ and the bytes after `Size` do not count |
| `Equal (Item, Bytes)`, `Equal (Item, Buffer, Slice)`, `Equal_Literal (Item, Literal)` | against bytes, a slice of the input and a literal |
| `Compare (Left, Right)` | the order of `Kaitai.Byte_Arrays.Compare` |

A comparison of a made value with another value needs no copy where the pieces are slices of the input or literals:
`a + b == c` is `Size (A) + Size (B) = Size (C)` and `Byte_Arrays.Equal_At` of each piece at its offset in `C`, which
is what the compiler generates for `==` and `!=` of such a value with a slice (see "Made from fields" below for the
numbers); a value that is made from `to_s` or `reverse` is compared after it is made.

`Compare (Item, Bytes)`, `Compare (Item, Buffer, Slice)`, `First_Byte`, `Last_Byte`, `Min_Byte`, `Max_Byte`,
`To_Integer_OK (Item, Base)` and `To_Integer (Item, Base)` give the comparisons, `first`, `last`, `min`, `max` and
`to_i` of a made value. `Kaitai.Composing.Append_Byte` appends one byte, `Reverse_Bytes` reverses a string of one byte
for each character in place, `Decimal_Size` is a visible expression function that states how many digits a range of
values has (`Value in 0 .. 999` is at most 3), and `Kaitai.Byte_Arrays.Equal_At` compares a piece of a slice.

### Made from fields

A value instance of bytes or a string that the description makes from fields is generated, from these constructs and
their combinations: `x.to_s` of an integer (a field, an instance, an expression), `a + b` of strings of which at least
one is not a constant, an f-string with holes of integers and strings, `s.reverse` of a field or of a made value,
`[a, b, 0x4b].as<bytes>` and `[a, b]` of integers that are not literals, `.to_s("ASCII")`, `"UTF-8"` and
`"ISO-8859-1"` of bytes that are made, `substring` of a made value, and a conditional expression whose branches are
made values or constants.

An accessor is the procedure of the interface above, `(This, [Buffer,] Storage : in out Bytes; Last : out Length;
Outcome : out Status_Kind)`, with `Buffer` exactly where the value or its condition reads a slice of the input, and
where the description bounds the size of the value to at most 1024 bytes also the function `X (This[, Buffer]) return
X_Text`, `subtype X_Text is Kaitai.Texts.Text (N)`. Nothing is kept in `T`; `Parse`, `T` and `Belongs_To` are as they
are for a description that makes nothing, and `Valid` states, for each field that a made value takes the size of, that
the size is at most what the description bounds it by (`Size (This.Name) <= 3`), which the helper functions need as a
precondition. The postcondition of the procedure says that `Last` is a cursor of `Storage`, that `Last` is
`Storage'First - 1` if `Outcome` is not `Success`, and that `Storage'Length >= N` gives `Success`. If `Outcome` is not
`Success`, what `Storage` holds from `Storage'First` is not defined (the parts that fitted are written). A value without
a bound, such as `"id-" + name` where `name` is a string that ends at a zero byte, has the procedure only, and so has
one that the description bounds above 1024 bytes (`examples/made_limits`).

An expression that uses a made value does not allocate: the generated package has one private function `Make_N` for each
shape of made value (a literal, a slice, an integer, a byte, a reversed part, a condition, in this order), which takes
the leaves as parameters and returns a constrained `Kaitai.Texts.Text`, with a precondition that the slices lie within
the buffer and have at most the size that `Valid` states and that the integers are in their range, and a postcondition
that says the size. `x.to_s.length`, `.length` and `.size` of a made value are computed from the sizes of the leaves
(`Decimal_Size`, `Size`, the number of characters) and need no `Make_N`. `==` and `!=` of a value of literals and
slices with a slice is evaluated piece by piece. Everything else (ordering, `.first`, `.last`, `.min`, `.max`, `[i]`,
`to_i`, a comparison with another made value, a made value that is an operand of another) is the function of `Make_N`
and an operation of `Kaitai.Texts` on its result. A made value that `Parse` needs (`size`, `if`, `valid`,
`repeat-expr`, `switch-on`, a parameter of a type, a comparison) is evaluated in the same way, in the expression that
needs it, not in an array of `Parse`; where its size has no bound the compiler rejects the description with a message
(`made_length_unbounded`, `made_compare_unbounded` in `compiler/rejected/`).

The part of a made value that `substring` selects is one more part of it: the compiler appends the operand and
`Kaitai.Composing.Keep_Substring` moves the selected characters to the start of the operand's place (see
"`substring`").

A made integer that does not lie in `0 .. 255` where a byte is made (`[p + q].as<bytes>`) is not defined: `Has_X` is
false for the value, the guard being part of the precondition of everything that uses it, and the Python target raises
an error for it. The same goes for the integer of `to_s("ASCII")` of a byte above 127. A division or a modulo in a
branch that is not taken does not matter: the leaves of a branch are given a value that is safe where the condition
does not hold.

Encodings: a made string has the bytes of its parts, and no part is converted. Strings in one encoding, and ASCII
literals and digits mixed with a string in an encoding that includes ASCII (UTF-8, ISO-8859-1, the encodings of one
byte per character that have the ASCII characters at their places), make a string in that encoding; ASCII only is
valid in every encoding that includes ASCII, and the tests of the compiler read it as UTF-8. A literal with a character
beyond ASCII and a string that is not in UTF-8, a string in UTF-16 or UTF-32 and anything else, and two different
encodings are rejected with a message that says that one would have to be converted (`made_transcode_latin1`,
`made_transcode_utf16`); the compiler does not convert. The Python target converts: it gives a Unicode string, so
that the comparison with it re-encodes the made string in its encoding. `.reverse` is by characters for ASCII and
UTF-8 (`Reverse_Characters`, also for a string that is not well formed), by bytes for the encodings of one byte per
character (`Reverse_Bytes`), and rejected for UTF-16, UTF-32 and the other encodings of more than one byte
(`made_reverse_utf16`). A choice between a slice of the input and a made value, a constant or processed bytes is a
made value as well (see "Conditional expressions between values that lie elsewhere").

What the measurements decided. All numbers are instructions per call (Valgrind, `-O2 -gnatn -gnatp`, x86-64) and
bytes of Cortex-M4 text (`light-stm32f4`, `-O2 -gnatn -gnatp`), proof checks of GNATprove with `--level=1`.

- Evaluating `"@" + two == other` (two slices of a buffer) by making a `Text` and comparing it takes 254 instructions,
  164 bytes of text (`Make` 124, the comparison 40) and 10 checks (8 of them of `Make`); by making it in a local array
  of the evaluation 247, 132 and 5; piece by piece with `Equal_At` 61, 84 and 6. The compiler therefore compares `==`
  and `!=` of literals and slices piece by piece, and makes the value in a `Text` where ordering needs the bytes.
- `x >> n` of a value that is not negative, by a literal `n`, is generated as `Divide (X, 2**n)`, so that the range of
  the result is known (`(b & 0xF0) >> 4` is in `0 .. 15`, which the bound of `to_s` needs). `Bit_Shift_Right` and
  `Divide` by 16 take the same number of instructions in a loop over bytes (10.32 per iteration, with and without
  `-gnatn`) and the text of `swf` (9063), `android_img` (5524) and `js_signed_right_shift` (40) does not change. The
  generated code of those formats and of `x_mask_shift` changes in this line only.
- `Append_Byte` instead of `Append_Bytes` of an aggregate of one element for a byte: the four bytes of
  `[0x02, id & 0xff, id >> 8, 0x03]` take 198 instead of 426 instructions and the example 2410 instead of 2570 bytes.
- `examples/made_values` (the type has 40 bytes on the host with 64-bit `Length`; instructions per call on the host):
  `Parse` 227; the accessors `Label` 311 (procedure) and 304 (function), `Temperature_Text` 112 and 103, `Backwards`
  214, `Line` 280, `Frame` 198 and 189, `Label_Length` 95, `Frame_Last` 200, `Is_Marked` 149; text of the package 2410
  bytes. The largest static stack frame on the Cortex-M4 is 96 bytes (`Make_N`; `-fstack-usage`).

What a caller must reckon with: a `Text (N)` is a value of about N + 8 bytes on the stack of the caller, and the
function that returns it calls a `Make_N` that holds another one, so that the function of a value of the largest size
(1024 bytes) needs about 2.1 kB of stack (1040 bytes in the accessor and 1104 in `Make_N` on the Cortex-M4) and
`Parse` only 16 to 32 bytes; a program with a small stack calls the procedure with an array of its own instead, which
needs no `Text`. The values are made at every call, so that a loop that asks for one repeatedly pays for it
repeatedly; keep the result if it is needed more than once. The arrays hold copies of the input; as for the other
made values, erase them when they are personal data (a name, a date or a vendor string often is, in the sense of
the GDPR).

### Conditional expressions between values that lie elsewhere

`c ? a : b` where `a` and `b` are bytes or strings that are not at the same place is generated in these cases.

- Both branches are slices of the input (fields, or one of them a slice that is made of a field), in one encoding: the
  value is the slice function `Kaitai.Types.Slice'(if C then A else B)`. Nothing is copied and the value has no bound,
  so that it can be the `size`, the `repeat-expr` or the `valid` of `Parse`, and `.length`, `[i]`, `==` and the other
  uses of a slice work on it as they do on a field. (The qualified expression is needed because the prefix of a
  selection cannot be an `if` expression.) The fields that the choice reads are carried as `members` of the value, so
  that the bound of each is required.
- One branch is a slice and the other a literal, a made value (`"#" + sel.to_s`) or processed bytes: the value is a made
  value with one part that is the condition, and its accessor copies the chosen branch into `Storage`. A use that needs
  only part of the value (`.length`, `.first`, `.last`, `[i]`, `==`, `!=`, ordering with a literal) is evaluated for
  each branch where it lies, without a copy, and the condition chooses the result: `(c ? name : "none").length` is `(if
  C then Character_Count (Buffer, This.Name, UTF_8) else 4)`. A branch that is not defined (a field under `if`, a
  division by zero) only matters where the condition chooses it: the guards of each branch are `(if C then GA else GB)`,
  as for an integer, and a branch that reads the buffer makes the use read it.
- A branch that is processed bytes of a field (`process: xor(k)` where `k` is a literal, an integer field or an
  expression that has at most `0 .. 255`, or bytes that the description gives; `rol` and `ror` with a literal or an
  integer) is made from the raw bytes where the value is made: `Append_Xor_One`, `Append_Xor_Many` and `Append_Rotated`
  of `Kaitai.Composing`, which apply `Kaitai.Processing` to the part that has just been appended. The size of the
  processed bytes is that of the field, which gives the bound.
- A choice between two fields of one user type, one of which has `process` (`process_coerce_usertype1`, `2`): the
  accessor is a procedure `(This, Buffer, Storage, Result : out Pkg.T, Outcome)` that parses the chosen branch, from the
  field or from the processed bytes that it undoes into `Storage`.
- A condition that is known when the code is generated (a literal, an instance that is a literal, `not` of one) chooses
  the branch; the branch that is not chosen is not translated, so that it may be one that the backend could not generate
  (`type_ternary_opaque`).
- Two fields of the same user type (not processed) are `(if C then A else B)` of the type, as for integers.

Rejected, with a message, and `compiler/rejected/` has a description of each: a choice between values of different user
types (`cond_user_types`), between strings in different encodings (`cond_strings_encodings`; one would have to be
converted), `process: zlib` and a custom process in a branch (`cond_process_zlib`, the processed bytes need an array of
their own and the size is not that of the field), `xor` with a key that is a field of bytes (`cond_process_key_field`),
a member of a processed user type that is chosen (`.value` of `c ? a : processed`, `cond_process_user_attr`, which
`type_ternary` needs) and a `process` in a field whose type depends on a value (`cond_process_switch`, which
`process_coerce_switch` needs). A size that has no bound is rejected where `Parse` needs it, as for any made value. With
`--read-write` the conditionals are generated and written as the fields they read; the writer does not see them.

What the measurements decided (instructions per call, Valgrind, `-O2 -gnatn -gnatp`, x86-64; text of the Cortex-M4,
`light-stm32f4`, the same flags; `meas_cond`, a description with six uses of `c ? slice : literal`). Making the value in
a `Text` and using that (variant b) against using each branch where it is (variant a, which is generated): `== literal`
159 and 38 with the first branch taken (the selector 7) and 211 and 9 with the other (3), `== slice` 144 and 49 (144 and
39), `< literal` 166 and 47 (202 and 4), `.first` 127 and 7 (132 and 3), `[i]` 123 and 7 (128 and 3); the slice function
is 2.5 in both. Making the whole value (the accessor, 121 instructions) is the same in both. The text of the package is
1268 bytes against 1544, and GNATprove has 16 checks fewer (3425 against 3441 for the package and the library together);
every check is proved in both. The time of the proof is not a result: the two runs were not made alone on the machine.
The rules of the choice: a use that needs the value as a whole makes it (the accessor, the function); anything else
works on the branch where it is.

The Python target gives the same values; `compiler/diff-formats/x_cond_slice.ksy`, `x_cond_types.ksy`,
`x_cond_process.ksy` and `x_cond_parse.ksy` compare them with it (the choice in `size`, `repeat-expr`, `valid`, `if`,
`switch-on`, a nested type with a parameter and a repeated type), and `examples/cond_values` shows them. The arrays hold
copies of the input; as for the other made values, erase them when they are personal data.

### `substring`

`s.substring(from, to)` is the characters of `s` from position `from` up to, not including, position `to`. The result is
a string like `s` in the same encoding. The offsets are integer expressions: literals, fields, instances, parameters
and any arithmetic of them.

- A string that is a field (or a conditional between two fields) gives a slice of the input, with no copy:
  `Kaitai.Strings.Substring (Buffer, Item, From, To, Encoding)` returns a `Slice` inside `Item`. It is a function
  of the parser and works in `Parse` as everywhere else (`size`, `valid`, `if`, `switch-on`, `repeat-expr`, a
  comparison, a parameter of a nested type). The postcondition says that the slice lies within `Item`, and for ASCII
  and the encodings of one byte per character also its exact first position and size (`Clamp_Offset`,
  `Substring_Size`, visible expression functions), so that the size of the part needs no walk.
- A string that the description makes (`(a + b).substring(1, 4)`, `n.to_s.substring(..)`, a reversed string, a literal
  with offsets that are not constants, a conditional) is one more part of the made value: the operand is appended
  to the `Storage` as always, and `Kaitai.Composing.Keep_Substring (Work, Last, Start, From, To, Encoding)` moves
  the selected part of what was appended to `Start + 1`, in place. `Substring_Size` bounds the size of the part by the
  size of the operand, so the bound of the made value, and with it `X_Text`, is known where the operand's is.
  `.length`, `.reverse`, `.to_i`, `+`, comparisons and a conditional work on the result as on any made value, and
  the result may be the operand of another `substring`.
- `substring` of a literal with literal offsets is folded when the code is generated (by code points, with the
  clamping that follows); there is no code for it at all.
- Encodings: ASCII, UTF-8 and every encoding of one byte per character (ISO-8859-1, IBM437, ...). The offsets of
  the one-byte encodings are the byte offsets. For UTF-8 `Kaitai.Strings` walks the characters (`UTF_8_Offset`), twice
  if both offsets are not negative; a negative offset first counts the characters of the string. UTF-16, UTF-32 and
  the other encodings of more than one byte per character are rejected with a message (`str_substring_utf16`,
  `str_substring_shift_jis`, `str_substring_made_utf16` in `compiler/rejected/`): the length of a character there
  depends on the next unit, and the walk that is proven covers UTF-8 only.

Offsets outside the string are not undefined: the value is what Python computes (`s[from:to]` of the characters): a
negative offset counts from the end and is cut at 0, an offset beyond the end is the end, and the result is empty if
`to` is not greater than `from`. This is a total function, so that a use of `substring` has no `Has_X` and no guard of
its own (the guards of the offsets, such as `100 / d`, are those of any expression). The targets differ (see "What
differs from other Kaitai Struct targets").

What the measurements decided (Valgrind instructions per call, `-O2 -gnatn -gnatp`, x86-64, 20000 calls minus a loop
without the call; the offsets vary between -1 and 11):

| Design | Instructions per call |
|---|---|
| `Substring` as generated, ASCII | 64 |
| the offsets tested first (`0 <= from <= to <= characters`, else undefined), ASCII | 111 |
| `Substring` as generated, UTF-8 (a string of 5 characters, 11 bytes) | 219 |
| the offsets tested first, which counts the characters in UTF-8 | 235 |
| `Substring` with negative offsets, UTF-8 | 176 |
| `(a + b).substring (f, t)` as generated (appended, `Keep_Substring` in place) | 421 |
| `a + b` as a `Text` of its own, `Substring` of that, the part appended | 474 |

The design that computes what Python computes is the cheaper one in every row, since it needs no counting of the
characters for the test that the other would do first. The text of the Cortex-M4 (`light-stm32f4`) is 366 bytes for
`Substring`, 106 for `Keep_Substring`, 100 for `Substring_Size` and 34 for `Clamp_Offset` (the last two are inlined into
what calls them). `Kaitai.Strings` and `Kaitai.Composing` prove with all of their 772 checks (`--level=1`).
`examples/substring_values` has the descriptions of this section, and `compiler/diff-formats/x_substr_*.ksy` compare
them with the Python target (the five files together: 1005 inputs, 340 parsed by both, no difference that is not
known).

A string that comes from another type (`_parent.name.substring(1, 3)`) is not passed as a string: where the
use is a comparison, `.length` or `.to_i`, the parent passes the boolean or the integer of the whole expression, as
for other expressions of the parent (see "Parameters"); a substring that would itself be a string from outside stays
rejected.

### Constants of bytes and strings

A value instance whose value the compiler knows when it generates the code is a constant, and the generated package
holds it once, in the private part of the specification, as an array of bytes with the first index 1
(`Greeting_Constant : constant Kaitai.Types.Bytes (1 .. 7)`). A string is always stored in UTF-8, whatever `encoding`
the description has, since a string that the description gives has no encoding of its own: an escape, a character
that is not ASCII and a character above U+FFFF are bytes of the array, made by the compiler with the code that it has
for the literals that are compared with a field. (A comparison with a field of another encoding still encodes the
literal in the encoding of the field, as before.) The instance is
the procedure of the interface above and, where the constant has at most 1024 bytes, also the function that returns
`Kaitai.Texts.Text (N)` for `N` its size (`subtype Greeting_Text is Kaitai.Texts.Text (7)`); a larger one has the
procedure only, since a `Text` of that size is a value that a stack of a microcontroller hardly holds. The procedure
copies the constant with one assignment, after the test of the capacity, and its postcondition says that `Outcome` is
`Success` exactly if `Storage'Length` is at least the size and, for a constant of at most 16 bytes, what the bytes are.
`Storage'First` must be at least 1 (`Last` is `Storage'First - 1` for an empty value or for `Capacity_Exceeded`). An
empty constant has the procedure and the function of capacity 0.

A constant with `if` is defined where its condition holds: `Has_X` tells, and the procedure and the function have it
in their precondition. If the condition reads a field of a string or bytes, the procedure and the function take
`Buffer` after `This`, as `Has_X` does, and the precondition says `Belongs_To (This, Buffer)`; a condition that reads
an integer or is constant needs no buffer. What is made of such a constant (`.size`, `.length`, a comparison, `+`,
a subscript, an f-string, an alias) is defined only where the condition holds, although the compiler computes it when
it generates the code, and it takes the buffer where the condition needs it. An alias without an `if` of its own is
absent where the constant is; Python gives `None` for it, and for what is made of it a `TypeError`. A constant of a
nested type is used in its own type; from another type (`sub.magic.size`, `_root.magic`) it is rejected with a message
(`const_nested_use`, `const_root_bytes`, `const_root_str_cond` in `compiler/rejected/`).

An expression that uses the constant reads it where it is, without a call and without a copy: `x == magic`,
`magic[1]` and `a != [1, 2]` compare against `Magic_Constant` (a field, with `Byte_Arrays.Equal`), and an integer
that follows from a constant is a number of the generated code, so that `greeting.length`, `magic.last`,
`magic.min` and `magic.max` have no code. The compiler also folds, when all of the operands are constants:
`"ab" + "cd"`, `.reverse` of a string, `.to_s` of an integer, `.to_s("UTF-8")`, `.to_s("ASCII")` and
`.to_s("ISO-8859-1")` of constant bytes (ASCII if every byte is below 128) and `f"x{1 + 1}"`. A string that is made
from a field is made when it is asked for (see "Made from fields"). `substring` of a constant with constants as
offsets is folded, with the clamping of Python (see "`substring`"); a conditional expression between a slice and a
constant is generated (see "Conditional expressions between values that lie elsewhere"); `to_s` of bytes in another
encoding than UTF-8, ASCII or ISO-8859-1 and a byte above 127 in ASCII are rejected with a message, and
`compiler/rejected/` has a description of each (`bytes_to_s_high`, `bytes_to_s_encoding`).

Of the formats of the Kaitai Struct suite that have such instances next to others that need made values,
`expr_fstring_0`, `combine_bytes`, `combine_str` (a choice between a slice and a constant), `expr_ops_parens` and
`expr_str_ops` (`substring`) are generated now. `examples/const_values` shows the constants, and
`compiler/diff-formats/x_const.ksy`, `x_const_cond.ksy` (with `if`) and `x_const_alias.ksy` compare them with the Python
target.

Where the capacity is known, the alternative to the procedure is a function that returns the constant array itself
(`function Magic (This : T) return Magic_Array`). The owner decided on the procedure and the `Text`; the numbers that
were measured on one format, a constant of 3 and one of 69 bytes (Valgrind, `-O2 -gnatn -gnatp`, instructions per call
of a caller that sums the bytes; Cortex-M4 with the light run-time library, bytes of code and constants, `.text` of the
units): the `Text` function 18 and 174 instructions, the function that returns the array 22 and 178, the procedure 76
and 251 (with the zeroing of the `Storage` of the caller, 79 and 255 where the caller passes it on in a procedure of
its own); the unit that has the procedure and the `Text` function 548 bytes and the one with the function that
returns the array 290, the three callers together 512; all 163 checks of the three units and the callers prove.

## Foreign code

Two constructs of Kaitai Struct call code that the description does not
contain: an opaque type (`meta: ks-opaque-types: true` and a `type:` that no
description defines) and a custom `process`. The compiler generates the
calls. What they call is a package that the user writes by hand, and a
contract says what it must provide. The generated code is proven against the
specification of that package, which therefore has to be in SPARK. Its body
may be in Ada that is not SPARK (`SPARK_Mode => Off`, the heap, exceptions
inside); then GNATprove takes the specification on trust, and the body must
keep it: it terminates, it changes nothing but its parameters, no exception
leaves it, and everything that goes wrong is reported in the way the
specification says. `compiler/foreign/` has the packages for the custom
processes of the tests of Kaitai Struct, `examples/foreign` an opaque type
and two custom processes whose bodies are proven too.

The unit name follows the rule of "Names": every word of the name of the
description is capitalised.

| In the description | Package |
|---|---|
| `type: foo_bar` or `type: foo_bar(1, x)`, not defined | `Foo_Bar`, the package that a description `foo_bar` has |
| `process: my_custom_fx(...)` | `My_Custom_Fx` |
| `process: nested.deeply.custom_fx(...)` | `Nested.Deeply.Custom_Fx`, a child of `Nested.Deeply`, which is a child of `Nested`; both parents have to exist, and may be empty |

A name is rejected, with the path of the attribute, where it is a reserved
word of Ada or a name that the generated code uses (the list under "Names"),
the name of a package of the library (`Types`, `Streams`, ...), or the name of
a description of the compilation, and for an opaque type where it has `::`.
The first name of such a package is also kept from the members of the
description, like the packages of imported descriptions: a field `acme` next
to `process: acme.scramble` is `Acme_Field`. The unit has a `with` clause for
each package.

### Opaque types

A type that no description defines is opaque if `meta: ks-opaque-types: true`
or the compiler option `--opaque-types=true` is given; otherwise the compiler
reports the type as unknown. This is how the tests of Kaitai Struct use
another description, `hello_world`, without importing it. The package of an
opaque type provides at least this:

```ada
with Kaitai.Streams;
with Kaitai.Types;

package Foo_Bar
  with SPARK_Mode, Always_Terminates
is
   --  A value of the type. Its objects are initialised by default, it can be
   --  copied and needs no clean-up: a private type whose full view is a
   --  record with default values.
   type T is private;

   --  True if This is the result of a Parse that succeeded
   function Valid (This : T) return Boolean
   with Global => null;

   --  Parse one value at the position of S. The result comes first, as in every
   --  generated parser. The parameters after S are the
   --  arguments of the description, one for each, in their order: an integer is
   --  a Kaitai.Types.S64, a boolean a Boolean. There are none for a type that is
   --  written without arguments.
   procedure Parse (This : out T; Buffer : Kaitai.Types.Bytes; S : in out Kaitai.Streams.Stream; Len : Kaitai.Types.S64)
   with
     Global => null,
     Pre    => Kaitai.Streams.Is_Valid (S, Buffer),
     Post   =>
       Kaitai.Streams.Is_Valid (S, Buffer)
       and then Kaitai.Streams.Advanced (S'Old, S)
       and then Valid (This) = Kaitai.Streams.OK (S);

   --  ... whatever the package offers to read a value
private
   type T is record
      Is_Valid : Boolean := False;
      ...
   end record;

   function Valid (This : T) return Boolean
   is (This.Is_Valid);
end Foo_Bar;
```

What the generated code does with it:

- A field `hw` of the type has a component `Hw : Hello_World.T`, and the
  accessor `function Hw (This : T) return Hello_World.T` with the
  postcondition `Hello_World.Valid (Hw'Result)`. `Valid` of the type that has
  the field includes `Hello_World.Valid (This.Hw)`. `Parse` calls
  `Hello_World.Parse (This.Hw, Buffer, S[, arguments])` where the field is read,
  or with a substream (`size`, `terminator`, `process`) as for any type. A
  repetition of the type, a case of a `switch-on` and a parse instance work the
  same way. What the postcondition says about the stream is all that the
  generated `Parse` knows afterwards; it proves its own postcondition from it.
  A foreign `Parse` may read nothing at all; a loop over elements ends as it does
  for a generated type that may read nothing. It is also called with a stream
  that has failed, as the generated `Parse` is, and then leaves `This` not
  valid, as the postcondition says; the reading operations of `Kaitai.Streams`
  do nothing on a failed stream, so a body made of them does that by itself.
- The arguments are exactly those of the description. An integer is passed as
  a `Kaitai.Types.S64`, the type in which expressions are computed, and a
  boolean as a `Boolean`. An enumeration, a string, bytes, a type or a stream
  as an argument is rejected. The foreign `Parse` must accept every
  value; a value it cannot use is a failure of the stream (`Fail (S,
  Kaitai.Types.Arithmetic_Error)` and the like), not a precondition. A literal
  also fits a parameter of a narrower type, so that the parser generated from
  `params_def` (`len: u4`) serves for `params_def(5, true)`; an argument that is
  not a literal does not.
- Nothing else is passed: no byte order (`Order`), no `Parent_X`, no
  `Root_X`, no `Depth`. What the foreign type needs from the parent or the
  root is an argument of the type: `type: foo_bar(_parent.len)`.
- `Parse` may be called with the stream in the middle of a byte, behind bit
  fields that the field before left open; the generated parsers of types
  that start with bit fields continue in that byte. The foreign `Parse` has
  no precondition but `Is_Valid (S, Buffer)`, and takes the bits as it finds
  them. A parser that this compiler generated for a type that starts with bit
  fields has `Bits_Left (S) = 0` as a further precondition (see Fields) and so
  does not keep the contract.
- `Parse` is taken to leave the stream at a byte boundary. The compiler follows the bit order of the fields on that
  assumption (see Fields): a bit field of either order directly behind an opaque type is generated, and a foreign
  `Parse` that leaves bits open must leave them in the order of the bit field that follows, or that field gets other
  bits than in the other targets. The compiler cannot check it, and the contract has no postcondition for it, since
  a type that ends in the middle of a byte for the bit fields of its parent is allowed.
- The contract has no `Belongs_To`. The type that holds a foreign value has it
  without the foreign part (with `--read-write` with the span of its bytes, see below):
  `Belongs_To (This, Buffer)` says nothing of `This.Hw`, and the compiler cannot know whether the foreign type has
  such a function (a generated parser has it only if it holds a slice, which `hello_world`
  does not). A foreign type that refers to the buffer must be used with the
  buffer it was parsed from, and has to check what it reads. A foreign package
  may declare `Belongs_To`, but a generated unit never uses it.
- The contract has no `Write`. With `--read-write` the type that holds a foreign value writes the bytes that the
  value was parsed from (see "Writing foreign values" below), which needs nothing from the package.

A parser that this compiler generated from a description `foo_bar` keeps the
contract without a change if its `Parse` takes the result, the buffer, the
stream and the arguments and nothing else, and has no precondition but `Is_Valid (S, Buffer)`: no
`Order`, `Parent_X`, `Root_X` or `Depth` parameter, no start with bit fields,
and for each parameter of the description either an `s8`, a `bool`, or a
literal at every use. `hello_world` and `opaque_external_type_02_child` do, and
`params_def` for literal arguments; this is how the tests use them (the
tests repository has them as parsers that are simply not imported). Where one
does not, the user generates it under another `id` and writes the package
`Foo_Bar` that has the specification above and calls it, converting the
arguments or aligning the stream first.

### Writing foreign values

With `--read-write` `Parse` of a type that has a field of an opaque type keeps the bytes that the foreign `Parse`
read: the component `X_Span`, a `Kaitai.Types.Slice` that `Kaitai.Streams.Between` gives from a copy of the stream
before the call and the stream after it. `Belongs_To (This, Buffer)` includes `Within (This.X_Span, Buffer)`, which
the postcondition of the foreign `Parse` (`Is_Valid (S, Buffer)` and `Advanced`) proves, so the type has `Belongs_To`
and `Write` has the parameter `Buffer` also where the type held nothing of the buffer before. `Write` writes
`Buffer (X_Span.First .. X_Span.Last)` where the field is, inside the `Subwriter` of a field with `size`. This is
what `Write` does for a field with `process` (see Writing). It follows:

- The package needs nothing more than for `Parse`: no `Write`, no `Belongs_To`, and it may hold slices of the buffer
  or not. A parser that this compiler generated from another description serves with or without `--read-write`.
- Parsing the bytes again gives the value that was parsed if the foreign `Parse` is a function of the bytes and the
  arguments that it is given, as it has to be. For a field that is cut at a terminator or padding, or with `size-eos`,
  `X_Span` is all the bytes of the cut, and all of them are written again, also those that the foreign `Parse` did not
  read. The bytes of a window with a `size` that the foreign `Parse` did not read are written as zeros, as for a type
  of the description.
- `Buffer` must be the input that the value was parsed from. A value cannot be written that was not parsed: the type
  has no operation that builds or changes a foreign value, and the setters and builders that later steps may add
  have nothing to write for the field. An opaque package that has `Write` in its contract would be needed for that.
- The span is kept for a field, with `if`, `size`, `terminator` and `size-eos`, and with `process`, where the bytes of
  the input are written as they are. Rejected with `--read-write`: an opaque type that is a case of a `switch-on`, and
  one that is an element of a repetition and not cut at a terminator (`Parse` keeps no span for them, and `Next` does
  not say where an element lay). An element that is cut at a terminator is written from its cut, which `Write` finds
  again as `Parse` found it (see "Writing").

### Custom `process`

`process: my_custom_fx(7, true, [0x20, 0x30])` is the call of a procedure
`Decode` in the package `My_Custom_Fx` from the accessor of the field (see
Processing). The package provides this:

```ada
with Kaitai.Types;

package My_Custom_Fx
  with SPARK_Mode, Always_Terminates
is
   use type Kaitai.Types.Length;
   use type Kaitai.Types.Status_Kind;

   --  The decoded bytes of Source, written to Target from Target'First
   procedure Decode
     (Source  : Kaitai.Types.Bytes;
      Key     : Kaitai.Types.S64;
      Flag    : Boolean;
      Mask    : Kaitai.Types.Bytes;
      Target  : in out Kaitai.Types.Bytes;
      Last    : out Kaitai.Types.Length;
      Outcome : out Kaitai.Types.Status_Kind)
   with
     Global => null,
     Pre    => Target'First >= 1,
     Post   =>
       Last >= Target'First - 1
       and then Last - (Target'First - 1) <= Kaitai.Types.Length (Target'Length)
       and then (if Outcome /= Kaitai.Types.Success then Last = Target'First - 1);
end My_Custom_Fx;
```

- `Source` is the bytes of the field as `X_Raw` delivers them (after
  `terminator` and `pad-right`), as a slice of the buffer: its first index is
  not 1, and it may be empty, in which case `Decode` is called all the same,
  since a process may make bytes of none. `Target'First` is at least 1 and
  otherwise any index, and `Target` may be empty.
- The arguments of the process follow `Source` in the order of the
  description, as for an opaque type: an integer is a `Kaitai.Types.S64`, a
  boolean a `Boolean`, and bytes (an array literal or a field of bytes) are a
  `Kaitai.Types.Bytes`. A string, an enumeration or another kind of value is
  rejected, so is an argument that uses `_io`. A process without arguments
  (`process: custom_fx_no_args`) has none, and no parentheses.
- If `Outcome` is `Success`, `Target (Target'First .. Last)` is the result,
  empty if `Last = Target'First - 1`; its length is up to the package, and
  `Last` stays within `Target`. If it is anything else, `Last = Target'First - 1`
  and the content of `Target` is not used. `Decode` reports a result that does
  not fit as `Capacity_Exceeded`, an argument or data that it cannot use with
  the status that fits (`Arithmetic_Error`, `Illegal_Sequence`); an exception
  must not leave it. The accessor of a field of bytes passes `Outcome` on. The
  accessor of a field of a type parses the result if `Outcome` is `Success` and
  reports the status of that parse; otherwise it reports `Outcome` and the value
  is not valid.
- The compiler checks the arguments that are not defined (an overflow in an
  expression): `Decode` is not called then and `Outcome` is `Arithmetic_Error`.
- `Write` does not call the package. It writes the bytes of the input, as
  for `xor` and `zlib` (see Writing), so there is no `Encode` and the
  process need not have an inverse.
- The process of a string, of a repeated field, of a field whose type depends
  on a value and of a parse instance are rejected as for the built-in
  processes, as is a field whose value an expression needs.

`examples/foreign` is a description that uses an opaque type, a custom process with arguments and
one without, for a field of bytes and for a field of a type, with the packages
written for it.

## Types that contain themselves

`Parse` of such a type has a parameter `Depth`, the number of levels of
nesting that are accepted below the value. It comes after the parameters of
the description and the references to the parent and the root. It is passed
on reduced by one, and at zero the stream fails with `Limit_Exceeded`.
`Depth` is what proves that the recursion ends:

```ada
procedure Parse (This : out T; Buffer : Bytes; S : in out Stream; Depth : Natural)
with ..., Subprogram_Variant => (Decreases => Depth, Decreases => 1);
```

The procedure that parses one element has the variant
`(Decreases => This.Depth, Decreases => 0)`, so that the call from `Parse`
to it counts as a step down as well. Where the type is used from outside,
`Depth` is the constant `Max_Depth` of the library-level package, 8 unless
the compiler is told otherwise with `--ada-max-depth N`.

Every level takes room on the stack, and the proof does not cover the size
of the stack. For `examples/extras` a level is the frame of `Parse` (144 bytes)
and of the procedure that parses one element (80), 224 bytes in all on a
Cortex-M4 (`-fstack-usage`, run-time checks and contracts on; the table in the
next section says how it was measured). A light run-time library gives the main
program 4 KiB and does not notice when they are used up; with 32 levels the
tests overwrote other memory on the simulated STM32F4. The default of 8 stays
within that stack for `Parse`. `-fstack-usage` tells what a level costs for a
given type.

A field of its own type is not held in `T`, which Ada does not allow. Like a
repetition it is parsed again when asked for: `T` keeps the stream as it was
before the field, and a procedure `X (This, Buffer, Result, Outcome)` parses
it, like the accessor of a parse instance. A type that contains itself only
through a repetition needs nothing more, since repetitions are not held
either.

A field whose type depends on a value and can be the type itself, and a
`valid` on a field of its own type, are rejected. Types that contain each
other are the subject of the next section.

## Types that contain each other

Nested types that hold each other, directly or through others (`a` has a field of
type `b` and `b` one of type `a`), are generated when the cycle can be broken in
one of the two ways below. `Parse` of every type in such a cycle has the parameter
`Depth` of a type that contains itself (see the previous section), with the
variant that proves the recursion ends. A cycle that cannot be broken is
rejected, and the message names the cycle, its types and its fields.

**Why a cycle has to be broken.** A record cannot hold itself, and a nested
package can use only the packages declared before it. So one use in the cycle is
not made in the package of the type that has it. Two kinds of use can be left
out, since they are parsed again when they are asked for anyway:

- a repetition: its elements are parsed with the cursor, never kept;
- a field with `if`, which is then not kept either: `T` keeps the stream as it
  was before the field, `Parse` goes over the field once, and an operation
  parses it again when it is asked for, as the field of a type of its own type
  (see the previous section).

**Which use is left out.** In this order:

1. If the cycle has a repetition, no field is changed: the repetition is the use
   that is left out where the type of its elements has to be declared after the
   type that has it, and the other repetitions stay as they are. A cycle that is
   already open through a repetition needs no other change. (A parse instance
   without `repeat` is parsed when it is asked for as well, and so is one whose
   type needs the type that has it: rule 2.)
2. Otherwise a field with `if`, and where no field qualifies, a parse instance
   without `repeat` (see "A late parse instance" below).
3. Never a field whose content an expression reads: `a.x` in an `if`, a `size`,
   a `repeat-expr`, an instance, a `valid` or an argument, in any type of the
   description. The check is by the name of the field, so a member of another
   type with the same name rules it out as well.
4. Among several candidates: the types sorted by their full names, and the
   fields in their order in `seq`. The order of the types in the file plays no
   role: where some use is left out, the nested packages that hold it are ordered
   by the names of the types, each after those it holds, and a description with
   its types in another order gives the same code (the first line of a file, which
   names the description file, is the only difference). Where nothing is left out
   the order is what it always was: each type after those it uses, in the order
   of the file.
5. If no candidate is left, the description is rejected, with the types and the
   fields of the cycle and the reason each one cannot be left out.

The code carries a comment at every operation of `Deferred` that says which use
was chosen and why.

**What is generated.** The operations of a use that is left out are declared in a
package `Deferred`, nested in the library-level package and written last in its
visible part, after all types, including the top-level one:

```ada
package Deferred is
   procedure B_A
     (This    : B_Type.T;
      Buffer  : Kaitai.Types.Bytes;
      Result  : out A_Type.T;
      Outcome : out Kaitai.Types.Status_Kind)
   with
     Pre  => B_Type.Valid (This) and then B_Type.Has_A (This) and then B_Type.Belongs_To (This, Buffer),
     Post => A_Type.Valid (Result) = (Outcome = Kaitai.Types.Success) and then A_Type.Belongs_To (Result, Buffer);
end Deferred;
```

- A field is `<Type>_<Field>`: the field `a` of `b` is `Deferred.B_A`, with the
  parameters of the procedure of a field of its own type: `This` first, then
  `Buffer`, `Result` and `Outcome`. It parses at every call, needs the buffer and
  can fail, and `Valid (This)` does not tell any more that the field is valid.
  The type is written as the name of its package without `_Type`; a nested type
  of a nested type is joined: `A_Inner_X`. Two names that run together (the field
  `a_x` of `b`, the field `x` of `b_a`) are rejected.
- A repetition has its cursor and operations there, with the same prefix:
  `A_Bs_Cursor`, `A_Bs_First`, `A_Bs_Next (This, Buffer, Position, Element)`,
  `A_Bs_Has_Element`, `A_Bs_Remaining`, `A_Bs_Belongs_To` and
  `A_Get_Bs (This, Buffer, Index, Element)`. `Bs_Count` stays in the package of
  the type.
- The package of the type declares two functions for the operations of
  `Deferred`, which cannot see its private part: `<Field>_Start (This)`, where
  the field starts, and `Depth (This)`, how many levels of nesting are left.
  They are public, since a nested package has no way to share its private part
  with a sibling.
- `Parse` of the type goes over the field once, so that a value that is not
  valid is not accepted. The accessor of a field with a cycle that was not
  broken there is what it was.
- A name `deferred` of a type, a field or a description is handled like the other
  reserved names: a field gets the suffix `_Field`.

**Descriptions that import each other.** A description is a library package, and
the `with` clauses of the specifications of library packages cannot be circular,
so descriptions that use each other's types are a cycle of the same kind, even
where no type contains itself: a description has a field of a type of another
description, which has a field of a type of the first (the types need not
contain each other: a nested type of the first may be the one that the second
uses). The search is the same, with the descriptions as the places, and the
same use is left out: a repetition, or else a field with `if` that no expression
reads. The operations are then in a child package `<Description>.Deferred`, in
the files `<description>-deferred.ads` and `.adb`, of the description that has
the use; the specification of that description does not `with` the other one at
all. For example `Imports_Circular_B.Deferred.Back_Ref (This, Buffer, Result,
Outcome)` parses the field `back_ref` of `imports_circular_b`, a type of
`imports_circular_a`. A child sees the private part of the top-level type of its
parent, so the field of the top-level type is named `<Field>` and nothing is
exported for it; for a nested type of the description the name is
`<Type>_<Field>` and the two functions are exported, as above. A description
that has such a child package has all its late parts in it, also those between
its own nested types, and no nested `Deferred`. A user of the field writes
`with <Description>.Deferred;`. The descriptions of a cycle must be compiled
together, with the files of all of them in the import path: each decides the
cycle from all of them, and the compiler writes the files of every description
that it reads. Every description with a type in a cycle has `Max_Depth`, and
`Parse` of its top-level type takes `Depth`.

**Depth.** A field that is held in `Parse` passes the `Depth` that it has to the
type it holds. Every other use costs a level, as for the type that contains
itself: a repetition, a field that is parsed late, a parse instance. At zero the
stream fails with `Limit_Exceeded`. `Parse` of the types of one cycle has the
variant `(Decreases => Depth, Decreases => Rank)`, where the rank is the place
of the type among those of its cycle in the order of the packages, so a type that
holds another has the higher one, and the procedure that parses one element has
`(This.Depth, 0)`. The operations of `Deferred` are not part of the cycle and
need no variant. A type outside the cycle that uses one passes `Max_Depth`.

**What it costs.** Every level takes room on the stack, and a cycle takes the
frames of all its types (and of the procedures that parse one element) for each
level that it costs. Measured with `-fstack-usage` for an STM32F4 (Cortex-M4,
light run-time library, `-O1`, run-time checks on, contracts on), in bytes per
level of `Depth`, the sum of the frames of one round trip divided by what a round
trip costs in levels:

| Description | Round trip | Levels | Bytes per level |
|---|---|---|---|
| `examples/extras`, a type that contains itself through a repetition | `Parse` 144 + element 80 | 1 | 224 |
| two types, `b` parses `a` late | 64 + 104 | 1 | 168 |
| the top-level type and a nested one | 64 + 104 | 1 | 168 |
| three types, one field late | 64 + 64 + 120 | 1 | 248 |
| two types, a repetition parsed late (`examples/tree` has this) | 192 + 64 | 1 | 256 |
| two repetitions, one early, one late | 144 + 80 + 176 | 2 | 200 |
| three repetitions | 144 + 80 + 144 + 80 + 176 | 3 | 208 |

With the default `Max_Depth` of 8 that is 1.3 KiB to 2 KiB, plus the frames of
the types outside the cycle. The default stays; a program that parses a cycle on a
light run-time library, which gives the main program 4 KiB and does not notice
when they are used up, checks the number that its own types give.

The other operations of a cycle, measured for the examples in the same way and
also by running them on the simulated STM32F4: the stack of the program is
painted before the call and the deepest painted word that was overwritten is
read afterwards, for values nested 1 to 9 levels deep (9 levels is what
`Max_Depth` 8 accepts), and the growth per level is the difference of two
neighbours (the same for every pair from the third level on). The frame sums are the ones of
`-fstack-usage` for the procedures that a level goes through. A call that is
given arguments beyond the four that go in registers makes the caller push the
rest, which the frame size does not include; the measured value is 16 bytes
above the sum for each `Write` level.

| Operation | Frames of one level (bytes) | Sum | Measured per level |
|---|---|---|---|
| `Parse`, `tree` (`dir` and `entry`) | 192 + 64 | 256 | 256 |
| `Write`, `tree` (`Dir_Write`, `Entry_Write`) | 216 + 136 | 352 | 368 |
| `Parse`, `tree` (`link` and `tail`) | 64 + 104 | 168 | 168 |
| `Write`, `tree` (`Link_Write`, `Tail_Write`) | 128 + 144 | 272 | 288 |
| `Parse`, `circular_a`/`circular_b` | 64 + 104 | 168 | 168 |
| `Write`, `circular_a`/`circular_b` | 96 + 144 | 240 | 256 |
| `Parse`, `cut_chain` (`frame` and `body`, `size`) | 64 + 136 | 200 | 200 |
| `Body_Inner` of `cut_chain` | 64, once | | 200 for each level below the value, which it parses all of |
| `Parse`, `cut_chain` (`sealed` and `vault`, `process`) | 64 + 56, once | | none |
| `Vault_Inner` of `cut_chain` | 128, once | | none (360 for the call) |
| `Record_Far` of `late_instance` | 56, once | | none (288 for the call) |

What the nine levels that `Max_Depth` 8 accepts take in all, with the frames of
the top-level `Parse` or `Write`, of the procedures they call and of the library
below them: `Parse` of `examples/tree` 2.4 KiB for nested directories and 1.7 KiB
for links, `Write` 3.6 KiB and 3.0 KiB, `circular_a` 1.6 KiB and 2.7 KiB,
`cut_chain` `Parse` 2.0 KiB. `Write` of nested directories is the one that comes
close to the 4 KiB of a light run-time library: the writer parses a value again
below each level, but the value is gone when the call returns, so the stack holds
the frames of one `Write` per level and one `Parse` below the deepest of them,
not both for every level. A program that writes on such a library and needs more
than 8 levels sets `--ada-max-depth` and checks the sum for its own types.

A field that is cut from bytes and parsed by `Parse` (`size`, `terminator`) is a
level of `Parse` like any other. A late field with `process` is not parsed by
`Parse`, so `Parse` has no recursion through it and costs the same at every
nesting; `Vault_Inner` parses one level, from the `Storage` of the caller, and
the frames of generated code hold no room for the bytes: the caller gives each
call an array, two of them used in turn are enough for a loop that follows the
chain from the outermost value inwards. A parse instance is parsed by an
operation that is called by the program, not by `Parse`, so a chain of instances
adds nothing to the stack unless the program itself calls the operation from the
procedure that handles the previous one.

**What a user changes.** `Parse` of every type in a cycle, the top-level type
included, has the parameter `Depth`; users outside the cycle pass `Max_Depth`.
A field that has become an operation of `Deferred` is read with it, not with a
function, and a repetition is walked with the cursor of `Deferred`.

**A late field that is cut from bytes** (`size`, `size-eos`, `terminator`, or a `size` with a `terminator`) keeps the
bytes it was cut from, not the stream it was read from: the record has `X_Raw`, a slice of 16 bytes, where `X_Io` is a
stream of 32 (measured on `x_cycle_cut`: 32 bytes for the type against 48 for one that keeps the stream). `Parse`
reads the bytes as for any field, opens a stream over them, parses the nested value from it with `Depth - 1`
(`Limit_Exceeded` at zero) and joins the stream, so the stream of the owner fails where the nested value fails. The
operation of `Deferred` opens a stream over `X_Raw (This)` and parses again. `X_Raw` is an exported function of the
type, as `X_Start` is for a late field without `size`.

**A late field with `process`** is kept as the processed bytes, as the bytes of a field that is not late are; `Parse`
does not undo the processing, since the result would need room that the record does not have. The operation of
`Deferred` takes `Storage : in out Bytes` as the other operations of fields with `process` do: it undoes the processing
into it (`Capacity_Exceeded` if it is too small, the errors of `zlib` and of a custom process otherwise) and parses
from there; the result refers to `Storage`, so `Storage` must stay unchanged while it is used. Only a key or an
argument that is a literal is accepted: the operation is declared after both types and sees only what they export, so
a key that reads a field is no candidate (`compiler/rejected/cycle_process_key.ksy`). The nested value is not parsed
by `Parse`, so a loop of types that goes through such a field is no loop of calls of `Parse`, and a type that has none
gets no `Subprogram_Variant` (the prover would warn that no recursive call is visible). `examples/cut_chain` has both.

**A late parse instance.** `Parse` does not read an instance, so an instance of a type that contains the type that has
it needs nothing from that type for `Parse`; only the procedure that parses it, which names the type of the instance,
cannot be declared before that type has been. The procedure moves to `Deferred` as `<Type>_<Instance>` (`This`,
`Buffer`, `Result`, `Outcome`), and what it needs from the type, the stream at the position that `pos` gives, a
procedure of the type works out: `<Instance>_Open (This, Buffer, L)`. `pos` may read the fields of the type, which
`Deferred` cannot see, and a position that is not one fails `L` as before. The instance keeps its `if` (`Has_X`, in
the precondition). A value is walked through its instances as deep as one that `Parse` reads, so the types that have
such an instance are one group with the types that `Parse` goes through (`Depth` is a parameter of all, stored in the
record), and the operation at `Depth` 0 fails with `Limit_Exceeded`. Where `Parse` goes through no loop, the type gets
no `Subprogram_Variant`, since the prover would warn that no recursive call is visible; `Write`, which ignores
instances, is the same. A field with `if` is chosen before an instance, in any type of the cycle. An instance is a
candidate only if it has no `repeat` (the cursor over the elements is declared with the type), no `process`, no
`valid` (the check reads the fields), no `io` (the stream of another field is not the stream of the operation), a type
that is a user type with no arguments and no values from `_parent` or `_root`, and no expression reads it (it is then
parsed once and kept). `compiler/diff-formats/x_cycle_inst` (nested types) and `x_cycle_inst_a` and `_b` (descriptions
that import each other) have it; `examples/late_instance` shows the shape.

**`_root` in a type that contains itself** (`nav_root_recursive`) stays rejected. The meaning is clear (`_root` of a
nested value is the outermost value: Python passes `self._root` down), and a definition exists: the outermost
`Parse` would hand its value of the field that is read (`Root_Value`) down to every nested `Parse`, and the accessors
of `Deferred` would pass the stored one. It needs two entry points of `Parse` for the top-level type (the outermost
call does not know the value before it has read it, the nested calls get it as an argument), a component for each
`_root.x` that is read, and it works only where the field is read before the first nested value is parsed. That is
a design of its own (a second `Parse`, a changed `Depth` call at every use, a stored component for the accessors of
`Deferred`) that is not made. `compiler/rejected/root_recursive.ksy` is the description with the message.

**Still rejected,** each with an error that names the construct:

- a `switch-on` whose cases are in the cycle;
- a field that is parsed late and has `valid`, or whose content an expression
  reads, or whose type needs arguments, a byte order or values from `_parent` or
  `_root`: it is no candidate, and a cycle with no other is rejected;
- a field that is parsed late and has `process` with an argument that reads a value (the operation of `Deferred`
  cannot see the fields of the type that has it): it is no candidate;
- a cycle of descriptions in which no field can be parsed late, with the
  descriptions and the fields in the message;
- `_root.x` where the top-level type is part of a cycle, as for a type that
  contains itself;
- a cycle in which every field is read in every value (no `if`, no repetition),
  and a cycle that goes through a parameter of a user type, or through a parse
  instance that cannot be parsed late (see above; the parameter is not supported at all:
  `enum_to_i_class_border_1` and `_2` are rejected for it, and the message says so);
- a repetition that is parsed late and uses `_index`, has `process`, or has
  elements that need arguments; a repetition whose elements depend on a value
  (`switch-on`) in a cycle;
- a parse instance that would have to be parsed late and has `repeat`, `process`, `valid`, `io`, a type that depends
  on a value or needs arguments, or that an expression reads (`compiler/rejected/cycle_instance_*.ksy`); one whose type
  is declared before the type that has it is generated as always;
- `--read-write` for a cycle that contains a late repetition whose elements are cut from bytes, a late field that is
  cut with a `size` and a `terminator` or padding, or a repetition that is written
  with `_index` or whose elements can read nothing (see "Writing types that contain themselves").

## References to the parent and the root

A value has no reference to the value it is part of. Where a type uses
`_parent.x` or `_root.x.y`, the value of that expression becomes a parameter
of its `Parse`, named `Parent_X` or `Root_X_Y`, after the parameters of the
description. It is kept in `T` like those and has no accessor. `_parent.
_parent.x` is `Parent_Parent_X`. Only integers, booleans and enumerations are
passed, so the type gets the largest part of an expression that it needs
and that depends only on values from outside. A chain that ends in such a
value is that value: `_parent.hdr.width`, a member of a parameter of a user type
(`hdr.width`), the length of a string (`_parent.name.length`, `key.length`),
the `size` of a repetition or of a stream (`_parent._io.size`). An expression
with a string, a user type or the like in it that has an integer, a boolean
or an enumeration as its value (`_parent.s1 == "foo"`) is passed as a whole,
computed by the caller, and is named after its first chain (`Parent_S1_Expr`).
Where an expression only calculates with integers (`_parent.x + 1`), the
parts are passed, as before.

The parser of the parent passes the value, computed from its own field, or
value instance with its guards, at every place where it calls the parser: in
`Parse`, in the procedures that parse one element, and in the accessors of
parse instances. A type that needs `_parent._parent.x` and `_root.x` of a
type it uses, gets the parameters `Parent_X` and `Root_X` itself and hands
them on. The top-level type of a description has `_root` as itself: `_root.x`
is its field `x`.

The caller reads the expression as its own: `_parent.x` is its `x`, a parameter
of the callee is the argument that the caller gives. It computes the value
before the call, with its guards, so an expression that is not defined there
(a division by zero, a field with an `if` that does not hold) fails the stream
with `Arithmetic_Error` at the call, also if the callee would not have used it.

A cast of an outside value (`_parent._parent.as<foo>.flag`, `hw_param.as<hello_world>.one` for a
parameter of type `struct`) names the type of the value and nothing else: the
caller reads the value as its own, and its own type decides what the member is.
A cast of a value that is passed as a whole is rejected, as is any other value
of a user type that a type needs as a whole.

The key `parent` on a field gives the value of `_parent` for the type of the
field: the caller reads `_parent.x` of the callee as `E.x`, where `E` is the
expression of the key, written in the caller. `parent: false` gives the type no
parent, so a type that uses `_parent` is rejected on such a field.

A stream from outside is used by its `size`: `arg.size` of a parameter of type
`io`, `first._io.size` (the size that the field `first` was cut with, or the size of
the stream of the caller if it is not cut) and `_root._io.size` (the length of the buffer, in every type of the
description: see "`io: _root._io`" under the parse instances for where it is rejected). An argument
that chooses between streams is chosen from by the caller
(`(c ? first._io : _root._io).size` is `c ? first._io.size : _root._io.size`), and
an element of a list that is given as an argument is read at compile time
(`[first._io, _root._io][0]`). `.pos` and `.eof` of such a stream, and the stream
as a whole (`io:` of a parse instance) other than `_root._io`, are rejected: the stream of the parent
is at another position when the child is read.

The value is taken when the parser of the parent calls. A reference to a
field that is parsed later than the field with the call, to a parse instance,
or to a type that is not passed by value is rejected by the compiler. So is
`_parent` in the top-level type of a description, which has no parent.
`_root` means the top-level type of the description in which the type is
written; a type of another description that uses `_root` is rejected. So is
`_root.x` in a description whose top-level type contains itself or is part of
a cycle of types: for the nested value it would have to be the field of the outermost value, which the
nested value does not know.
The key `parent` is rejected on a field whose type calculates its byte order
from `_parent` (see "Rules of the compiler").

## Documentation

A user can tell from the comments alone how to use `Parse` and everything else
in a specification: the compiler writes a comment for every declaration of the
visible part and carries over `doc`, `doc-ref` and `meta/title` of the
description. Private parts and bodies have no generated comments. `examples/showcase`
shows where each text of its description ends up.

- Where. A comment is a block of lines `--  text` directly before the
  declaration it describes, indented like it and without a blank line between;
  a blank line comes before the block. `gnatdoc --style=leading` reads these
  blocks as the documentation of the entities. The block of the library-level
  package is the first thing after its `is`. GNATdoc looks there before it
  takes a comment at the top of the file; with the block at the top it took
  the comment of the first declaration after the `use type` clauses for that
  of the package. The file itself begins with the line
  `Generated by the Kaitai Struct compiler from x.ksy.  Do not edit.`.
  The block of a nested package stands before its `package` line. A line has
  at most 120 columns with its indentation, which the style checks of the
  tests ask for; an empty line in a block is `--`.
- From the description. `meta/title`, `doc` and `doc-ref` of the top-level type
  are in the block of the library-level package, after the line "Parser for
  `x`: title" and before the call of `Parse` that the block shows. `doc` and
  `doc-ref` of a nested type are in the block of its package; `doc` and
  `doc-ref` of a field, a parameter or an instance are in the comment of the
  accessor that delivers it, after a phrase that says what it is ("Field
  `code`, an unsigned integer of 1 byte"). Where accessors come in a pair
  (`X_Value` and `X` of an enumeration, `X_Bits` and `X` of a float) the text
  is with the one that a caller wants, `X`; for a field that depends on a value
  it is with `X_Case`; of a repetition it is with the accessor of the elements,
  or with `X_Count` if the elements are walked with a cursor. `doc` of a value
  of an enumeration follows its `@enum` line; Kaitai Struct has no `doc` for an
  enumeration as a whole. A text is taken as it is: paragraphs are kept and
  lines are wrapped again, tabs and other control characters become blanks, and
  a word that is longer than a line is cut, so that nothing a description says
  can end the comment or break the source. Each `doc-ref` follows as
  `See <ref>` on a line of its own.
- What is generated. Every other declaration has a text that the compiler
  writes: what `T`, `Valid`, `Belongs_To` and `Parse` are, what `Parse` does
  when the data are not accepted and what it leaves in the stream, which
  fields it does not keep (cursors, a field of the own type) or does not
  read (instances with a position, processed fields), the byte boundary that
  some types need, what each parameter of `Parse` is (the parameters of the
  description, `Order`, `Parent_X`, `Root_X`, `Depth`); what the accessors
  deliver and what their preconditions mean (`Has_X`, `Requires ...`); how a
  field is read from the buffer (the slice that holds it, with its terminator
  and padding, the encoding that was checked); the loop over a cursor; what
  the caller of an instance, a processed field or `Write` has to provide
  (`Target`, `Storage`) and what `Outcome` and `Last` say; and what `Write`
  guarantees. Such a statement is made only for the variants of generated code
  that it is true for: `Belongs_To` is mentioned only where it exists, and
  that bytes behind the value are not an error only for the top-level type.
- Names. A name of the description is in backquotes with its spelling there
  (`num_entries`, `showcase::entry`); a name in Ada is written as it is
  (`Valid`, `Entries_First`).
- Tags. GNATdoc tags are used in two places and nowhere else: `@param Name text`
  for every parameter of every generated procedure of a visible part (`Parse`,
  `Write`, `Next`, `Get_X`, the accessors that are procedures), and
  `@enum Literal text` for every literal of every enumeration type of a visible
  part (the enumerations of the description and the types `X_Kind` of the fields
  that depend on a value). A function describes its parameters in prose and has
  no `@param` and no `@return`.
- Style. Comments are in the style of the library: a phrase has no full
  stop, a comment of several sentences has one after each, with one blank.

With `gnatdoc --warnings --style=leading` on `examples/` no entity, no
enumeration literal and no parameter of a procedure of a visible part is
reported as not documented.

## Rules of the compiler

Where the rules above are silent, the compiler does the following.

- `This := (others => <>);` is the first statement of `Parse` if some
  component may stay unassigned on a path (a field with `if`, a switch
  without `else`, a failed condition of an expression, a repetition whose
  count is guarded) or if `This` is handed on as a whole (the element
  procedure of a repetition takes it). Otherwise there is none; in
  particular a `valid` whose test is guarded (an arithmetic question, the
  conversion of a bit field) does not need it, as all it does is fail the
  stream and every component is assigned as before. A type
  without fields has `pragma Unmodified (S);` in `Parse` and no statement
  that touches the stream.
- The value of a parameter is assigned to `This` before anything is read.
  Parameters of an integer, boolean or enumeration type are supported; an
  enumeration is kept as the integer, with the pair of accessors.
- Byte order. A type with a fixed default byte order uses the forms with the
  order in the name. A type whose byte order is calculated by `endian:
  switch-on` that mentions `_parent` is given it as a parameter
  `Order : Byte_Order` (after `S`) by its callers, who compute it from the
  expression with `_parent.x` read as the field `x` of their own type. A type
  that inherits a calculated byte order gets `Order` as well and passes its
  own to nested types. A type whose calculation does not mention `_parent`
  computes `Order` itself at the start of `Parse`. A type with `Order` keeps
  it in `T` for its instances and element procedures. No match and no `_`
  case fails with `Undecided_Endianness`.
- A switch whose cases are all integers keeps one component of the widest
  type; without an `else` case it has `Has_X` as well. Otherwise it is a
  record with variants, one per distinct type of a case (a structure, or
  `Bytes`/`Str` for a slice), named `X_Is_<Type>` (`X_Is_<Type>_Value` where the type is named as a reserved word of
  Ada); `X_Is_None` is the variant
  of a value that no case covers and is always there. The cases of the
  switch are Ada cases when the expression is an integer or an enumeration
  and all labels are literals, and an `if` chain for strings and for bytes: `Byte_Arrays.Equal (Buffer, X, (16#49#))` compares
  with a case that is a byte array. A switch that has only the `_` case does not compare anything; the expression is
  still evaluated, and the stream fails with `Arithmetic_Error` where it is not defined.
- A repetition of integers or floats of a fixed size is one slice. `repeat:
  until` reads the elements one by one and takes the slice with `Between`;
  its `Valid` does not state that the size is a multiple of the element
  size. A repetition of anything else is walked with a cursor.
- A value instance with a guard is a pair `Has_X`/`X`. Value instances of
  the same type that an expression uses are inserted into the expression, so
  they can be used in `Parse`. A value instance that needs the buffer (a
  string length, a comparison of bytes) takes `Buffer` after `This`, and its
  precondition adds `Belongs_To (This, Buffer)`. A value instance of an
  enumeration has `X_Value` and `X`.
- A parse instance without `io` reads from `This.Io`, and so does one with `io: _root._io` in the top-level type; with
  `io: _root._io` in a nested type it reads from `Open (Buffer)`. `pos` is required. An instance with `if` has `Has_X`.
  The result is an `out` parameter of the type of the value; the postcondition
  says `Within (Result, Buffer)` for a slice. A parse instance that an
  expression of the `seq` needs is read once by `Parse` and kept, and `T` has no
  `Io` for it; see "An instance that an expression of the `seq` needs".
- An expression of a repeated field, `_index`, `_parent._io`, floats, string operations other than comparison with a
  literal or another string, `.length` and `.to_i` are
  supported only as the translator lists in `compiler/README.md`; whatever is
  not supported is a compile error with the path of the attribute.
- The argument of a type is passed without conversion when it is a field of
  the same type as the parameter. Otherwise it is converted, and a value
  outside the range of the parameter makes the stream fail with
  `Arithmetic_Error`.
- A string in `ASCII`, `UTF-8`, `UTF-16LE`, `UTF-16BE`, `UTF-32LE` or `UTF-32BE` is checked; every
  other encoding that Kaitai Struct knows is `Single_Byte`, which accepts
  everything. A name that it does not know is rejected, so that a misspelt
  encoding is not taken for one that accepts everything. The encodings
  `UTF-16` and `UTF-32` without byte order and the like are rejected. A string in UTF-32 is valid if it has whole
  groups of four bytes, each a code point up to U+10FFFF that is not a surrogate (a byte order mark is the character
  U+FEFF, as in Python's `UTF-32LE`); `.length` counts the groups, and a terminator of `terminator: 0` with `strz` is
  four zero bytes.
- Strings are compared (`==`, `!=`, also a `switch-on` and `valid`) with a literal or with each other byte by byte.
  That is the comparison of the characters because the parser has checked that the string is valid in its encoding and
  a string has one encoding. A literal of printable ASCII is compared with `Strings.Equal_Literal`. Any other literal
  is encoded by the compiler into the bytes of the encoding of the string it is compared with, and compared with
  `Byte_Arrays.Equal (Buffer, X, (16#C2#, 16#A3#))`. The compiler encodes ASCII, UTF-8, ISO-8859-1, UTF-16LE,
  UTF-16BE (a character beyond U+FFFF as a surrogate pair), UTF-32LE and UTF-32BE, and with the character sets of its
  Java Shift_JIS and IBM437 (see the next item); in any other encoding it encodes the ASCII characters and rejects a
  literal with any other character. A character that the encoding cannot hold (an accented letter in an
  ASCII string) is rejected as well, and so is a literal that is not valid text. Two strings are compared if they are
  in the same encoding, or both in ASCII or UTF-8. The ordering `<`, `<=`, `>`, `>=` of strings (also `valid` with `min`
  and `max`) is `Byte_Arrays.Compare (…) = Less` and the like, for strings in ASCII, UTF-8 and ISO-8859-1, where the order of
  the bytes is the order of the code points; for other encodings it is rejected. `to_i` of a string in
  UTF-16 or UTF-32 and the comparison of strings in different encodings are rejected, as is `.length` of a string in
  Shift_JIS, Big5 or EUC-KR, whose characters the library cannot count. The `.length` of a literal counts characters,
  not UTF-16 units.
- A literal in Shift_JIS or IBM437 is encoded by the compiler with the character set of the Java that it runs in, and
  compared as bytes, without a table in the library. That is the comparison of the strings of Python, because both
  character sets give each character from one sequence of bytes only (the Python codecs `shift_jis` and `cp437` decode
  7,070 sequences of Shift_JIS to as many different characters, and the 256 bytes of IBM437 to 256 characters), and a
  string in the field that Python can decode is equal to the literal exactly when its bytes are those of the literal.
  The compiler compared the tables of Python and Java for every sequence of one and two bytes and for every character
  that Java can encode (`compiler/diff-formats/x_str_sjis_437.ksy` has the cases, `compiler/rejected/str_sjis_*.ksy` the
  refused ones). They agree except for 0x815C, which is U+2015 in Python and U+2014 in Java, and for the yen sign U+00A5
  and the overline U+203E, which Java encodes as the bytes 0x5C and 0x7E of the backslash and the tilde. A literal with
  one of these three characters, and a character that the character set does not have, is rejected. What stays
  different from Python is the field, not the literal: bytes that are no character of the encoding fail in Python and
  are accepted here, as in every encoding of one byte per character that Kaitai Struct knows (`encoding-not-checked`
  of `scripts/diff-python.sh`). The order `<`, `>` and the `.length` of such strings, the comparison with a string in
  another encoding and `.to_s` of bytes would need the table of the encoding in the library (Shift_JIS: about 7,070
  characters, at least 28 KB as four-byte entries and more with an index; IBM437: the 128 characters above ASCII,
  512 bytes) and are rejected (`expr_str_encodings` stays rejected for the three of them).
- `"text".to_i` and `"text".to_i(base)` of a literal are computed by the compiler: the number, or, where the text is
  not a number in that base (`"9173abc".to_i`), no value, which every target reports as a conversion error. Here the
  expression is never defined, so an instance has `Has_X` that is `False`. A text that the targets read differently
  (white space, an underscore between figures, a prefix `0x`, characters beyond ASCII) and a value beyond 64 bits are
  rejected.
- `to_i` of a string that is read from the input is defined only for an optional sign and digits of the base, with
  nothing before or after them. The targets do not agree on the rest: Python accepts white space around the number and
  an underscore between figures (`"12 ".to_i` is 12 there, and has no value here, so `Has_X` is `False`), Java accepts
  neither, JavaScript and Ruby stop at the first character that is not a digit.
- `valid` on a field whose type is chosen by `switch-on` is checked after the cases, on the value that was read, like
  `valid` on a field of the integer type of the cases: `if S64 (This.B) /= 17217 then Fail (S, Validation_Not_Equal);`. It
  is supported where all cases are integers (the value is held in the component of the widest type) and there is a `_`
  case. It is rejected where a case is not an integer, where no `_` case makes the value exist for every input (in the
  other targets the check there reads a field that was never set), and for `in-enum`.
- A field of a type with `terminator` or `pad-right` (alone or with `size`,
  `size-eos`) reads the bytes as a field of bytes does, cuts them, and
  parses the value from `Open (Buffer, Item)` of the slice, then `Join`. If
  the stream had failed before, the value is the empty one, since the
  substream does not know of the failure.
- A type of another description is `Foo.T` with `Foo.Parse`, where `Foo` is
  the id of that description in the form of the other package names; its
  nested types are `Foo.Bar_Type`, its enumerations `Foo.Baz_Enum`. The
  top-level type has no `_Type` suffix. The unit has `with Foo;` for each
  such package it uses. The compiler writes the files of every description of
  the compilation, the imported ones included. A type that no description
  defines is an opaque type if `ks-opaque-types` is set; see "Foreign code".
- `valid` on a repetition of integers of a fixed size holds for every
  element. After the read, a loop decodes each element again and applies the
  check, which fails the stream like the check of a single field; with
  `repeat: until` each element is checked as it is read. `valid` (and
  `contents`, which is `valid` with `eq`) on a repetition of bytes, strings or
  bit fields is checked on each element in the loop of `Parse` right after
  the element is read, with `_` the element; a check that fails fails the
  stream and ends the loop. It costs one comparison per element. `Next` and
  `Get_X` do not check again. `valid` on repetitions of structures is
  rejected. So is a `valid` that uses its own repeated field (`x.size`, an
  element of `x`): the other targets check an element when the field holds
  only the elements up to it.
- A subscript `x[i]` is defined for bytes and for a repetition of integers
  of a fixed size that is not `repeat: until`. It is defined where `0 <= i`
  and `i` is below the number of elements, which becomes a condition of the
  expression like the others. The element is decoded from `Buffer`, so the
  expression needs the buffer like a string length does. A subscript with a
  literal index of an array literal is the value. `_index` is the number of
  the element in the expressions of the element of a repetition that is parsed
  with a cursor (see "Repetitions").
- `contents` is a constant `X_Expected` of the body, compared by
  `Read_Contents`. `valid` is checked after the read and fails the stream
  with the matching `Validation_*` status.

## What differs from other Kaitai Struct targets

- There are no `_io`, `_parent` and `_root` references in the parsed values.
  What a type needs from its parent or the root is passed to its parser as a
  parameter, and has to be parsed by then. `_root` means the top-level type
  of the description in which the type is written.
- The bytes of a field with `process` are processed when the field is asked
  for, not when it is parsed.
- An opaque type does not get `_io`, `_parent` and `_root`, and a custom
  process is a procedure of a package, not a class that is constructed with the
  arguments: they are arguments of `Decode`. What the foreign code needs from
  the parent is an argument of the type. `Write` does not call an `encode` of a
  custom process; it writes the bytes of the input (see "Foreign code").
- A type that contains itself, or is part of a cycle of types, can be nested only up to a fixed depth.
- A failure is not an exception. It is the status of the stream.
- `contents` fields are checked but not stored.
- Seeking beyond the end of the stream fails at once, not at the next read, where the instance certainly reads something
  (the read would fail at the same place); an instance that can read nothing succeeds there, as in the other targets
  (see "Instances").
- Repetitions are not arrays. They are walked with a cursor or read by
  index.
- An expression that overflows 64 bits makes the stream fail with
  `Arithmetic_Error`. Integer division rounds down, as the tests of Kaitai
  Struct ask for.
- A float expression is computed in 64 bits. Python does the same, but Java and C++
  compute an `f4` with an integer or with another `f4` in 32 bits (`a() + n()` of an `f4` and an `s2` is a `float`
  addition in their generated code, and only the result is widened), so that such a result can differ from this one in
  the last bits of an `f4`. `f4 + 0.5` is in 64 bits everywhere, because a literal is a `double`.
- An expression with an infinity or a not-a-number, or whose result would be an infinity, is not defined. The other
  targets compute on with such a value and compare it, for example `1e200 * 1e200 > 1.0` is true there. `to_i` of a
  float outside S64 is not defined (Python gives an integer of any size, Java saturates, C++ does not define it).
- An integer next to a float is converted to a float first, also in a comparison, as in Java and C++. Python compares
  an integer and a float exactly, so that `9007199254740993 == 9007199254740992.0` is false there and true here.
- Floats are not divided (`/` of a float is rejected), and `%` of floats is rejected.
- `%` with a divisor that is not positive is not defined, as in the Java and
  C++ runtimes of Kaitai Struct, where `mod` raises an error. The Python
  target computes a value.
- `substring` with an offset that is outside the string gives what Python gives (`s[from:to]`, clamped, empty if `to` is
  not greater than `from`). Java throws an exception for it, and JavaScript, whose target uses the `substring` of the
  language, swaps the offsets if `from` is greater than `to` and treats a negative one as 0 (read from the code that
  those targets generate, not run); a description that is meant for more than one target keeps the offsets inside the
  string. Where the string is UTF-8 the offsets count characters (the Python target, as the Ada one, counts code
  points; Java counts UTF-16 units, so that they differ for a character above U+FFFF). The Python target emits
  `"<" + name + ">"[a:b]` for `f"<{name}>".substring(a, b)`, which slices the last piece only; the Ada backend gives
  the substring of the whole f-string (`compiler/diff-formats/x_substr_fstr.ksy`, a known difference of
  `scripts/diff-python.sh`).
- A cast of the field of a `switch-on` to a case that the value is not has no value; see "Casts". An argument that is
  outside the range of the parameter of its type makes the stream fail with `Arithmetic_Error` before the call; Python
  does not look at it (`compiler/diff-formats/x_param_range.ksy`).
- `rol` and `ror` rotate by the amount modulo 8. For an amount of 8 or more
  the runtimes of the other targets give results that are not rotations and
  that differ from each other.
- A type that starts with bit fields goes on in the byte that the bit fields
  before it left open, as in the other targets, but only where the stream is
  not certainly at a byte boundary. Where it is (see Fields), `Parse` starts
  with `Align_To_Byte` and has a precondition that no bits are left, which
  changes nothing for the values and lets the compiler fold the widths.
- A bit field whose bit order differs from that of the bit field before it is rejected where the stream may be in the
  middle of a byte (see Fields). The runtimes of the other targets give such a field the bits that the earlier
  field left; `Kaitai.Streams` could only give it the bits that were taken, and the two differ for most data. I could
  not reach the user guide to quote what it says about a change of the bit order inside a byte; the decision rests on
  the runtimes and on the formats of the test suite, which change the order at byte boundaries only.

## Writing

The compiler generates `Write` when it is given `--read-write`; without it
nothing of this section is generated. A parsed value can then be written
again. Every type gets, next to `Parse`,

```ada
procedure Write (This : T; Buffer : Bytes; Target : in out Bytes; W : in out Writer)
with
  Pre  => Valid (This) and then Belongs_To (This, Buffer) and then Is_Valid (W, Target),
  Post => Is_Valid (W, Target) and then Same_Window (W'Old, W);
```

`Buffer` is the buffer the value was parsed from; a type that holds nothing
of the buffer has no such parameter. `W` is a writer of `Kaitai.Writers`
over `Target`, which like the stream keeps the first failure; running out of
room is `Capacity_Exceeded`.

`Write` goes through the fields in the order of the description:

| Field | In `Write` |
|---|---|
| integer, float, enumeration | `Write_U4le (Target, W, This.X)` and the like, the integer as it was read; with a byte order decided at run time `Write_U4 (Target, W, This.Order, This.X)` |
| bit field | `Write_Bits_Int_Be (Target, W, N, This.X)`; `b1` writes 1 or 0 |
| bytes or string with a size | `Write_Bytes (Target, W, Buffer (This.X.First .. This.X.Last))` |
| bytes or string with a terminator | `Write_Bytes_Term (…, Term)`; with `pad-right` and a size `Write_Padded` |
| string with a terminator of more than one byte (`strz` in UTF-16 or UTF-32) | `Write_Bytes_Term_Multi (…, Term)` where the value reads back with the terminator and the writer has room for all of it, else `Write_Bytes`; with a size also `Write_Padded` (see below) |
| `contents` | `Write_Bytes (Target, W, X_Expected)` |
| field of a type | `Foo_Type.Write (This.X, Buffer, Target, W)`; for a type of another description `Foo.Write` |
| field of an opaque type | `Write_Bytes (Target, W, Buffer (This.X_Span.First .. This.X_Span.Last))`, the bytes that its `Parse` read (see "Writing foreign values") |
| field of a type with `size` | `Subwriter (Target, W, To_Size (Size), Sub); Foo_Type.Write (This.X, Buffer, Target, Sub); Join (W, Sub);` |
| field of a type with a `terminator`, padding, or a `terminator` or padding with a `size` or `size-eos` | `Subwriter (Target, W, Size (This.X_Raw), Sub); Foo_Type.Write (This.X, Buffer, Target, Sub); Write_Bytes (Target, Sub, Buffer (This.X_Raw.First + Pos (Sub) .. This.X_Raw.Last)); Join (W, Sub);`, then the terminator and the padding as for bytes (see below) |
| field with `if`, field chosen by `switch-on` | under the same condition (`Has_X`), the variant that is there |
| repetition of a fixed size | the slice, with `Write_Bytes` |
| other repetition | a loop over the cursor that writes each element |
| field with `process` | the bytes as they were in the input |

The loop over a cursor has the invariants `Belongs_To (Position, Buffer)` and
that `W` is valid and has the same window as when the loop began, and the
variant `Decreases => Remaining (Position)`. An element is parsed again with
`Next` to be written.

The rule that `Write` follows: parsing what it wrote gives the same value
again, with the same field values and slices with the same contents. The
output is the input again in the normal case. The differences are these and
no others, all of them follow from what a parsed value keeps: bytes of a
substream with a `size` that the value inside does not use are written as zeros, bits that
no field reads (a description that skips bits) are written as zero, bytes
that follow a terminator in a field with a size are written as the
terminator byte, padding is written with the padding byte whatever was there,
a terminator that `eos-error: false` allows to be missing is written if the
writer has room for it. A description with a parse instance that `Write` cannot
write (see "Parse instances" below) is rejected with `--read-write`. An
element of a repetition is parsed again to be written; if the buffer is no
longer what was parsed, the writer fails with `Validation_Expr`.

Where the section was silent, the compiler does the following.

- A bit field after a field that is not a bit field starts a new byte, like
  the reader. `Align_To_Byte (W)` is the first statement of `Write` exactly
  where `Parse` starts with `Align_To_Byte (S)`, that is where the type that
  starts with bit fields is entered at a byte boundary; elsewhere its bit
  fields go on in the byte that is open, as they do when parsed.
- Bytes or a string with a size and a terminator or padding: `Write_Padded
  (…, Size, Pad)`, the padding byte being `pad-right` or else the
  terminator. Where `pad-right` is another byte than the terminator, the
  value, then the terminator if the size leaves room for it, then the
  padding, since the padding is stripped before the terminator is looked for
  and would otherwise eat the end of the value. The same holds for a field
  with `process`: its raw bytes are padded and cut like any bytes.
- A string with a terminator of more than one byte. Only `strz` of a description gives one (`terminator:` is a single
  byte): 2 zero bytes for UTF-16 and 4 for UTF-32. `Parse` looks for it in units as long as the terminator
  (`Read_Bytes_Term_Multi`, `Terminate_At_Multi`): two zero bytes that straddle two code units are not a terminator, and
  bytes at the end that are not a whole unit never match. A value that was read with a terminator is a whole number of
  units and none of them is the terminator, so `Write_Bytes_Term_Multi` writes it and the terminator, and parsing the
  output gives the value. It fails with `Validation_Expr` and writes nothing if the value would not read back (a part
  of a unit at the end, or a unit that is the terminator: a value that was not parsed), and with `Capacity_Exceeded`
  if there is no room for the value and all of the terminator. Where the terminator may be missing in the input
  (`eos-error: false`, a `size` that the value fills or from which `pad-right` stripped the end, `size-eos`) the
  generated statements write the terminator only if the value is a whole number of units and the writer has room
  for all of the terminator, and the value alone otherwise; a part of a terminator is never written, as it would be
  read as part of the value. The other rules are those of the single-byte terminator: `include: true` writes the
  value as it is; `consume: false` writes the terminator and goes back by its length; with a `size` the value, the
  terminator and then the padding byte follow, or the last byte of the terminator where there is no `pad-right` (the
  bytes after the terminator are not read), and for `include: true` the value and the padding; `pad-right` is
  stripped before the terminator is looked for, except where it is the last byte of the terminator (the Python
  target does not strip it then, and the parser of the compiler follows it); the terminator comes before the padding
  in both cases, so that the padding cannot eat the end of the value. A string that `Parse` accepts is a whole number of units, as UTF-16 and
  UTF-32 are checked, so `Parse` never gives a value with a part of a unit. The Python and the Java target reject
  `--read-write` for such a string (`multibyte terminators cannot be serialized yet`), so there is nothing to
  compare the bytes with; `scripts/diff-python.sh --write` skips `py-bytes` for them and checks write, ada-reread,
  py-reread (the Python parser reads what Ada wrote) and idempotent. A user type cannot have such a terminator
  (`terminator:` of a field is one byte), so the compiler has no statements for a type cut at one; the throw remains
  in the code that writes the cut and in the one that writes a late field.
- Bytes with `size-eos`: the bytes, the terminator if there is one that is
  not included and the writer has room for it, then the padding byte up to
  the end of the window of the writer. The window is the substream of the
  field that contains the value; at the end of a target that is larger than
  the output the padding fills the rest of it.
- Bytes with a terminator and no size: with `include: false` and `consume:
  true` the bytes and the terminator; with `eos-error: false` the terminator
  only if the writer has room for it, as the field may have ended at the end
  of the stream; with `include: true` and `consume: true` the bytes; with
  `consume: false` the bytes and the terminator, after which the writer goes
  back to the terminator (`Seek`): the next field reads it again and so writes
  over it, and a field with nothing after it still has its terminator in the
  output. A target without room for a missing terminator is not an error;
  with `eos-error: true` the terminator was there, and a target without room
  for it is `Capacity_Exceeded`.
- A value of a type that is cut from bytes at a terminator, or with a `size` and a terminator or padding, or with
  `size-eos` and a terminator or padding, can be shorter than the cut it was parsed from: the type reads what it
  needs of the bytes and the rest is lost to it. `Parse` keeps the cut as the component `X_Raw`, a slice of the input
  (`Within (This.X_Raw, Buffer)` is part of `Belongs_To`, so `Write` has the parameter `Buffer`). `Write`
  writes the value into a `Subwriter` over as many bytes as the cut had, so that a field of the type that ends at the
  end of its stream (`eos-error: false`, `size-eos`) finds the end where `Parse` found it, then the bytes of the cut
  that the value did not write, taken from the input at the position where the value stopped, then `Join`. Parsing the
  output reads the same cut, and the type reads the same value from it. After the cut come, as for bytes, the
  terminator if it is not included, and for `eos-error: false` only if there is room (with `consume: false` the writer
  goes back to the terminator), and for a `size` the padding up to the size. A cut that is shortened at a terminator
  after the padding is stripped (`pad-right` that is not the terminator) is followed by the terminator and then the
  padding, as for bytes. The cut of an element of a repetition is not kept, as `Next` does not return it: `Write` reads
  it again from a copy of the cursor with the statements that `Parse` has, before it parses the element. The cut of a
  field that is chosen by `switch-on` is one component of the field. A value of a type with `size-eos` (no terminator,
  no padding) is written directly: nothing follows it in its stream, so what it does not read is not written and a
  field around it that has a `size` or a terminator writes it from its own cut.
- A field whose type is chosen by `switch-on` writes the variant that is
  there. A switch of integers has one component, of the widest type of its
  cases, and does not keep which case read the value. `Write`
  evaluates the `switch-on` again from `This`, as the Python and the Java target do,
  and writes the value with the width, the sign and the byte order of the case that
  applies, so that reading it back gives the same value. Where the cases are not all of
  the same type the value is first compared with the range of the type of the case; a value
  outside it is not what `Parse` read, and the writer fails with `Validation_Expr`. A
  switch with no `_` case writes nothing where no case applies, as `Parse` read nothing. The
  `switch-on` must be an expression that `Write` can compute (not `_io`, see below),
  and no case may be a bit field.
- `contents`, parameters, `Parent_X`, `Root_X` and `Order` are not parsed
  from the input again: `contents` is written from its constant, the others
  are not written. Instances are not written. `valid` is not checked again.
- A size or a condition that the expression of a field needs is computed
  from `This` as in `Parse`; where it is not defined, the writer fails with
  `Arithmetic_Error`.
- A type that contains itself, or is part of a cycle of types, has the parameter
  `Depth` in `Write` as in `Parse` (see "Writing types that contain themselves"
  below). The compiler rejects `--read-write` for a field in such a type that is
  cut from bytes, has `process`, or whose type depends on a value, and for
  elements that are written with `_index` or can read nothing. It also rejects a
  terminator that is included but not
  consumed, a value cut from bytes with a size and a terminator or padding in a type that is in a cycle,
  `contents` with a condition, a field with a condition whose type
  depends on a value and has no `else`, a switch of integers of different types
  that has a bit field as a case, and expressions that use `_io` other than `_io.size`, `_io.pos` and `_io.eof`.

A field of an opaque type is written from the bytes that its `Parse` read, which `Parse` keeps as the component
`X_Span`; see "Writing foreign values". The compiler rejects an opaque type that is a case of a `switch-on`, or an
element of a repetition that is not cut at a terminator.

#### Parse instances

An instance with a position (`pos`) is written at its position in the stream (the window) of its type: `pos` counts from
the start of that stream. The instances of a value, and of every value that lies in the same stream, are written after
**all** of the fields of the stream, never in between: an instance replaces what is at its position, so a field that
followed the value that has the instance would otherwise replace it (the Python target writes the instances of a nested
value right after the fields of that value, and its output is another value then; see `python-window-over-instance` in
`scripts/diff-python.sh`). A field with a `size` is a stream of its own: the instances of the values inside are written
into the window of the field, before the window is joined to the stream of the parent.

A type that writes parse instances, or has a field in the same stream of such a type (a nested type, an element of a
repetition, a case of a `switch-on`; a repetition is walked again from its cursor), has three operations:

- `Write_Seq (This, Buffer, Target, W)` writes the fields, and for a field of such a type calls `Write_Seq` of it;
- `Write_Instances (This, Buffer, Target, W)` writes the instances of the value and of the values that lie in its
  stream, each at its position, and leaves `W` where it was (`Seek`; the bytes between what was written and a position
  beyond it are zeros, `Kaitai.Writers.Seek_Zeroed`, which fails with `Capacity_Exceeded` where the target is too
  short);
- `Write (This, Buffer, Target, W)` is the operation to call: `Write_Seq`, then `Write_Instances`.

A caller of the nested type calls `Write`; `Write_Seq` and `Write_Instances` are public only because the owner of the
stream calls them (the type that has the field, the top-level type, or the code that writes a window): call `Write`, not
these. A value in a window (`size`) calls the `Write` of its type inside the sub-writer. A type that has no instances,
and none in its stream, has `Write` only, as before: the generated code of a description without parse instances is
the same as before.

*What is written.* An instance that `Parse` does not keep is not in `T`, and `Write` parses it again from `Buffer`
anyway (that is what its procedure does). It writes the bytes of `Buffer` that this parse passed over, the same as
`X_Span` for an opaque type: from the position of the instance to where the parse ended (for an instance with a `size`
the whole window, for a repetition the bytes of all elements, `Kaitai.Streams.Span`). It does not write the value again
through the `Write` of its type. The output then holds the input at that position, also the bytes that the value does
not read (the bytes after the terminator of a string with a `size`, the unused rest of a window, unused bits), and two
instances that overlap write the same bytes there, so that the order in which they are written does not matter and
every instance reads back what it read. Written from its value, an instance that writes filler (those bytes as zeros, or
as the terminator byte) would replace the bytes that another one reads: with the value of `x_inst_clash` (two instances
with a `size` of 4 that read one or two bytes, windows that overlap, the elements of two shifted repetitions, and the
`body` of the `seq`, whose bytes an instance with a window covers) 179 of 226 inputs of the data read back as another
value, 127 of 160 with `x_inst_span`, with the bytes of the input none of 386. An instance of a type without `size` whose
value has instances of its own that point somewhere else in the stream (`x_inst_span`: `holder`, a `head` with an
instance `far`, and its `leaf` with an instance `back`) writes those after its bytes: `Write_Instances` of the value,
which is the value that was parsed again; inside a `size` they lie in the bytes of the instance already. The bytes after
the end of the data that an instance reads (`size-eos`, `repeat: eos`, `eos-error: false`) end where the data end, so
the output is as long as the input where an instance reaches the end.

An instance that `Parse` keeps (the `seq` needs it, see "Instances with a position that the `seq` needs") is written
from its value, first, so that the bytes of the others replace it where they overlap: `Parse` keeps no bytes for it, and
a setter that changes the value would have to be able to write it (a type that has parse instances has no setters, see
"Changing a value", "No setter"). A kept instance whose type writes bytes that it does
not read would replace the bytes that another instance reads, so the type is rejected with `--read-write` then
(`compiler/rejected/write_kept_instance_filler.ksy`); the kept instances of the suite are integers, strings and
repetitions of integers, and none is rejected.

*Where an instance that the `seq` needs lies.* Its `pos` is evaluated as for any instance, from the values of the type, and
the instance is written there. Where `pos` depends on `_io.pos` or `_io.eof`, itself or through the instances and value
instances that it needs (`instance_in_repeat_expr`, `instance_in_repeat_until`, `x_kept_valid`), the position is that of
the stream where an expression of the `seq` first needed the instance (the start of a field, after the first element of a
`repeat-until`), which `Write_Instances`, after all of the fields, cannot know: `Write_Seq` and `Write_Instances` are two
procedures, so a position that `Write_Seq` takes at that place would have to be an `out` parameter of every `Write_Seq`
and of every caller of it. So `Parse` keeps the position: the component `X_At` (a `Kaitai.Types.Length`, 0 where the
instance is not read) is set from `Kaitai.Streams.Pos` of the copy of the stream that reads the instance, after the move
to the position, and `Write` moves to `X_At` (`Seek_Zeroed`) and writes the value. The component exists only with
`--read-write`, and only for such an instance; without the option the generated code is the same as before. The stream is
the one that `Parse` was given, so the position counts from the start of the stream of the type, as `pos` does (inside a
`size` from the start of the window). An alternative that was built and measured, and is not in the compiler: `Parse` keeps the bytes of the instance too (`X_Span`, the slice that the read passed over,
`Kaitai.Streams.Span`) and `Write` writes them, as for an instance that `Parse` does not keep, which would allow a kept
instance whose type writes bytes that it does not read (now rejected, `write_kept_instance_filler`). It costs more in
every measure and does not prove cleanly:

| | `T'Size` (bits) without the option, `X_At`, `X_At` and `X_Span` | instructions of `Parse` (same three) | instructions of `Write` (`X_At`, both) | lines, `X_At` | lines, both | checks, `X_At` | checks, both | seconds, `X_At` | seconds, both |
|---|---|---|---|---|---|---|---|---|---|
| `x_inst_pos` | 1200 / 2120 / 3144 | 663 / 701 / 764 | 1002 / 1336 | 257 + 515 | 279 + 531 | 187 | 210 (2 not proved) | 75 | 177 |
| `x_kept_valid` | 208 / 272 / 400 | 196 / 209 / 209 | 178 / 198 | 78 + 172 | 80 + 174 | 46 | 48 (2 not proved) | 12 | 41 |
| `instance_in_repeat_expr` | 416 / 480 / 608 | 140 / 148 / 158 | 329 / 371 | 115 + 304 | 117 + 306 | 67 | 70 | 12 | 12 |

Cachegrind on x86-64, `-O2`, checks left out, a loop of 20000 `Parse` and `Write`, as above; the proof with the
settings of the repository, an empty cache, `-j2`; `T'Size` is that of the record, which the 64-bit components also
align. With both components the postcondition of `Parse` (the slice `X_Span` lies in the buffer) is not proved for an
instance that is read in the first turn of a `repeat-until` loop (`x_kept_valid`, `x_inst_pos`: two checks that the
provers do not show in 5 seconds; a loop invariant that mentions the component would be needed). A value that a
setter changes could be written at `X_At` by `Write` as it is; with the bytes it could not, which is the reason
that is stated for the other kept instances. A step that changes what lies before an instance with `_io.pos` would have to
change `X_At` too, since the position is that of the input: `Write` writes where `Parse` read. No step does: a type that has
parse instances has neither setters nor a builder.

The consequence for the builders (Building a value): a value that was not parsed but built has no input bytes. An instance of
it would have to be built from its value, with the order and the filler problem above, and is not possible with this design,
so a type that has parse instances has no builder.

*Failure.* If the instance does not parse (a position or size beyond the data, a `valid` that does not hold), the writer
fails with the reason of the instance (`END_OF_STREAM` for a position or size beyond the data, `Validation_Expr` for a
`valid` that does not hold), as `_fetch_instances` of the Python target raises. The alternative, that an instance that
does not parse is not written, was measured (`scripts/diff-python.sh --write --inputs 400` on 13 descriptions with
instances, 5213 inputs, 4549 of them parsed by the writer): `Write` fails for 1459 inputs, with the alternative for 39.
But the 1420 outputs that the alternative adds do not read back as the input: of 1427 inputs with an instance that
fails, the output has the same failure for 1205, another failure for 134, and reads without failure, as another value,
for 81 (the writer still fails for 7). The Python target fails too. So the writer fails: an input whose instance does
not parse is not a value that can be written. Inputs that parse and have an instance that does not were written before
instances were written (without the instance); they fail now (`CHANGELOG.md`, Changed).

An instance whose `pos` uses `_io.size` lies at a position that is counted from the end of the stream. The position is
the same in the output only if the stream is as long there as in the input, so after such an instance the writer
writes zeros up to the size of the stream of the input (`Seek_Zeroed (Target, W, Size (This.Io))`), where the
instance does not reach the end itself. Without them the output of `x_inst_from_end` read back as another value for
150 of 171 inputs.

An instance whose size or position is not what the output gives (a position beyond the end of the data, which `Parse`
reads as nothing, for an instance that reads nothing) writes nothing, and a repetition without elements does not move
the writer.

*Instances that read the stream of the top-level value or the window of a field.* An instance with `io: _root._io` in
a type under the top-level type (the data of an entry of a table, at an offset in the file) does not lie in the stream
of its type, so `Write_Instances` of the type cannot write it: the writer of the type may be that of a window
(`size`), and a second writer over the stream of the top-level value would fill the gaps before its position with
zeros over what is written. `Write` of the top-level type therefore ends with one more pass, `Write_Root_Instances
(This, Buffer, Target, W)`, with its own writer, which is the root stream of the output. Every type that has such an
instance, or holds a value of such a type, has the procedure. It goes into the fields of the value (also those in a
window, the cases of a `switch-on` and the elements of a repetition) and into its parse instances (one that `Parse`
keeps from `This`, any other parsed again), calls the procedure of each value, and writes each instance of its own
that reads `_root._io`: the instance is parsed again from `Open (Buffer)`, the writer moves to its position
(`Seek_Zeroed`), and the bytes of `Buffer` that the parse passed over are written, as for an instance of the stream of
the type. The pass leaves the writer where it was.

The position is the one in the input. That it is the right one in the output was measured before the pass was built:
in no output of `Write` does a field start at another offset than in the input (249 tests of the suite, 13221 outputs
of the descriptions under `compiler/diff-formats`); the length can differ (bytes at the end that nothing reads are
not written; a missing terminator is added at the end of the last field), so an instance can lie behind what the
fields wrote, and `Seek_Zeroed` fills the gap.

What the pass costs was measured on a file of the layout of `game/quake_pak` (bodies of 64 bytes, then the index),
by counting instructions: `Write` takes 1925 instructions for each entry with 1000 entries and with 10000, and 749 of
the same description without the bodies, so the pass grows with the number of instances and not faster (1.5 ms
against 0.6 ms for the 1.3 MB of 10000 entries). On inputs made for the seven formats of the gallery that the pass
gives back (1407 inputs, 991 that parse) every output of `Write` reads back as the input, in Ada and in the Python
target, and a second `Write` gives the same bytes; the bytes differ from those of the Python target only where an
instance does not read all the bytes it covers (`quake_pak`, the name of an entry after its terminator: Ada keeps the
bytes of the input, Python writes zeros) and where the comparison cuts the output of Python
(`gpt_partition_table`, a position counted from the end).

The pass does not reach, and the description is rejected with `--read-write`, where the type with the instance (or a
type that holds it) is the type of a field with `process`, of a repeated parse instance, of a parse instance whose
type depends on a value, of a parse instance with an `io` of a field, or of a member of a type that `Parse` reads
inside itself or that is part of a cycle; where the instance is one that the `seq` needs; where its `pos` uses `_io`; and where the
instance has `repeat` and its elements hold such instances themselves. An instance that reads `_root._io` in the
top-level type is one of the stream of that type and needs no pass.

*Instances whose type holds the type that has them.* A type can contain itself only in a parse instance that `Parse`
does not read: the entry of a directory with the entries of its children at offsets in the file
(`serialization/microsoft_cfb` of the gallery), a node with the offset of the next one. `Write` of such a type is
that of any type, since its fields do not hold the type; `Write_Instances`, and `Write_Root_Instances` where the
instance reads `_root._io`, parse the instance again and call themselves for its value. Both have the parameter
`Depth` then, with `Subprogram_Variant => (Decreases => Depth)`: `Write` passes `Max_Depth`, the call for the value
of an instance passes `Depth - 1`, and where `Depth` is 0 the writer fails with `Limit_Exceeded` and nothing more is
parsed. The parse of the instance has its own limit, the `Depth` that `Parse` stored in the value, so a chain of
offsets that does not end (`cast_to_top` of the suite, whose instance is a value of the type at a fixed position)
ends `Write` with `Limit_Exceeded` after `Max_Depth` levels, as it ends the accessor of the instance (the Python
target does not read such an input either). Proving the end of the recursion from the stored `Depth` alone,
without the parameter, was tried on `cast_to_top` and is proved too (`Decreases => Depth (This)`, with a
postcondition of `Parse` that says the value holds the `Depth` it was given); the parameter was kept, because it
leaves `Parse` and its contract as they are for every type that contains itself, also without `--read-write`, and
does not depend on each type of a group storing a depth. The work grows with the number of values under the value:
a tree is written once for each node, a value that two instances reach once for each way to it. An instance whose
type is part of a cycle of types that the generator breaks (its procedure is in the package `Deferred`) is still
not written, and the description is rejected with `--read-write`.

An instance that reads the window of a field (`io: x._io` of a field of its own type, `io: _root.x._io` of a field of
the top-level type) is written by the same pass, in the top-level type too. The window lies in the output where it
lies in the input, and so does the instance in it: it is parsed again from `Open (Buffer, Window)`, and the writer
moves to `Kaitai.Streams.Offset (Inst_Start, Buffer)`, the number of bytes of the buffer before the byte where the
parse of the instance began. `Write_Root_Instances` of a type under the top-level type takes the windows of the root
that its instances, or those of the values under it, read (`Root_X_Window`, as the procedure of the instance does);
the top-level type passes them from its record. The instance is written after the field that has the window, so its
bytes replace what the value of the field wrote there; they are the same bytes unless the value was set to another
one. Four descriptions are generated with `--read-write` again for it: `network/hccap` of the gallery,
`instance_io_user` of the suite, `x_io_window` and `x_inst_beyond`.

*Not written*, and so rejected with `--read-write`: an `io` that is not the stream of the type, `_root._io` or the
window of a field (the model has no stream for it, and the description is rejected without the option too), a position
that depends on `_io.size` in a type that keeps no stream, a type that contains itself or is part of a cycle of types,
an instance of the type that has it (through the types of fields and of instances; a parameter of the type that has
the instance is no way, since no `Write` of the instance writes it: `enum_to_i_class_border_1`), one with `process`, a
type that depends on a value, a type that is cut from bytes at a terminator or padding, and a type that is used in the
stream of a type of a cycle, or as the rest of a stream (`size-eos`), where the writer cannot know where the stream
starts and ends when the instances are written (types of a cycle are written in several parts, and the extent of a
`size-eos` field is not known to the writer). A description with such an instance has no `Write`: the compiler rejects
it with `--read-write` and names the instance. Before, such an instance was left out of the output, and the bytes that
only the instance reads were zeros there or missing at the end, without a message (measured on the gallery:
`network/hccap`, `game/quake_pak` and `archive/mozilla_mar` were written without the data that their instances read).
Without the option the description is generated as before, with `Parse` and the procedure of the instance.

*Names.* The instances are not called by name in `Write_Instances` except the cursor of a repetition, and that name is
qualified by the package where a variable of the operation has the same name (`Pkg.W (This, ...)`); the reads of the
others are made in a block of their own with the variables `L`, `Result`, `Inst_Start`, `Inst_Span`. Before the
instances were written (ed67c51) no name of a member clashed with a name in `Write`: the 336 descriptions of a stress
test (a field, a value instance, a parameter and a parse instance in turn, with each name of a variable or a parameter
of `Parse` and `Write`: `w`, `target`, `buffer`, `this`, `back`, `sub`, `outcome`, `position`, `element`, `number`,
`result`, `l`, ...) generated 336 with and 280 with `--read-write` (the others have a parse instance that the `seq`
needs, which was rejected) and compiled without a message, so there was nothing to repair for the code without the
option. The component `X_At` of a kept instance (see above) is a name that the generated code derives, with the option, for an instance of which `Parse` keeps the position: a member of the type that has the name (a field `ready_at` next to an instance `ready`: `x_inst_pos`) gets the suffix `_Field`; the names of the other members are as they were (`x_inst_names` generates the same code as before). With the first version of the instances a parse instance `w` made a procedure `W` that `Write` called as
`W (This, Buffer, ...)`, which is the writer parameter, and the code did not compile; that is fixed.

**Cost and alternatives.** Four ways to write the instances were built and measured, on the generated code of `x_write_inst`, `x_inst_nest`,
`x_inst_order`, `instance_std`, `write_model`, `x_inst_clash` and `x_inst_span` (cachegrind, `-O2`, checks left out,
instructions of one `Write`, a loop of 20000 calls of `Parse` and `Write` minus the same of `Parse`; GNATprove
`--level=1 --timeout=5`, each description with an empty cache, `-j2`, the machine otherwise idle; lines of the body and
the specification):

1. the instances written inline at the end of the `Write` of each type: wrong, since the instances of a nested value are
   written before the fields that follow it in the parent, which replace them (181 of 187 inputs of a description with a
   nested value that has an instance read back as another value). `x_write_inst`: 321 + 544 lines, 194 checks, 70 s,
   1470 instructions;
2. one procedure `Write` with a parameter that selects the pass (the fields, then the instances): `x_write_inst` 393 + 568
   lines, 216 checks, 58 s, 1595 instructions, more of all than 3, and a parameter that every caller must get right;
3. `Write_Seq`, `Write_Instances (..., Plain)` and `Write`, the instances written from their values in two sweeps, those
   that can write bytes that they do not read first (the state before this change): sound where the order of the
   instances decides what is read back, but not for two instances that both write such bytes and overlap, and not where
   the bytes of an instance replace a field of the `seq` that follows its window: 179 of 226 inputs of `x_inst_clash` and
   127 of 160 of `x_inst_span` read back as another value;
4. `Write_Seq`, `Write_Instances` and `Write`, the instances that `Parse` does not keep written from the bytes of the input
   (what this section describes): no order, no sweeps, no parameter `Plain`; none of the inputs of `x_inst_clash` and
   `x_inst_span` read back as another value (386 inputs), and none of any other description measured.

| | lines 3 | lines 4 | checks 3 | checks 4 | seconds 3 | seconds 4 | instructions 3 | instructions 4 |
|---|---|---|---|---|---|---|---|---|
| `x_write_inst` | 378 + 652 | 454 + 648 | 222 | 239 | 54 | 71 | 1564 | 1704 |
| `x_inst_nest` | 519 + 794 | 586 + 790 | 307 | 323 | 102 | 104 | 1340 | 1332 |
| `x_inst_order` | 110 + 181 | 140 + 179 | 58 | 67 | 9 | 19 | 689 | 612 |
| `instance_std` | 64 + 155 | 74 + 153 | 28 | 31 | 4 | 6 | 301 | 276 |
| `write_model` | 397 + 979 | 408 + 977 | 294 | 298 | 87 | 91 | 1922 | 1901 |
| `x_inst_clash` | 377 + 559 | 425 + 557 | 217 | 232 | 50 | 76 | 2134 | 1511 |
| `x_inst_span` | 343 + 674 | 393 + 670 | 197 | 214 | 36 | 55 | 1607 | 1379 |

Writing the bytes costs a few lines more in the body (an instance is read in a block of its own where way 3 called its
procedure: 3 to 27 percent more lines of the body), 1 to 16 percent more checks and, on an idle machine, up to 26 seconds
more proof time (`x_inst_clash`, 50 to 76); the instructions of `Write` go from 11 percent fewer to 9 percent more (an
instance is not written through the `Write` of its type: `x_inst_clash` 29 percent fewer). Parse is the same. A
description without parse instances has the same code in all four ways (`x_terminators`: 49 checks, 736 instructions).
Way 4 is taken: it is the only one that reads back what it wrote for every instance and every order, and it needs
nothing of the order of the instances.

Where the bytes of the input are not the right bytes, the instance has to be written from its value: that is the case of
the instances that `Parse` keeps (above), and it would be the case of an instance of a value that a later step builds
instead of parsing; a type with parse instances has no builder (Building a value).

`examples/write_model`, `examples/set_model` and `examples/build_model` are
generated with `--read-write`; a file `options` in the directory of an example holds the options that
`scripts/generate-examples.sh` gives the compiler.

### Changing a value

With `--read-write` a parsed value can be changed number by number and written again. `T` stays private and is not
built field by field: there is one procedure for each number that nothing else depends on, one function `Check` that
says whether the changed value can be written, and `Write` requires `Check`.

```ada
Parse (R, Buffer, S);                         --  R is valid, and Check (R) holds: Parse establishes it
if Valid (R) then
   Set_Version (R, Buffer, 3);                --  the other fields keep their values
   Set_Mode (R, Buffer, Mode_Run);            --  an enumeration is set by its label
   if Check (R) then                          --  the description accepts what was set
      Write (R, Buffer, Target, W);           --  requires Valid (R) and Check (R)
   end if;
end if;
```

A caller that parses and writes without setting anything needs no extra line: the postcondition of `Parse` is
`(if Valid (This) then Check (This))`, so `Write` after `Parse` is proved as before (`examples/write_model` and the
other examples that are generated with `--read-write` are proved unchanged in their callers). A caller that sets and
does not test `Check` is rejected by GNATprove (`Write` has `Check (This)` in its precondition); see the example
`examples/set_model` and its tests (`tests/host/set_model_tests.adb`).

**Setters.** `Set_<Field> (This : in out T; [Buffer : Bytes;] Item : <type>)`, with `Inline`. Its precondition is
`Valid (This)`, `Belongs_To (This, Buffer)` for a type that has views of the buffer (it takes the buffer as
`Parse` and the accessors of such a type do), and `Has_<Field> (This)` for a field with an `if`. The postcondition says
that `This` is valid, that `Belongs_To` holds, that the accessor of the field returns `Item` and that the accessor of every
other stored member returns what it returned before (`X (This) = X (This'Old)`; a slice or a nested value with the
`=` of its package). The frame is stated one by one, because the accessors are expression functions in the private part
that a caller cannot see. `Valid` stays true after a setter, and so do the accessors: a value that fails `Check` can still
be read; it cannot be written.

| Field | Setters |
|---|---|
| integer, bit field (`bN`) | `Set_X (Item : U8 ...)` of the stored type; for a bit field `Item < 2 ** N` is in the precondition |
| Boolean (`b1`, `type: bool`) | `Set_X (Item : Boolean)` |
| enumeration | `Set_X_Value (Item : <integer>)` (what the data hold, a number that is no label too) and `Set_X (Item : X_Enum)` (a label; not for an enumeration with a value above `S64'Last`) |
| float | `Set_X_Bits (Item : U32 or U64)`: the bits that the data hold; there is no setter for a float value, as the library has no conversion from a float to its bits |
| value of a type of the description (`type: header`) | `Set_X (This, [Buffer,] Item : Header.T)`, see "Nested values" below |

**What `Check` tests.** `Check (This) = Valid (This) and then <terms>`, an expression function in the private part
(it needs no more than the stored members: no re-parse and no loop). The terms:

- the `valid` of every field that has a setter (`eq`, `min`, `max`, `range`, `any-of`, `in-enum`, `expr`), as the
  generated `Parse` tests it. A `valid` that reads bytes or a float is not stated; the field has no setter then.
- the `if` of a field that has a setter that its condition reads: `Has_X (This) = (<the condition>)`. `Write` writes a
  field that has an `if` exactly where `Parse` found it (the flag `Has_X` that `T` keeps), so a number that the condition
  reads can be set, and `Check` fails if the condition no longer agrees with the flag. The flag itself is not changed: a field
  that is not there cannot be put there, and a field that is there cannot be removed, because a field that is added would
  have no value (there are no setters of the elements and of `bytes` and `str`).
- the `size` of a field of bytes or a string, where the size is the plain size (`size: expr` with no terminator and no
  padding): `Size (This.X) = <size expression>`. A length field can be changed, and `Check` fails unless the slice is of the
  new length. A shorter slice is not made by a setter (there is none for bytes and strings).
- the nested value of a field: `Check` of a type that has setters includes `Child.Check (This.Field)` for a field of a type
  that has setters (a type that has none keeps it in `Valid`, as before), so a `Check` of the parent holds only where
  the children's hold, however a child was changed. Every other call of the `Write` of such a type (a repetition, a late
  field, a `switch-on` case, a value cut from bytes) is guarded in the generated body by
  `if Child.Check (X) then ... else Kaitai.Writers.Fail (W, Validation_Expr)`, and costs a few lines.
- the relations of the parent that read a nested value that was put back: the `size` of a field of bytes or a string, an
  `if`, the `valid` of a number of the parent that reads it (`valid: expr: _ >= pair.lo`; the term is stated even where
  that number has no setter) and, for a type cut with a plain size, the room (below).

**Nested values.** A field of a type of the description that has setters, read directly or cut from bytes of a plain
size, is put back as a whole: `Set_Hdr (This, [Buffer,] Item : Header_Type.T)` with the precondition
`Valid (This)`, `Header_Type.Valid (Item)` and, if the type has views of the buffer, `Header_Type.Belongs_To (Item,
Buffer)`, and the postcondition `Header_Type."=" (Hdr (This), Item)` and the frame of the other members. A type that has
views also gets the accessor `Hdr (This, Buffer)`, which says that its result is valid and belongs to Buffer. A caller
changes a nested value like this (a caller that does it at two levels, and one that keeps a third field, are proved):

```ada
declare
   H : Header_Type.T := Hdr (R, Buffer);
begin
   Header_Type.Set_Version (H, 3);
   Set_Hdr (R, Buffer, H);               --  nothing else of R changed
end;
```

Where the nested value comes from the same buffer: `Belongs_To (Item, Buffer)` can be proved only for a value that was
derived from that buffer, so a caller that takes the value from one buffer and puts it into a record parsed from another
is rejected ("precondition might fail, cannot prove `Header_Type.Belongs_To (Item, Buffer)`"), and one that does not call
`Check` before `Write` is rejected as before ("cannot prove `Header_Type.Check (This.Hdr)`"). The limit: a slice does not
say which buffer it is from, only that it lies within one of that size, so two buffers of the same size at run time are
not told apart by the contract; `Write` writes what the slices hold, as it does for any parsed value.

A relation of the parent that reads the nested value is in `Check`, or the field has no setter. `size: hdr.len` and
`if: hdr.flag != 0` are the terms `Size (This.Data) = hdr.len` and `Has_Opt (This) = (hdr.flag /= 0)`, with the
conditions under which the expression is defined in front (`... and then ...`), so that `Check` holds exactly where a
`Parse` of the written bytes gives the value. A type that is cut from bytes with `size: hdr.len` is written into a
window of that size, and the bytes that it does not use are written as zeros: it is settable if it writes the same
number of bytes whatever it holds (every field a number, or bytes or a string of a literal size, or a nested value of
such a type; no `if`, repetition, bit field, instance or `process`), and `Check` says `hdr.len >= <that number>`. The
`Parse` of such a type says that it consumed that number of bytes (`Kaitai.Streams.Pos (S) = Kaitai.Streams.Pos
(S'Old) + N` in its postcondition), which the `Parse` of the parent needs to prove that term; the types of its nested
values say the same, since its own `Parse` needs it of them. A cut at a terminator or
with padding, which keeps `X_Raw`, is not settable as a whole. The argument of a nested type that is a value of a type
(`two: cast(hw)`) reads the value in the other type through a copy, so a field that is passed on as an argument has no
setter, as a number does not. The fields of a nested value are not set one by one from the parent: there are no path
setters.

**No setter.** A number gets a setter only if no construct of the description reads it that `Check` does not state.
The accessor of a field that gets none says why in its comment (`It has no setter: ...`). The reasons are:

| Reason | Why |
|---|---|
| read by a `repeat-expr` or `repeat-until`, a `switch-on`, a `process`, a byte order, an argument of a nested type (also a value of a type), the `valid` of another field that `Check` cannot state, a parse instance, or a read through `_parent` or `_root` | the number is a count, a case, a key or a value that the bytes after it depend on; changing it would change how they must be written, and `Check` does not restate that (a repetition would need `Count (Items) = <count>`, a `switch-on` the case that was parsed, and so on) |
| the field follows a field with `consume: false` | the terminator that the earlier field stopped at is the beginning of the bytes of the later fields, so the later fields are read by the terminator search (`x_cut_bytes`, `x_cut_term`, `term_strz_utf16_v1`: setting `mark` changed what the earlier field read) |
| the type has parse instances, or a type nested in it has (at any depth), is opaque, is part of a cycle, takes the byte order from a value, or has a `process`, a `switch-on` field or values of other types (parameters, `_parent`, `_root`) | the type is not covered in this step; its fields have no setters, but the nested types of a covered shape do. A parse instance of a nested type that lies in the stream of its parent reads bytes by position: `x_inst_bits` has `n` at position 0 of the stream, so the first field of the parent is read by it, and setting it gave a value that did not read back |
| the `valid` of the field reads bytes or a float | `Check` cannot state it |

A `contents` field has no setter; bytes, strings and the elements of a repetition are not set in this step. A type with
a repetition has setters for its other numbers: the postcondition of a setter keeps the count of the repetition
(`Items_Count (This) = Items_Count (This'Old)`), not its elements, which are read from the buffer by the cursor that the
value keeps, and no number that the repetition reads can be set (the count, the `repeat-until`); a nested value or a number
that comes after the repetition is written where `Parse` found it. Shrinking a repetition to the count that was set was
not tried here (it stays with the setters of elements).

**Soundness.** Where `Check` holds, `Write` writes bytes that `Parse` reads back as the value that was set: the
accessors return what they returned, and the fields that were not set are as they were. That is tested for the
setters: `scripts/diff-python.sh --set` sets the first eight fields of the top-level type of every description that has
setters, with up to eight values each (the old, 0, 1, +1, -1, the greatest, labels), and compares the dump of the value
that was set with the dump of what was written and read again, in Ada and in Python (compiler/README.md). Its first run
over the suite and `compiler/diff-formats` found three classes of fields that `Check` did not protect (a field after a
`consume: false`, a field read by the instance of a nested type, the names of unnamed fields in the harness itself), which are the
rows of the table above and the reason for the harness. The script also sets the fields below the top level, through the
setter of each level from the inside out (the value is taken with its accessor, changed, put back), to a depth of three, with
at most four fields of each type and sixteen in all for a description; the lines of the instances of the values on the way
down are left out of the comparison with the input, as they read what was set. The first run with them found the argument
of a nested type that is a value of a type (`x_whole`, `params_pass_usertype`, `imports_cast_to_imported`), where a copy of
the value is read in another type, which is a reader now, and a setter that the dump program had for an opaque type that the
generated code treats as opaque (the dump program reads the description with an import in place of `ks-opaque-types`).

**Why this form, and what it costs.** Three questions were settled by building alternatives by hand (the prototypes of
the preparation step, `P0`, in crates of four fields (`fields4`), of fields with `valid` and `contents` (`flat_chk`), of a
nested value (`n_*`) and of a repetition (`r_a1`); GNATprove at `--level=1 --timeout=5`; the instructions are cachegrind
counts per record of parse, one change, write. They were not rebuilt in the emitter; only the chosen form was):

1. How `Write` requires `Check` without breaking the callers of today. Chosen: the postcondition of `Parse` gives `Check`
   and `Write` requires it (235 instructions in `flat_chk`, 55 checks). The alternatives: a flag that a function
   `Checked` sets inside `T` (269 instructions, 65 checks, and every existing caller needs one more line to call it);
   `Check` in the precondition of each setter (238, 54); a `Write` that checks and fails at run time (237, 57; the
   failure is not visible to the prover, and the caller learns of it from the status of the writer, which `Write` of today
   reports only for the target). A caller that parses and writes needs no extra line with the chosen form; one that
   sets and does not test `Check` is rejected (`Write` after `Set_Version (R, Input, 7)` on `examples/set_model`:
   "precondition might fail, cannot prove `Version (This) <= 3`"; with `if Check (R) then` it is proved).
2. What `Check` tests: see above. `Check` is arithmetic on the stored members for numbers, enumerations, `valid`, `if`
   and the plain `size` (no re-parse and no loop); a string slice would need a scan (no terminator inside), so strings
   and bytes are not set in this step.
3. The form of the setter: one setter for each field on the private `T` (chosen; 55 checks in `fields4`, 144 instructions)
   against one setter that takes a record of all fields (24 checks, 150 instructions). For a nested value, measured on
   `x_set_nest` (two levels, a label string that has a slice) in the emitter, proof with an empty cache and `-j2` in one
   session (the load was 8 to 9, so only these three are comparable): no setter for nested values 679 lines, 3580 checks,
   102 s wall and 174 s CPU; `Set_Hdr (This, Buffer, Item : Header_Type.T)` (chosen) 723 lines, 3596 checks, 111 s and 189 s;
   path setters `Set_Hdr_Version` and the others (six, built by hand for depth two) 767 lines, 3704 checks, 125 s and 203 s.
   Parse, change `hdr.version`, `Check`, write is 688 instructions with either (cachegrind, per record; the text of the
   object is 354964 and 355172 bytes). The path setters grow with the leaves and the depth, the whole-value setter does
   not, and a caller that changes several fields of the value puts it back once. A first measurement of the path setters,
   566 s against 89 s, was the cold start of the first `gnatprove` of the session, which is slow whatever it proves, and was
   repeated.

The numbers of this step, on `examples/set_model` (a record of 14 bytes with seven fields; host, `-O2 -gnatn -gnatp`,
cachegrind): parse and write 564 instructions before and after (the contracts are not executed, so `Check` costs
nothing to a caller that does not set); parse, `Set_Version`, `Check`, write 589 (25 more); `T'Size` 384 bits before and
after (the setters add no component). The code that is generated without `--read-write` is the same, file by file, as
before (1052 files compared).

The proof pays for the setters and for `Check`: the lines grow, and so do the checks. Seconds of `gnatprove` with
`--level=1 --timeout=5`, `-j2` and an empty cache for the generated package of one format together with the checks of the
library that the project proves, before (a85202e) and after, with `--read-write` (wall; the CPU seconds are about twice
that):

| Format | Lines | Checks | Seconds |
|---|---:|---:|---:|
| `bits_simple` | 265 to 472 | 3501 to 3853 | 94 to 99 |
| `bits_enum` | 191 to 250 | 3488 to 3510 | 79 to 77 |
| `enum_0` | 164 to 240 | 3473 to 3496 | 79 to 80 |
| `enum_1` | 331 to 407 | 3493 to 3516 | 79 to 82 |
| `if_struct` | 503 to 602 | 3523 to 3556 | 93 to 95 |
| `fixed_struct` | 518 to 837 | 3560 to 4381 | 90 to 169 |
| `params_def` | 184 to 215 | 3474 to 3485 | 79 to 80 |
| `repeat_n_struct` | 349 to 391 | 3507 to 3519 | 84 to 84 |
| `user_type` | 212 to 255 | 3474 to 3485 | 77 to 81 |
| `x_set_flat` (every kind of number field) | 435 to 695 | 3538 to 3910 | 106 to 167 |

The formats with few number fields pay a few seconds; the ones that have many (`fixed_struct`, `x_set_flat`) take about
as long again. Every setter states the unchanged value of all other fields in its postcondition, so n setters state about
n squared equalities; that is the probable cause, it was not measured separately. The first run (`bits_simple` before,
564 s) is not comparable (the cause was not found) and was repeated (94 s). Every setter and `Check` of these formats is proved without a message.

**The frame, and what else could state it.** Three forms of the postcondition were generated and proved on `fixed_struct`,
`x_set_flat` and `shapefile_main` (the largest format of the gallery that has setters, 46 of them): (P) the present
one, every other accessor listed in every setter; (A) a ghost function `Same_Except_X (Before, After)` in the
specification of each setter that holds the list, and the setter says `Same_Except_X (This'Old, This)`; (B) one enumeration
`Member` of the stored members, a ghost function `Kept (Before, After, Which)` with a `case`, and `Others_Kept (Before,
After, Except)`, which every setter calls with its own member. A fourth, no frame and the body visible to the caller, needs
`Inline_For_Proof`, which is an annotation and not available under the rules of the library. Empty cache, `-j2`, wall and
CPU seconds, with other proofs running (the load was 3 to 9, so the seconds are rough; the checks and the lines are not):

| Format | Form | Lines | Checks | Wall | CPU |
|---|---|---:|---:|---:|---:|
| `fixed_struct` | P | 837 | 4381 | 273 | 332 |
| | A | 1297 | 4421 | 216 | 334 |
| | B | 869 | 3684 | 110 | 211 |
| `x_set_flat` | P | 714 | 3940 | 239 | 324 |
| | A | 916 | 3942 | 142 | 264 |
| | B | 753 | 3642 | 137 | 229 |
| `shapefile_main` | P | 5777 | 5267 | 866 | 1126 |
| | A | 6138 | 5354 | 1043 | 1187 |
| | B | 6110 | 5193 | 935 | 1193 |

B is cheaper on the two small formats (a third less CPU on `fixed_struct`) and not on the largest (6 % more CPU, 1 % fewer
checks), where the 46 setters are spread over many types of a few members each and the ghost functions cost what they save;
A costs more lines everywhere and is not clearly cheaper anywhere. Because no form is cheaper on the format that matters
most, the present form is kept. What a caller can prove is the same with all three: a caller that parses, calls `Set_Level`
and `Set_Ratio` and asserts that `Wide`, `Tail` and `Temp_Bits` are as they were and that `Level` is 7 is proved with P, A
and B, so the choice is one of proof cost alone.

### Building a value

With `--read-write` every type that the compiler can do it for has a nested package `Builder` that makes the bytes of
a value from nothing: the caller gives the fields one by one, in the order of the description, and the contract of
each step says which step comes next. The value is not made in memory; the bytes go to a writer, and to read them
again the caller parses them. A type for which there is no builder has a comment `There is no Builder: <reason>.` at
the place where the package would be; it is not an error, and the other types of the description keep theirs.

```ada
declare
   Bd    : Build_Model.Builder.T;
   Item  : Build_Model.Item_Type.Builder.T;
   Sub   : Kaitai.Writers.Writer;
   Child : Build_Model.Body_T_Type.Builder.T;
begin
   Build_Model.Builder.Start (Bd, W);
   Build_Model.Builder.Put_Magic (Bd, Target, W);
   Build_Model.Builder.Put_Version (Bd, Target, W, 2);
   Build_Model.Builder.Put_Kind (Bd, Target, W, Build_Model.Kind_Packed);
   Build_Model.Builder.Put_Num_Items (Bd, Target, W, 1);
   Build_Model.Builder.Begin_Items (Bd, W, Item);
   --  the steps of the element, on the same writer
   Build_Model.Builder.End_Items (Bd, Item);
   Build_Model.Builder.Put_Flags (Bd, Target, W, 0);
   Build_Model.Builder.Put_Len_Body (Bd, Target, W, 3);
   Build_Model.Builder.Begin_Body (Bd, Target, W, Sub, Child);
   --  the steps of the body, on Sub
   Build_Model.Builder.End_Body (Bd, W, Sub, Child);
   --  and so on up to Put_Trailer
end;
```

`examples/build_model` is a complete one, with `tests/host/build_model_tests.adb`.

What a builder is made of:

- `type Step is (Step_<Field>, ..., Step_Done)`, one literal for each field, and a literal `Step_<Field>_End` between
  the begin and the end of a nested value. `Next_Step (B)` says which comes next; every operation requires its own step
  and ensures the following one. A field with an `if` is skipped in the postcondition of the step before it: the next
  step is the one after the field if the condition does not hold. The condition is the one of the description over the
  values that were put, which the builder keeps for that purpose (`Given_<Field> (B)`).
- `Start (B, W, ...)`, with the parameters of the type that are numbers or booleans.
- `Put_<Field> (B, Target, W, Item)` for a number, an enumeration, a flag, a bit field, a string or bytes (`Source`
  and a slice, with the size, the terminator and the padding of the description in the precondition); where the
  description restricts the value (`valid`) the precondition says so.
- `Begin_<Field>` and `End_<Field>` for a nested value. With a `size` the value is built on a writer `Sub` over just
  its bytes: `Begin` moves `W` past them (they are zero) and `End` joins `Sub` to `W`, so a value that does not fill its
  size leaves zeros, as `Write` does. Without a size the value is built on `W`. The nested value has its own builder
  package, and the end requires that it is complete (`Step_Done`).
- A repetition with a count has `Done_<Field> (B)`, the number of elements so far; `Begin` requires that it is less
  than the count, and the step after the last element is the next field. `repeat: eos` has `Finish_<Field>` in addition.
  Repeated numbers of a fixed size are one step, `Put_<Field>`, that gives all of them as bytes of a slice.
- `switch-on` of a nested value with integer cases has `Begin_<Field>_As_<Variant>` and `End_<Field>_As_<Variant>`,
  with the key of the case in the precondition.

The window: every builder keeps the writer it was started with (`Window (B)`), and every step that writes requires
that the writer it is given covers the same bytes (`Same_Window (Window (B), W)`); the builder of a nested value
begun by `Begin` starts on `W`, or on `Sub`, and cannot be used with another writer. A step posts the same window.

The element: a parent with a nested field keeps the writer at which the value that it began starts (`Element_Start
(B)`, a function of the parent). `Begin_<Field>` posts that it is the window of the child (`Window (Child) = W`, for a
value with a `size` `Sub`) and every `End_<Field>` requires that the window of the finished child is that writer.
Without it a caller could end an element with the finished child of an element before it: the element is counted and
no byte of it is written. With it that caller is rejected (`cannot prove Kaitai.Writers."=" (Item_Type.Builder.Window
(Child), Element_Start (B))`). The comparison is the equality of the writers, so a child that was begun at another
position, under another parent at a later position, or for another field, is not accepted either.

Callers that try to get round the contract, each written and proved with GNATprove FSF 16.1 at `--level=1
--timeout=5` against `build_model` and four small descriptions (the elements are those of `x_adv_two`, two fields of
one type; `x_adv_sized`, a value with a `size`; `x_build_eos`; `x_build_switch`):

| Caller | Result |
|---|---|
| `End_Items` after `Begin_Items`, with the finished child of the element before | rejected: `cannot prove Window (Child) = Element_Start (B)` |
| a value built under another parent that began at a later position, ended under this one | rejected, the same check |
| a value built for field `a`, ended as field `b` of the same type | rejected, the same check |
| the case of a `switch-on` ended with the child of the case of another parent | rejected, the same check |
| a value with a `size` ended with the finished child of the value of another parent | rejected: `cannot prove Same_Window (Window (Child), Sub)` |
| `End_X` twice | rejected: `cannot prove Next_Step (B) = Step_X_End` |
| `End_X` after `Finish_X` of a `repeat: eos` | rejected: `cannot prove Next_Step (B) = Step_X_End` |
| a value with a `size` ended twice | rejected: `cannot prove Next_Step (B) = Step_Body_End` |
| a complete value with a `size`, built on `Sub` and ended once | accepted (the control) |
| two parents begun with the very same writer value before any byte is written, and the child of the first ended under the second | **accepted** |

The last one is a limit: the two children have the same window, which is all that the contract can compare, and the
bytes of the value are in the target either way. A value of zero bytes cannot be told from no value, and ending an
element with it is harmless: nothing was to be written. Both are the same limit, the window says where a value begins
and how long it is, not who began it.

The pick of `Element_Start (B)` as a `Writer`, measured on the package `build_model` (431 checks) and a complete caller
(39 checks), `gnatprove --level=1 --timeout=5` with an empty cache for each, wall seconds:

| Variant | Package | Caller | Rejects the hole | Rejects a child of a window with the same first index and another last index (by construction, no caller written) |
|---|---:|---:|---|---|
| none (the first form of the builders) | 159 s | 32 s | no | no |
| `Element_Start (B)` a `Writer`, the window of the child equal to it (this one) | 166 s | 34 s | yes | yes |
| `Element_Pos (B)` a number, `Pos (Window (Child))` equal to it | 158 s | 32 s | yes | no |

The cost of this one is one component of the type `T` for each parent that has a nested field, and 7 s of proof of the
package (4 %); the lines of the caller do not change. `End_X` taking `W` and a relation between the position of `W`
and that of the child was not built: it needs an argument more in every caller and compares no more than the number
does.

What the caller must write and prove: the order, the lengths and the counts follow from the contracts; the caller adds
a `use type <Package>.Builder.Step;` where it compares `Next_Step`, and in a loop over the elements an invariant for
`Next_Step`, `Done_<Field>`, the values that the count and sizes depend on (`Given_<Field>`) and the window; an
assertion after the loop where the prover does not see that the last element leads to the next field.
Numbers: see the end of the section.

What the prover rejects (these are all of them tried, on `x_build_nest` and `x_build_rep`, in the order of the
description, with GNATprove FSF 16.1 at `--level=1 --timeout=5`; each is the whole message of the first failing check):

| Caller | Message |
|---|---|
| `Put_Len_Body` before `Put_Kind` | `precondition might fail, cannot prove Next_Step (B) = Step_Len_Body` |
| a length smaller than the nested type | `cannot prove To_Size (...) >= 4` |
| `End_Body` before the steps of the body | `cannot prove Body_T_Type.Builder.Next_Step (Child) = ...Step_Done` |
| the value is not complete (`Step_Done` asserted) | `assertion might fail` |
| the steps of the body on `W` instead of `Sub` | `cannot prove Same_Window (Window (B), W)` |
| `End_Items` before the steps of the element | `cannot prove Item_Type.Builder.Next_Step (Child) = ...Step_Done` |
| `Put_Tail` after fewer elements than the count | `cannot prove Next_Step (B) = Step_Tail` |
| `Begin_Items` after as many elements as the count | `cannot prove Next_Step (B) = Step_Items` |
| a step between `Begin_Body` and `End_Body` | `cannot prove Next_Step (B) = Step_Trailer` |

Where the caller's window is not the same, as in the fifth row, the check is `Same_Window`, which compares the first
and the last index of the window that a writer covers. The runtime has for it the ghost functions `Window_First` and
`Window_Last`, and `Same_Window` ensures that it holds exactly if both are equal; without that the prover cannot see
that a writer that went through several steps still covers the window it started with.

#### What the design was chosen from

Three descriptions were built in more than one way, with the caller written and proved for each (`x_build_nest`: a
length field, an `if` and a nested value cut with the length; `x_build_rep`: a count and nested values, with a loop in
the caller; `x_build_state`: values that later fields read). Proof: `gnatprove --level=1 --timeout=5` with an empty
cache, in the same session, wall seconds. Instructions: cachegrind on a program that builds and writes one record
(difference of 1000 and 11000 records, divided by 10000), `-O2 -gnatn -gnatp`. Stack: `-fstack-usage` of the caller.

| Variant (description `x_build_nest`) | Checks of the package | Seconds | Checks of the caller | Seconds | Instructions | Stack | Lines of the package | Lines of the caller |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| `Begin`/`End` on a writer over the bytes (this one) | 178 | 58 | 12 | 13 | 266.0 | 112 | 684 | 35 |
| the nested value as a finished slice, `Put_Body (Source, Child)` | 175 | 46 | 10 | 10 | 170.5 | 48 | 667 | 36 |
| `if` as a step, `Skip_Extra`, instead of the postcondition of the step before | 180 | 48 | 13 | 9 | 266.5 | 112 | 696 | 37 |

The same package and callers without the tie of the window (`x_build_flat`, `x_build_state`, `x_build_nest`,
`x_build_rep` together): 941 checks, 219 s, against 949, 223 s with it; the callers of nest and rep 43 checks and 12 s
against 45 and 15 s; 266.5 against 266.0 instructions and the same stack: the tie costs nothing at run time and 1 % in
proof. The same four packages with a tie by `Size (Window (B)) = Size (W)` on the runtime of 0a186c5, which needs no
change in the library: 949 checks, 293 s, callers 46 checks, 33 s, and the nine callers above are rejected as well.
It does not tell two windows of the same size apart, so a child built on a writer of its parent that happens to be as
large as the child's window would be accepted; that case was not built.

The first form of the runtime change, a record `Window_Key` with a ghost function `Key`, added 143 bytes to a host
program of 290 kB (`size`, `-O2 -gnatn -gnatp`, a program that builds with the writers; the symbols that differ were
the type's initialisation and 16 bytes in `Write_Bits_Int_Be`), and it made the `Write` of `x_term_multi_size` (about
fifteen writes in a row) unprovable in five seconds. The runtime has two ghost functions of one number each instead,
which are not compiled: `kaitai-writers.adb` compiled with `-O2 -gnatn -gnatp -ffunction-sections -fdata-sections` is
the same object file, byte for byte (8561 bytes of code and data, the same checksum), on the runtime of 0a186c5 and on
this one.

Reading the table: the slice is the cheaper at run time (36 % fewer instructions, 64 bytes less stack) and not more
expensive to prove, but the caller owns a buffer of exactly the size of the value, fills it, and the bytes are copied
into the target; where the size is a field of the caller's data the buffer is as large as the largest value, and a
nested value in a nested value is copied once for each level. The generated `Begin`/`End` puts the bytes where they
belong and needs no buffer, and its 96 instructions for the `Subwriter` and the `Join` are the whole price; it is
kept. The step for `if` costs a procedure for each conditional field, a branch in every caller and nothing else
(the prover results are within the noise); the postcondition that says which step comes next does the same without
an extra procedure and without a precondition that the caller must establish, so it is kept. A parsed `Child.T` as the
value is not a choice for building from nothing: `T` is private and made by `Parse`, so the caller would need
bytes to parse first. A builder as procedures of the type's package instead of a nested package, and the same writer
without a window, were not built.

#### What a builder costs a user of `--read-write`

The builders are in the packages that the option generates, whether or not the program calls them. Measured on five
formats of the suite (`hello_world`, `if_struct`, `fixed_struct`, `repeat_n_struct`, `switch_integers`), generated
without gnatformat, in one session, `gnatprove --level=1 --timeout=5` with an empty cache for each:

| Generated with | Lines | Checks | Proof | Parse-only program, host | Parse-only, light-stm32f4 | Parse-only, embedded-stm32f4 |
|---|---:|---:|---:|---:|---:|---:|
| no option | 1376 | 203 | 53 s | 300780 bytes | 62072 bytes | 133376 bytes |
| `--read-write` at 0a186c5 (`Write`, setters, `Check`) | 2541 | 1237 | 263 s | 319816 bytes | 117928 bytes | 189820 bytes |
| `--read-write` with the builders | 3956 | 1427 | 318 s | 331186 bytes | 124340 bytes | 196524 bytes |

The programs call `Parse` of the five formats and no builder (`-O2 -gnatn -gnatp`, the sizes are `size` on the host and
`arm-eabi-size` of the sum of text, data and bss on the target). The builders thus add 56 % to the lines, 15 % to the
checks and 21 % to the proof time of a user of `--read-write`, who calls none of them (the option as it was before them
was 36 % less in lines and 17 % less in proof time than the table's last row).

The 11 kB of code that nothing calls is not in the code of the builders but in how the program is linked. Without
`-ffunction-sections -fdata-sections` in the compiler switches and `-Wl,--gc-sections` in the linker switches, the
linker keeps every object file of the packages that the program uses whole, and the object file of a package holds all
its subprograms, called or not (`Write` of the five formats is 19 kB of the difference to the plain program, builders
another 11 kB). With the three switches the three programs are the same size to within 4 bytes:

| Parse-only program | Host | light-stm32f4 | embedded-stm32f4 |
|---|---:|---:|---:|
| no option, with section collection | 272984 | 11980 | 45360 |
| `--read-write` at 0a186c5, with | 272980 | 11980 | 45360 |
| `--read-write` with the builders, with | 272982 | 11980 | 45360 |

The ghost functions `Window_First` and `Window_Last` of the runtime are not compiled; they are in the rows with the
builders and are not a difference. The configuration that Alire generates for this crate compiles with
`-ffunction-sections` and `-fdata-sections`; the link needs `-Wl,--gc-sections` as well, which no project of this
repository sets.

What a maintainer may weigh: a separate option for the builders would give a user of `--read-write` who does not build
the numbers of the second row (2541 lines, 1237 checks, 263 s) and a user who builds those of the third. It costs a
second option in the generator, read where it now asks for `--read-write` to generate the builders and what they need
(`Element_Start`, `X_Elements`, the `use type` clauses of the specifications), a flag in `scripts/survey.sh` and
`scripts/diff-python.sh --build`, and the `options` file of the examples that build. It was not built, and its cost
in code was not measured. Without `--read-write` nothing changes: the generated files of the
652 descriptions of the test suite, the gallery and `compiler/diff-formats` are the same, byte for byte, as those of
0a186c5 (501 of them are generated, 1132 files). With the option, the files differ from those of 0a186c5 only by
additions: the packages `Builder` and their comments, the functions `X_Elements` (70 declarations and bodies), and
context clauses in the specifications (145 lines `use type` or `with`, 80 of which are a `with` that the body no
longer needs).

#### Which shapes have a builder

The numbers of the types that have a builder, counted in the files that the compiler generates with `--read-write` for
the test suite, the gallery and `compiler/diff-formats` (the 652 descriptions of the three, one count for each file
that is generated, a root is the type of the package and a type is any type in it):

| Source | Packages | Roots with a builder (before) | Roots with a builder (now) | Types with (before) | Types with (now) | Types without (before) | Types without (now) |
|---|---:|---:|---:|---:|---:|---:|---:|
| the test suite | 298 | 156 | 158 | 307 | 310 | 237 | 234 |
| the gallery | 69 | 14 | 17 | 220 | 229 | 148 | 139 |
| `compiler/diff-formats` | 122 | 40 | 47 | 137 | 147 | 175 | 165 |

"Before" is the first form of the builders (403dc69), which did not keep the values of a nested type that a later field
reads, flags, enumerations compared with a label, or a `valid` over siblings; 0a186c5 has no builders. The three
descriptions of the review that gave the change (a nested value read by a `size` and an `if`, a flag read by an `if`,
a `valid` over siblings) have a builder at the root now, and so do the three new `x_build_*`.

What has a builder, each built and compared with `Write` by `scripts/diff-python.sh --build` (the descriptions of
`compiler/diff-formats` that are named `x_build_*` are for these shapes): numbers, enumerations, flags and bit fields
(also across fields); the `if`, `size`, `repeat-expr`, `valid` and `switch-on` of a field over the numbers, flags and
enumerations that were put before it, also those of a nested value that was built before (`size: hdr.len`, `if:
hdr.flags.has_opt`, `repeat-expr: hdr.count`; `x_build_hdrlen`), an enumeration compared with a label and a flag as an
`if` (`x_build_flagif`); `valid` with `min`, `max`, `eq`, `any-of` and ranges, also over fields before it
(`x_build_validsib`); bytes and strings with `size`, `size-eos`, a terminator (`include`, `consume: false`) and
padding; `contents`; a nested value, with and without `size`, with arguments that are numbers or Booleans; a
repetition with `repeat-expr` or `repeat: eos` of nested values (a counter, `Finish_X`), and of numbers of a fixed
size; a `switch-on` of integer literals (and `_`) whose cases are nested values; a repetition or a switch inside a
nested value. A builder keeps only the values that something in the same compiler run reads (an `if`, a size, a count,
a `valid`, an argument, or a parent that needs them); a value that only a type of another description would read is
not kept. What has none, with the number of types of the suite (233 comments in the survey of the 302 generated
descriptions) and what stands in the way:

| Types | Reason | Why |
|---:|---|---|
| 24 | parse instances | `Write` copies the bytes that an instance covers from the input and writes them at its `pos`; a builder has no input, so each instance would be a step that writes at an arbitrary position and the proof that it does not overwrite a field is missing; not built |
| 24 | values from outside: a parameter used as a whole, or a value of an enclosing type | the type needs more than numbers and Booleans from outside |
| 23 | bytes or a string with a terminator of several bytes, or `size-eos` with a terminator or padding | the size of the bytes depends on where the terminator is; not built |
| 22 | a repetition whose elements are not numbers of a fixed size or nested values | one step for each element with its own size and terminator; not built |
| 18 | `process` | `Write` takes the bytes of the input that the process was applied to; a builder would have to apply the inverse, which the compiler does not know for a custom process; not built |
| 14 | `valid` on a repetition, bytes or a string, or one that reads what the builder does not keep | the precondition cannot state it |
| 9 | `repeat-until` | the step after an element depends on the element; the precondition would have to say what the condition reads; not built |
| 9 | `switch-on` whose cases are not integer literals or not nested values | the key would have to be compared in the precondition |
| 8 | a type cut from bytes with a terminator or padding | the bytes of the cut are not the bytes of the value (`Write` takes them from the input); not built |
| 6 | a byte order from a value | the order is not known to `Start` |
| 4 | `_io` in an `if`, size or count | a builder has no stream |
| 4 | a parameter that is not a number or a Boolean | |
| 3 | a type in a cycle | the writer of such a type is a procedure with a depth |
| 3 | the first field has an `if` | `Start` would have to say which step is first |
| 3 | an opaque or foreign type | the bytes are written from the span that `Parse` kept |
| 59 | a field of a type that has none | the comment of a type is repeated in each type that has a field of it; several of the reasons above are counted again here |

A type with a nested field whose value is larger than its `size` is not known to the builder (the type is not of a fixed
size): `End_X` takes over the failure of `Sub`, so the writer of the caller fails with `Capacity_Exceeded` and the proof
does not tell. A nested type with a conditional field of its own is rebuilt by asking the nested value, not its parent,
whether the field is there (`x_build_nestopt`).

A field of bytes or a string with a terminator and `eos-error: false` is written without the terminator if the
writer has no room left for it, as `Write` does: such a field in a type cut with a `size` can be as long as the
`size` (`term_bytes4`, `term_strz4`). A repetition `repeat: eos` of numbers always has its step, also for no elements
(`repeat_eos_u4` with empty data).

**Checked.** `scripts/diff-python.sh --build --inputs 40` over the 460 descriptions of the suite and of
`compiler/diff-formats` (409 compared, 188 of them have a builder; before the three review formats and the three new
`x_build_*` it was 179 of 406): 5664 values built through the builders, each compared with the bytes of `Write` (0
different), read again by the Ada parser (5472, 192 skipped for a parser that fails on its own output, as with
`--write`) and by the Python parser (5437, 227 skipped): 0 different, no description failed to build. The harness
first found three descriptions that did not pass (`term_bytes4`, `term_strz4`, `repeat_eos_u4`, 53 inputs); the two
paragraphs above are the corrections. `--write` over the same 409: 11383 values written, 269 in known classes, 0
different. `--set --inputs 40` tries 92081 combinations (90711 before the three `x_build_*` and the review formats),
`Check` holds for 85029 and 84956 are written, 0 different; `x_build_nest` and `x_build_nestopt` are in the known
class `window-beyond-target`. The three descriptions of the review (a nested value read by a `size` and an `if`, a
flag and an enumeration read by an `if`, a `valid` over siblings) with `--build --inputs 400`: 359 values built, 3 of
3 with a builder, 0 different in all four comparisons. `scripts/survey.sh --prove --read-write` over the test suite
compiles and proves 302 of 302 descriptions without a message (32 are rejected, as before). The inputs of these runs
are synthetic (mutations of the data files of the tests); no personal data is in them.

The Python target's `_write` is not run on a built object: the harness builds in Ada from the values of the parsed
object, and a Python object that is built from nothing would need the values from the Ada accessors in a new dump
format. The comparison with Python is the re-reading of the built bytes by the Python parser.

### Writing types that contain themselves

`Write` of a type that contains itself or is part of a cycle has the parameter `Depth`, after the writer, with the
variant `(Decreases => Depth, Decreases => rank)` of `Parse` (the rank is the one `Parse` uses). A field that `Parse`
holds passes `Depth` on. A field that `Parse` does not hold, namely a field of its own type, a field that is parsed
late and an element of a repetition of a type in the cycle, costs a level, like in `Parse`: the value is parsed again
from `Buffer` with its accessor and written with `Depth - 1`, and at zero the writer fails with `Limit_Exceeded`. If
the buffer is no longer what was parsed, the accessor fails and so does the writer, with `Validation_Expr`. Callers
outside the cycle pass `Max_Depth`, of the description of the type if it is another one.

Where `Write` of a nested type has to call an operation of `Deferred` (a late field or a late repetition, or a type
that has one), the type cannot write itself in its own package, since the operation is declared after it. Its
package exports `Write_Part_N (This, [Buffer,] Target, W)` for the fields between the late ones, with the contract
of `Write`, and `Deferred.<Type>_Write` is put together from them and the late fields: the late fields are parsed
again with `Deferred.<Type>_<Field>` and written by the `<Type>_Write` of their type. `Write` of the top-level type is
declared after `Deferred` in its own package, or, where `Deferred` is a child package for descriptions that import each
other, it is `<Description>.Deferred.Write` (`Circular_B.Deferred.Write`); the header comment of the file says so.

**Cost.** A late part is written by parsing it again, and a value that is nested below it is parsed again by the `Write`
of every level above, so the instructions of a round trip grow with the square of the nesting, where those of `Parse`
grow linearly: for `examples/tree`, a chain of directories (cachegrind, checks left out, `-O2`), per `Parse` alone and
per round trip:

| levels | `Parse` | `Parse` and `Write` |
|---|---|---|
| 1 | 353 | 516 |
| 2 | 494 | 911 |
| 5 | 917 | 2942 |
| 9 | 1481 | 7624 |

The depth is limited by `Max_Depth`, so the worst case is bounded (at 8 levels, a factor of about 5 over `Parse`). The
stack grows linearly: 368 bytes per level for nested directories, 288 for links (the table in "Types that contain each
other" has the others). An
alternative that writes the late part by walking the input again, as a copy that reads and writes at the same time,
was measured at 1574 instructions for five levels and 2650 for nine, and it is proved too (3044 checks), but it needs
a generator that interleaves the code of `Parse` and of `Write` for every type and field kind; the compiler does not
have one.

**A late field that is cut from bytes** is written as the same field is outside a cycle (see the table above). With a
`size`, the value is parsed again from the slice that the record keeps (`X_Raw`; for a `size` that an expression gives
and the record does not keep, from the bytes the accessor is given), written into a `Subwriter` of as many bytes as the
field had and joined, so what the value does not use is written as zeros and a failure of the value is a failure of the
writer of the owner. With `size-eos` the value is written where the writer is; with a `terminator` it is written
into a `Subwriter` over the cut, followed by what of the cut it did not write, as outside a cycle (the record keeps
the cut as `X_Raw`, also for a field that is not parsed late but whose type is written by `Deferred`, and for a
field of the type itself, where `Parse` takes it from the stream before and after the field), and by the
terminator (not if the field
says `include`; with `consume: false` the writer goes back to it). A late field with `process` is written as
the processed bytes the record keeps, as a field with `process` is outside a cycle: the value inside is not parsed
again, so it costs no level. Where `Deferred.<Type>_Write` is put together, the `size` is evaluated by
`Write_Open_<Field>`, a procedure of the type that opens the `Subwriter` (the statements are not in the package of the
type and cannot see its fields). The round trip of such a description gives the input again, or the input with the
bytes that the value inside does not use set to zero (`x_cycle_write_cut`, `scripts/diff-python.sh`).

**Rejected** with a message that names the field: a late repetition whose elements are cut from bytes (each element
would need a writer of its own over the bytes it was cut from), a late field that is cut with a `size` and a
terminator or padding (the size would have to be evaluated where the padding is written, and the statements of
`Deferred` cannot see the fields; the procedures `Write_Open_<Field>` open the writer only), a field whose type
depends on a value
(`switch-on`) in such a type, a repetition that is written with `_index`, and a repetition of a type in a cycle whose
elements can read nothing (the loop that writes them could not stop at the first one that reads nothing).

## Building generated code

- Compile with `-gnatn`. The read operations are meant to be inlined; without
  it a parser takes 50 to 70 percent more instructions.
- Once the parsers are proven, build with `KAITAI_STRUCT_CHECKS=proven` and
  with `-gnatp` for the parsers themselves. With run-time checks a parser
  that reads bytes takes two and a half times the instructions, one that
  reads bit fields seven times.
- The parsers are proven by GNATprove at `--level=1 --timeout=5` without any annotation
  beyond what the compiler generates.
