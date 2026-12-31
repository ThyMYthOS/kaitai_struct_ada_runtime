--  The Kaitai Struct stream: positioning in a buffer and reading the
--  primitive types of the Kaitai Struct language from it.
--
--  A Stream is a cursor.  It does not hold the data; every operation that
--  looks at the data takes the buffer as a parameter.  A stream therefore
--  contains no pointer, can be copied freely, and several streams can view
--  the same buffer at once.  The caller keeps the buffer unchanged while
--  streams and slices refer to it.
--
--  No operation raises an exception.  An operation that cannot be carried
--  out records the reason in the stream, delivers a zero value and leaves
--  the position where it was.  The first failure is kept, and every later
--  operation on the stream does nothing.  It is therefore enough to look at
--  OK before a decision that depends on values read, and at the end.

with Kaitai.Bits;  use Kaitai.Bits;
with Kaitai.Byte_Arrays;
with Kaitai.Decoding;
with Kaitai.Types; use Kaitai.Types;

package Kaitai.Streams
  with Pure, SPARK_Mode, Always_Terminates
is

   --  The state of reading one buffer: the window of the buffer the stream
   --  covers, the position in it, the unread bits of a bit field and the
   --  status.  Open makes a stream; Substream makes one for a part of another.
   type Stream is private;

   ---------------------------------------------------------------------
   --  State
   ---------------------------------------------------------------------

   --  True if no operation on the stream has failed
   function OK (S : Stream) return Boolean;

   --  Success, or the reason of the first failure
   function Status (S : Stream) return Status_Kind
   with Post => (Status'Result = Success) = OK (S);

   --  Number of bytes the stream covers
   function Size (S : Stream) return Length;

   --  Number of bytes before the current position
   function Pos (S : Stream) return Length
   with Post => Pos'Result <= Size (S);

   --  Number of bytes from the current position to the end
   function Remaining (S : Stream) return Length
   is (Size (S) - Pos (S));

   --  True if nothing is left to read: no byte, and no bit of a byte that a
   --  bit field has begun.  This is "_io.eof" of the expression language.
   function Is_EOF (S : Stream) return Boolean
   with Post => (if Is_EOF'Result then Remaining (S) = 0);

   --  Index in the buffer of the byte the next read starts at
   function Next_Index (S : Stream) return Length
   with Post => Next_Index'Result >= 1;

   --  Number of bits that a bit field has left unread in the byte before
   --  Next_Index.  It is zero unless the last read was that of a bit field.
   function Bits_Left (S : Stream) return Bit_Remainder
   with Post => (if Bits_Left'Result > 0 then Pos (S) > 0);

   --  The bytes from the current position to the end, as a slice of the
   --  buffer
   function Rest (S : Stream) return Slice
   with Post => Rest'Result.First = Next_Index (S) and then Size (Rest'Result) = Remaining (S);

   --  True if the stream lies inside Buffer.  This holds for the buffer a
   --  stream was opened on and is required by every operation that takes
   --  the buffer.
   function Is_Valid (S : Stream; Buffer : Bytes) return Boolean
   with
     Post =>
       (if Is_Valid'Result
        then Decoding.Has (Buffer, Next_Index (S), Remaining (S)) and then Within (Rest (S), Buffer));

   --  Number of bytes of Buffer before the byte the next read starts at: the position counted from the start
   --  of the buffer and not from that of the stream.  A value that is read from a stream over a part of the
   --  buffer is written at this position in a writer over all of the output.  It is 0 for a stream that
   --  covers no byte and lies outside of Buffer.
   function Offset (S : Stream; Buffer : Bytes) return Length
   with
     Post =>
       Offset'Result <= Buffer'Length
       and then (if Is_Valid (S, Buffer) and then Size (S) > 0 then Offset'Result = Next_Index (S) - Buffer'First);

   --  True if Left and Right cover the same bytes
   function Same_Window (Left, Right : Stream) return Boolean
   with Post => (if Same_Window'Result then Size (Left) = Size (Right));

   --  What an attempt to consume Count bytes does to a stream: on success
   --  the position moves on by Count and unread bits of a bit field are
   --  dropped, otherwise the stream fails and stays as it was
   function Consumed (Before, After : Stream; Count : Length) return Boolean
   is (Same_Window (Before, After)
       and then (if OK (Before) and then Count <= Remaining (Before)
                 then
                   OK (After)
                   and then Pos (After) = Pos (Before) + Count
                   and then Next_Index (After) = Next_Index (Before) + Count
                   and then Bits_Left (After) = 0
                 else
                   not OK (After)
                   and then Pos (After) = Pos (Before)
                   and then Next_Index (After) = Next_Index (Before)
                   and then Bits_Left (After) = Bits_Left (Before)
                   and then Status (After) = (if OK (Before) then End_Of_Stream else Status (Before))))
   with Ghost;

   --  What every parser guarantees for the stream it reads from: it covers
   --  the same bytes as before, its position has not moved back, and a
   --  stream that had failed has still failed.  The parsers of nested types
   --  compose through this.
   function Advanced (Before, After : Stream) return Boolean
   is (Same_Window (Before, After)
       and then Pos (Before) <= Pos (After)
       and then Next_Index (Before) <= Next_Index (After)
       and then (if not OK (Before) then not OK (After)))
   with Ghost;

   ---------------------------------------------------------------------
   --  Opening and positioning
   ---------------------------------------------------------------------

   --  A stream over all of Buffer, positioned at its start
   function Open (Buffer : Bytes) return Stream
   with
     Inline,
     Post =>
       Is_Valid (Open'Result, Buffer)
       and then OK (Open'Result)
       and then Pos (Open'Result) = 0
       and then Bits_Left (Open'Result) = 0
       and then Size (Open'Result) = Buffer'Length;

   --  A stream over the bytes of Item, positioned at its start.  A byte
   --  array that was cut to its size, its terminator or its padding is
   --  parsed as a value through such a stream.
   function Open (Buffer : Bytes; Item : Slice) return Stream
   with
     Inline,
     Pre  => Within (Item, Buffer),
     Post =>
       Is_Valid (Open'Result, Buffer)
       and then OK (Open'Result)
       and then Pos (Open'Result) = 0
       and then Bits_Left (Open'Result) = 0
       and then Size (Open'Result) = Size (Item)
       and then Rest (Open'Result) = Item;

   --  Move to the position To, counted from the start of the stream.  Fails
   --  with End_Of_Stream if To is beyond the end.
   procedure Seek (S : in out Stream; To : Length)
   with
     Inline,
     Post =>
       Same_Window (S'Old, S)
       and then (if OK (S'Old) and then To <= Size (S'Old)
                 then OK (S) and then Pos (S) = To and then Bits_Left (S) = 0
                 else
                   not OK (S)
                   and then Pos (S) = Pos (S'Old)
                   and then Bits_Left (S) = Bits_Left (S'Old)
                   and then Status (S) = (if OK (S'Old) then End_Of_Stream else Status (S'Old)));

   --  Move to the position To, counted from the start of the stream, or to the end if To is beyond it.  Nothing
   --  fails because of a position beyond the end: the other targets of Kaitai Struct do not look at it when they
   --  seek, only a read from there fails, so an instance that reads nothing succeeds at such a position.  Fails
   --  with End_Of_Stream if To is negative, where the other targets raise an error.
   procedure Seek_Or_End (S : in out Stream; To : S64)
   with
     Inline,
     Post =>
       Same_Window (S'Old, S)
       and then (if OK (S'Old) and then To >= 0
                 then OK (S) and then Pos (S) = Length'Min (To_Size (To), Size (S)) and then Bits_Left (S) = 0
                 else
                   not OK (S)
                   and then Pos (S) = Pos (S'Old)
                   and then Bits_Left (S) = Bits_Left (S'Old)
                   and then Status (S) = (if OK (S'Old) then End_Of_Stream else Status (S'Old)));

   --  Move on by Count bytes.  Fails with End_Of_Stream if fewer are left.
   procedure Skip (S : in out Stream; Count : Length)
   with Inline, Post => Consumed (S'Old, S, Count);

   --  Move on by Count bytes that the caller knows to be there.  For use
   --  after one check of Remaining for a block of fixed size, whose fields
   --  are then decoded with Kaitai.Decoding at Next_Index.
   procedure Advance (S : in out Stream; Count : Length)
   with Inline, Pre => OK (S) and then Count <= Remaining (S), Post => Consumed (S'Old, S, Count);

   --  Record a failure that was found outside the stream, for example by a
   --  validation.  An earlier failure is kept.
   procedure Fail (S : in out Stream; Reason : Status_Kind)
   with
     Pre  => Reason /= Success,
     Post =>
       Same_Window (S'Old, S)
       and then not OK (S)
       and then Pos (S) = Pos (S'Old)
       and then Next_Index (S) = Next_Index (S'Old)
       and then Bits_Left (S) = Bits_Left (S'Old)
       and then Status (S) = (if OK (S'Old) then Reason else Status (S'Old));

   ---------------------------------------------------------------------
   --  Integers
   --
   --  Read_<sign><bytes><order>: u = unsigned, s = signed; 1, 2, 4 or 8
   --  bytes; le = little endian, be = big endian.  The names follow the
   --  Kaitai Struct stream API.  The variants without order in the name
   --  take it as a parameter, for formats that decide it at run time.
   --
   --  Each of them reads the integer at the current position and advances by
   --  its size.  If fewer bytes are left, the stream fails with End_Of_Stream,
   --  the position stays and Value is 0.  A bit field that was begun is
   --  dropped.  The signed ones read the bytes as two's complement.
   ---------------------------------------------------------------------

   --  Reads an unsigned integer of 1 byte (`u1`)
   procedure Read_U1 (Buffer : Bytes; S : in out Stream; Value : out U8)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 1)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.U8_At (Buffer, Next_Index (S'Old)) else Value = 0);

   --  Reads a signed integer of 1 byte (`s1`)
   procedure Read_S1 (Buffer : Bytes; S : in out Stream; Value : out S8)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 1)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.To_S8 (Decoding.U8_At (Buffer, Next_Index (S'Old))) else Value = 0);

   --  Reads an unsigned integer of 2 bytes, least significant byte first (`u2le`)
   procedure Read_U2le (Buffer : Bytes; S : in out Stream; Value : out U16)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 2)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.U16_LE (Buffer, Next_Index (S'Old)) else Value = 0);

   --  Reads an unsigned integer of 2 bytes, most significant byte first (`u2be`)
   procedure Read_U2be (Buffer : Bytes; S : in out Stream; Value : out U16)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 2)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.U16_BE (Buffer, Next_Index (S'Old)) else Value = 0);

   --  Reads an unsigned integer of 2 bytes in the byte order Order, for a format that decides
   --  it at run time: `u2le` if Little_Endian, `u2be` otherwise
   procedure Read_U2 (Buffer : Bytes; S : in out Stream; Order : Byte_Order; Value : out U16)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 2)
       and then Is_Valid (S, Buffer)
       and then (if OK (S)
                 then
                   Value
                   = (if Order = Little_Endian
                      then Decoding.U16_LE (Buffer, Next_Index (S'Old))
                      else Decoding.U16_BE (Buffer, Next_Index (S'Old)))
                 else Value = 0);

   --  Reads a signed integer of 2 bytes, least significant byte first (`s2le`)
   procedure Read_S2le (Buffer : Bytes; S : in out Stream; Value : out S16)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 2)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.To_S16 (Decoding.U16_LE (Buffer, Next_Index (S'Old))) else Value = 0);

   --  Reads a signed integer of 2 bytes, most significant byte first (`s2be`)
   procedure Read_S2be (Buffer : Bytes; S : in out Stream; Value : out S16)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 2)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.To_S16 (Decoding.U16_BE (Buffer, Next_Index (S'Old))) else Value = 0);

   --  Reads a signed integer of 2 bytes in the byte order Order, for a format that decides
   --  it at run time: `s2le` if Little_Endian, `s2be` otherwise
   procedure Read_S2 (Buffer : Bytes; S : in out Stream; Order : Byte_Order; Value : out S16)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 2)
       and then Is_Valid (S, Buffer)
       and then (if OK (S)
                 then
                   Value
                   = Decoding.To_S16
                       (if Order = Little_Endian
                        then Decoding.U16_LE (Buffer, Next_Index (S'Old))
                        else Decoding.U16_BE (Buffer, Next_Index (S'Old)))
                 else Value = 0);

   --  Reads an unsigned integer of 4 bytes, least significant byte first (`u4le`)
   procedure Read_U4le (Buffer : Bytes; S : in out Stream; Value : out U32)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 4)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.U32_LE (Buffer, Next_Index (S'Old)) else Value = 0);

   --  Reads an unsigned integer of 4 bytes, most significant byte first (`u4be`)
   procedure Read_U4be (Buffer : Bytes; S : in out Stream; Value : out U32)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 4)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.U32_BE (Buffer, Next_Index (S'Old)) else Value = 0);

   --  Reads an unsigned integer of 4 bytes in the byte order Order, for a format that decides
   --  it at run time: `u4le` if Little_Endian, `u4be` otherwise
   procedure Read_U4 (Buffer : Bytes; S : in out Stream; Order : Byte_Order; Value : out U32)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 4)
       and then Is_Valid (S, Buffer)
       and then (if OK (S)
                 then
                   Value
                   = (if Order = Little_Endian
                      then Decoding.U32_LE (Buffer, Next_Index (S'Old))
                      else Decoding.U32_BE (Buffer, Next_Index (S'Old)))
                 else Value = 0);

   --  Reads a signed integer of 4 bytes, least significant byte first (`s4le`)
   procedure Read_S4le (Buffer : Bytes; S : in out Stream; Value : out S32)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 4)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.To_S32 (Decoding.U32_LE (Buffer, Next_Index (S'Old))) else Value = 0);

   --  Reads a signed integer of 4 bytes, most significant byte first (`s4be`)
   procedure Read_S4be (Buffer : Bytes; S : in out Stream; Value : out S32)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 4)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.To_S32 (Decoding.U32_BE (Buffer, Next_Index (S'Old))) else Value = 0);

   --  Reads a signed integer of 4 bytes in the byte order Order, for a format that decides
   --  it at run time: `s4le` if Little_Endian, `s4be` otherwise
   procedure Read_S4 (Buffer : Bytes; S : in out Stream; Order : Byte_Order; Value : out S32)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 4)
       and then Is_Valid (S, Buffer)
       and then (if OK (S)
                 then
                   Value
                   = Decoding.To_S32
                       (if Order = Little_Endian
                        then Decoding.U32_LE (Buffer, Next_Index (S'Old))
                        else Decoding.U32_BE (Buffer, Next_Index (S'Old)))
                 else Value = 0);

   --  Reads an unsigned integer of 8 bytes, least significant byte first (`u8le`)
   procedure Read_U8le (Buffer : Bytes; S : in out Stream; Value : out U64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 8)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.U64_LE (Buffer, Next_Index (S'Old)) else Value = 0);

   --  Reads an unsigned integer of 8 bytes, most significant byte first (`u8be`)
   procedure Read_U8be (Buffer : Bytes; S : in out Stream; Value : out U64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 8)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.U64_BE (Buffer, Next_Index (S'Old)) else Value = 0);

   --  Reads an unsigned integer of 8 bytes in the byte order Order, for a format that decides
   --  it at run time: `u8le` if Little_Endian, `u8be` otherwise
   procedure Read_U8 (Buffer : Bytes; S : in out Stream; Order : Byte_Order; Value : out U64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 8)
       and then Is_Valid (S, Buffer)
       and then (if OK (S)
                 then
                   Value
                   = (if Order = Little_Endian
                      then Decoding.U64_LE (Buffer, Next_Index (S'Old))
                      else Decoding.U64_BE (Buffer, Next_Index (S'Old)))
                 else Value = 0);

   --  Reads a signed integer of 8 bytes, least significant byte first (`s8le`)
   procedure Read_S8le (Buffer : Bytes; S : in out Stream; Value : out S64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 8)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.To_S64 (Decoding.U64_LE (Buffer, Next_Index (S'Old))) else Value = 0);

   --  Reads a signed integer of 8 bytes, most significant byte first (`s8be`)
   procedure Read_S8be (Buffer : Bytes; S : in out Stream; Value : out S64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 8)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value = Decoding.To_S64 (Decoding.U64_BE (Buffer, Next_Index (S'Old))) else Value = 0);

   --  Reads a signed integer of 8 bytes in the byte order Order, for a format that decides
   --  it at run time: `s8le` if Little_Endian, `s8be` otherwise
   procedure Read_S8 (Buffer : Bytes; S : in out Stream; Order : Byte_Order; Value : out S64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, 8)
       and then Is_Valid (S, Buffer)
       and then (if OK (S)
                 then
                   Value
                   = Decoding.To_S64
                       (if Order = Little_Endian
                        then Decoding.U64_LE (Buffer, Next_Index (S'Old))
                        else Decoding.U64_BE (Buffer, Next_Index (S'Old)))
                 else Value = 0);

   ---------------------------------------------------------------------
   --  Bit fields
   --
   --  Integers of 1 to 64 bits that need not start or end at a byte
   --  boundary.  A bit field continues where the previous one stopped.  Any
   --  other read starts at the next byte boundary and drops the bits left
   --  over; Align_To_Byte does that explicitly.
   --
   --  The two bit orders differ in which bits of a byte come first: the
   --  most significant ones in big endian order, the least significant ones
   --  in little endian order.  Mixing the orders within one byte is not
   --  meaningful; align in between.
   ---------------------------------------------------------------------

   --  Drop the bits a bit field has left unread
   procedure Align_To_Byte (S : in out Stream)
   with
     Inline,
     Post =>
       Same_Window (S'Old, S)
       and then Status (S) = Status (S'Old)
       and then Pos (S) = Pos (S'Old)
       and then Next_Index (S) = Next_Index (S'Old)
       and then Bits_Left (S) = 0;

   --  What an attempt to read a bit field of Count bits does to a stream
   function Consumed_Bits (Before, After : Stream; Count : Bit_Count) return Boolean
   is (Same_Window (Before, After)
       and then (if OK (Before) and then Bytes_Needed (Count, Bits_Left (Before)) <= Remaining (Before)
                 then
                   OK (After)
                   and then Pos (After) = Pos (Before) + Bytes_Needed (Count, Bits_Left (Before))
                   and then Bits_Left (After) = Left_After (Count, Bits_Left (Before))
                 else
                   not OK (After)
                   and then Pos (After) = Pos (Before)
                   and then Bits_Left (After) = Bits_Left (Before)
                   and then Status (After) = (if OK (Before) then End_Of_Stream else Status (Before))))
   with Ghost;

   --  Read a bit field of Count bits, as `b1` to `b64` of Kaitai Struct do with
   --  big endian bit order (the default).  The bits of a byte are taken from
   --  the most significant one down, and the first bits read are the most
   --  significant ones of Value.  The bits of a byte that Count does not use
   --  are left for the next bit field; Bits_Left tells how many.  The position
   --  is behind every byte of which a bit was read.  If the bytes needed are
   --  not there, the stream fails with End_Of_Stream, stays where it was and
   --  Value is 0.
   procedure Read_Bits_Int_Be (Buffer : Bytes; S : in out Stream; Count : Bit_Count; Value : out U64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed_Bits (S'Old, S, Count)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value <= Mask (Count) else Value = 0);

   --  Like Read_Bits_Int_Be with little endian bit order, as `b1le` to `b64le`:
   --  the bits of a byte are taken from the least significant one up, and the
   --  first bits read are the least significant ones of Value
   procedure Read_Bits_Int_Le (Buffer : Bytes; S : in out Stream; Count : Bit_Count; Value : out U64)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed_Bits (S'Old, S, Count)
       and then Is_Valid (S, Buffer)
       and then (if OK (S) then Value <= Mask (Count) else Value = 0);

   ---------------------------------------------------------------------
   --  Byte arrays
   --
   --  The data is not copied.  The result is the slice of the buffer that
   --  holds it; if the stream is valid for a buffer, the slice lies within
   --  that buffer.
   ---------------------------------------------------------------------

   --  The next Count bytes.  Fails with End_Of_Stream if fewer are left.
   procedure Read_Bytes (S : in out Stream; Count : Length; Data : out Slice)
   with
     Inline,
     Post =>
       Consumed (S'Old, S, Count)
       and then (if OK (S) then Data.First = Next_Index (S'Old) and then Size (Data) = Count else Is_Empty (Data));

   --  All bytes up to the end of the stream
   procedure Read_Bytes_Full (S : in out Stream; Data : out Slice)
   with
     Inline,
     Post =>
       Same_Window (S'Old, S)
       and then Status (S) = Status (S'Old)
       and then (if OK (S)
                 then
                   Is_EOF (S)
                   and then Bits_Left (S) = 0
                   and then Data.First = Next_Index (S'Old)
                   and then Size (Data) = Remaining (S'Old)
                 else Pos (S) = Pos (S'Old) and then Bits_Left (S) = Bits_Left (S'Old) and then Is_Empty (Data));

   --  The bytes up to the next byte that equals Term.  This is
   --  read_bytes_term of the Kaitai Struct stream API.
   --
   --    Include    the terminator is part of Data
   --    Consume    the stream moves past the terminator; otherwise it stops
   --               at the terminator, which the next read then delivers
   --    EOS_Error  if there is no terminator, fail with End_Of_Stream;
   --               otherwise deliver all bytes up to the end of the stream
   procedure Read_Bytes_Term
     (Buffer    : Bytes;
      S         : in out Stream;
      Term      : Byte;
      Include   : Boolean;
      Consume   : Boolean;
      EOS_Error : Boolean;
      Data      : out Slice)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Same_Window (S'Old, S)
       and then Is_Valid (S, Buffer)
       and then Within (Data, Buffer)
       and then (if OK (S'Old) and then Byte_Arrays.Find (Buffer, Rest (S'Old), Term) <= Rest (S'Old).Last
                 then
                   OK (S)
                   and then Bits_Left (S) = 0
                   and then Data.First = Next_Index (S'Old)
                   and then Data.Last
                            = (if Include
                               then Byte_Arrays.Find (Buffer, Rest (S'Old), Term)
                               else Byte_Arrays.Find (Buffer, Rest (S'Old), Term) - 1)
                   and then Next_Index (S)
                            = (if Consume
                               then Byte_Arrays.Find (Buffer, Rest (S'Old), Term) + 1
                               else Byte_Arrays.Find (Buffer, Rest (S'Old), Term))
                 elsif OK (S'Old) and then not EOS_Error
                 then OK (S) and then Bits_Left (S) = 0 and then Data = Rest (S'Old) and then Is_EOF (S)
                 else
                   not OK (S)
                   and then Is_Empty (Data)
                   and then Pos (S) = Pos (S'Old)
                   and then Bits_Left (S) = Bits_Left (S'Old)
                   and then Status (S) = (if OK (S'Old) then End_Of_Stream else Status (S'Old)));

   --  Like Read_Bytes_Term for a terminator of several bytes.  The bytes
   --  that follow are taken as units as long as Term, and the first unit
   --  that equals Term ends the data; see Byte_Arrays.Find_Multi.
   procedure Read_Bytes_Term_Multi
     (Buffer    : Bytes;
      S         : in out Stream;
      Term      : Bytes;
      Include   : Boolean;
      Consume   : Boolean;
      EOS_Error : Boolean;
      Data      : out Slice)
   with
     Pre  => Is_Valid (S, Buffer) and then Term'Length > 0,
     Post =>
       Same_Window (S'Old, S)
       and then Is_Valid (S, Buffer)
       and then Within (Data, Buffer)
       and then (if OK (S'Old) and then Byte_Arrays.Find_Multi (Buffer, Rest (S'Old), Term) <= Rest (S'Old).Last
                 then
                   OK (S)
                   and then Bits_Left (S) = 0
                   and then Data.First = Next_Index (S'Old)
                   and then Data.Last
                            = (if Include
                               then Byte_Arrays.Find_Multi (Buffer, Rest (S'Old), Term) + (Term'Length - 1)
                               else Byte_Arrays.Find_Multi (Buffer, Rest (S'Old), Term) - 1)
                   and then Next_Index (S)
                            = (if Consume
                               then Byte_Arrays.Find_Multi (Buffer, Rest (S'Old), Term) + Term'Length
                               else Byte_Arrays.Find_Multi (Buffer, Rest (S'Old), Term))
                 elsif OK (S'Old) and then not EOS_Error
                 then OK (S) and then Bits_Left (S) = 0 and then Data = Rest (S'Old) and then Is_EOF (S)
                 else
                   not OK (S)
                   and then Is_Empty (Data)
                   and then Pos (S) = Pos (S'Old)
                   and then Bits_Left (S) = Bits_Left (S'Old)
                   and then Status (S) = (if OK (S'Old) then End_Of_Stream else Status (S'Old)));

   --  The bytes that were read between two states of a stream
   function Between (From, To : Stream) return Slice
   with
     Pre  => Same_Window (From, To) and then Next_Index (From) <= Next_Index (To),
     Post =>
       Between'Result.First = Next_Index (From)
       and then Between'Result.Last = Next_Index (To) - 1
       and then Covers (From, Between'Result);

   --  The bytes that a stream passed over from the state From to the state To as a slice of the buffer, up to
   --  and including the byte that a bit field has begun.  It is empty if To is not a later state of the stream
   --  that From is, so that it can be asked for without a proof that it is.  This is the input that a value
   --  occupied, as a value that is written again from the buffer needs it.
   function Span (Buffer : Bytes; From, To : Stream) return Slice
   with
     Post =>
       (if Same_Window (From, To) and then Next_Index (From) <= Next_Index (To)
        then Span'Result = Between (From, To)
        else Is_Empty (Span'Result))
       and then (if Is_Valid (To, Buffer) then Within (Span'Result, Buffer));

   --  Read Count elements of Element_Size bytes each, which is how a
   --  repetition of a type of fixed size is read: the elements stay in the
   --  buffer and are decoded when asked for.
   procedure Read_Elements (S : in out Stream; Count : Length; Element_Size : Length; Data : out Slice)
   with
     Pre  => Element_Size > 0,
     Post =>
       Same_Window (S'Old, S)
       and then Covers (S, Data)
       and then (if not OK (S'Old) then not OK (S))
       and then Next_Index (S'Old) <= Next_Index (S)
       and then Pos (S'Old) <= Pos (S)
       and then (if OK (S)
                 then
                   Data.First = Next_Index (S'Old)
                   and then Size (Data) mod Element_Size = 0
                   and then Size (Data) / Element_Size = Count
                   and then Next_Index (S) = Data.Last + 1
                 else Is_Empty (Data) and then Next_Index (S) = Next_Index (S'Old));

   --  Read elements of Element_Size bytes each up to the end of the
   --  stream.  Fails with End_Of_Stream if the last one is incomplete.
   procedure Read_Elements_Full (S : in out Stream; Element_Size : Length; Data : out Slice)
   with
     Pre  => Element_Size > 0,
     Post =>
       Same_Window (S'Old, S)
       and then Covers (S, Data)
       and then (if not OK (S'Old) then not OK (S))
       and then Next_Index (S'Old) <= Next_Index (S)
       and then Pos (S'Old) <= Pos (S)
       and then (if OK (S)
                 then Data.First = Next_Index (S'Old) and then Size (Data) mod Element_Size = 0 and then Is_EOF (S)
                 else Is_Empty (Data) and then Next_Index (S) = Next_Index (S'Old));

   --  Read as many bytes as Expected has and fail with Validation_Not_Equal
   --  if they differ from it.  This is how a "contents" attribute is read.
   procedure Read_Contents (Buffer : Bytes; S : in out Stream; Expected : Bytes)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Is_Valid (S, Buffer)
       and then (if OK (S'Old) and then Expected'Length <= Remaining (S'Old)
                 then
                   Same_Window (S'Old, S)
                   and then Pos (S) = Pos (S'Old) + Expected'Length
                   and then Bits_Left (S) = 0
                   and then Status (S) in Success | Validation_Not_Equal
                 else Consumed (S'Old, S, Expected'Length));

   ---------------------------------------------------------------------
   --  Substreams
   --
   --  A field with a size of its own is parsed from a stream that covers
   --  just its bytes, so that it cannot read beyond them.  Substream makes
   --  that stream and moves the parent past the field.  When the field has
   --  been parsed, Join hands a failure of the substream to the parent.
   ---------------------------------------------------------------------

   --  A stream over the next Count bytes of S.  Fails with End_Of_Stream
   --  if fewer are left; Sub is then empty and has failed as well.
   procedure Substream (Buffer : Bytes; S : in out Stream; Count : Length; Sub : out Stream)
   with
     Inline,
     Pre  => Is_Valid (S, Buffer),
     Post =>
       Consumed (S'Old, S, Count)
       and then Is_Valid (S, Buffer)
       and then Is_Valid (Sub, Buffer)
       and then Pos (Sub) = 0
       and then Bits_Left (Sub) = 0
       and then Status (Sub) = Status (S)
       and then (if OK (S) then Size (Sub) = Count and then Next_Index (Sub) = Next_Index (S'Old) else Size (Sub) = 0);

   --  Let S fail for the reason Sub has failed for, if it has and S has not
   procedure Join (S : in out Stream; Sub : Stream)
   with
     Inline,
     Post =>
       Same_Window (S'Old, S)
       and then Pos (S) = Pos (S'Old)
       and then Next_Index (S) = Next_Index (S'Old)
       and then Bits_Left (S) = Bits_Left (S'Old)
       and then Status (S) = (if OK (S'Old) then Status (Sub) else Status (S'Old));

   --  True if Item lies inside the bytes S covers.  Slices delivered by a
   --  stream do; together with Is_Valid this gives Within (Item, Buffer).
   function Covers (S : Stream; Item : Slice) return Boolean
   with Ghost;

private

   --  First .. Last are the indices of the bytes the stream covers, Next is
   --  the index of the next byte to read.
   --
   --  What always holds for a stream is a predicate rather than a type
   --  invariant: for an invariant GNAT wraps the body of every operation,
   --  and on a light run-time library such a body is not inlined into its
   --  callers, which triples the instructions a parser needs.
   type Stream is record
      First : Length := 1;
      Last  : Length := 0;
      Next  : Length := 1;
      State : Status_Kind := Success;

      --  Bits of the byte at Next - 1 that a bit field has not read yet.
      --  They are not kept here; they are taken from the buffer again.
      Unread : Bit_Remainder := 0;
   end record
   with
     Predicate =>
       Stream.First >= 1
       and then Stream.Last < Length'Last
       and then Stream.Last >= Stream.First - 1
       and then Stream.Next >= Stream.First
       and then Stream.Next - 1 <= Stream.Last
       and then (if Stream.Unread > 0 then Stream.Next > Stream.First);

   function OK (S : Stream) return Boolean
   is (S.State = Success);

   function Status (S : Stream) return Status_Kind
   is (S.State);

   function Size (S : Stream) return Length
   is (S.Last - S.First + 1);

   function Pos (S : Stream) return Length
   is (S.Next - S.First);

   function Next_Index (S : Stream) return Length
   is (S.Next);

   function Bits_Left (S : Stream) return Bit_Remainder
   is (S.Unread);

   function Is_EOF (S : Stream) return Boolean
   is (S.Next > S.Last and then S.Unread = 0);

   function Rest (S : Stream) return Slice
   is (First => S.Next, Last => S.Last);

   function Is_Valid (S : Stream; Buffer : Bytes) return Boolean
   is (S.Last < S.First or else (S.First >= Buffer'First and then S.Last <= Buffer'Last));

   function Offset (S : Stream; Buffer : Bytes) return Length
   is (if Buffer'Length > 0 and then S.Next >= Buffer'First and then S.Next - Buffer'First <= Buffer'Length
       then S.Next - Buffer'First
       else 0);

   function Same_Window (Left, Right : Stream) return Boolean
   is (Left.First = Right.First and then Left.Last = Right.Last);

   function Covers (S : Stream; Item : Slice) return Boolean
   is (Is_Empty (Item) or else (Item.First >= S.First and then Item.Last <= S.Last));

   function Between (From, To : Stream) return Slice
   is (First => From.Next, Last => To.Next - 1);

   function Span (Buffer : Bytes; From, To : Stream) return Slice
   is (if Same_Window (From, To) and then From.Next <= To.Next
       then (First => From.Next, Last => To.Next - 1)
       else (First => 1, Last => 0));

end Kaitai.Streams;
