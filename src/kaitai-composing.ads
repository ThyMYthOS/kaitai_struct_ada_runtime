--  What generated code needs to make a byte array or a string that the input does not hold: the decimal form of an
--  integer (`.to_s`), the concatenation of strings and byte arrays (`+`, f-strings, computed arrays) and the
--  reverse of a string (`.reverse`).  A made value is written piece by piece to an array of the caller, Work.  The
--  part of Work that has been written is Work (Work'First .. Last), and every operation appends after Last.
--
--  The cursor Last and the flag OK are the state of the sequence of appends of one value.  OK is sticky: an
--  operation that finds it False does nothing, so that generated code is a flat list of appends followed by one test
--  of OK.  An append that does not fit changes neither Work nor Last and sets OK to False.  The caller starts with
--  Last = Work'First - 1 and OK = True.
--
--  An array whose first index is below 1 has no Work'First - 1, so a subprogram that makes a value in an array that
--  its caller gives states `Storage'First >= 1` in its precondition, as the accessors of fields with `process` do,
--  and needs no more.  An empty array may have any last index: Is_Cursor and Room are written in terms of
--  Work'Length so that the operations accept `Bytes (5 .. 1)`, to which nothing can be appended.
--
--  The operations write in place.  Formatting an integer with Kaitai.Strings.Put_Integer and appending the result
--  costs about 40 percent more instructions than Append_Integer.

with Kaitai.Types; use Kaitai.Types;

package Kaitai.Composing
  with Pure, SPARK_Mode, Always_Terminates
is

   --  The number of characters of the decimal form of Value, as Append_Integer writes it: the digits without leading
   --  zeros, and a '-' in front if Value is negative.  This is what `.to_s` of the expression language gives, and
   --  what Python's str gives: -5 is "-5", S64'First is "-9223372036854775808" and 0 is "0".
   function Decimal_Size (Value : S64) return Length
   with
     Post =>
       Decimal_Size'Result in 1 .. 20
       and then (if Value in 0 .. 9 then Decimal_Size'Result = 1)
       and then (if Value in -9 .. -1 then Decimal_Size'Result = 2)
       and then (if Value = S64'First then Decimal_Size'Result = 20);

   --  True if Last is a cursor in Work: Work (Work'First .. Last) is part of Work, and Last is Work'First - 1 if Work
   --  is empty, whatever its bounds.  It says the same as `Last in Work'First - 1 .. Work'Last` for an array that has
   --  bytes, and it holds for an empty array of which only Work'First is at least 1, which that does not.
   function Is_Cursor (Work : Bytes; Last : Length) return Boolean
   is (Work'First >= 1 and then Last >= Work'First - 1 and then Last - (Work'First - 1) <= Length (Work'Length))
   with Inline;

   --  The number of bytes that can be appended after Last
   function Room (Work : Bytes; Last : Length) return Length
   is (Length (Work'Length) - (Last - (Work'First - 1)))
   with Inline, Pre => Is_Cursor (Work, Last);

   --  Append the bytes of Source
   procedure Append_Bytes (Work : in out Bytes; Last : in out Length; Source : Bytes; OK : in out Boolean)
   with
     Pre  => Is_Cursor (Work, Last),
     Post =>
       Is_Cursor (Work, Last)
       and then (if not OK'Old then not OK)
       and then (if OK'Old then OK = (Length (Source'Length) <= Room (Work, Last'Old)))
       and then (if OK
                 then
                   Last = Last'Old + Length (Source'Length)
                   and then (for all I in Work'First .. Last'Old => Work (I) = Work'Old (I))
                   and then (for all I in 1 .. Length (Source'Length) =>
                               Work (Last'Old + I) = Source (Source'First + (I - 1)))
                 else Last = Last'Old and then Work = Work'Old);

   --  Append the bytes of Item of Buffer
   procedure Append_Slice (Work : in out Bytes; Last : in out Length; Buffer : Bytes; Item : Slice; OK : in out Boolean)
   with
     Pre  => Is_Cursor (Work, Last) and then Within (Item, Buffer),
     Post =>
       Is_Cursor (Work, Last)
       and then (if not OK'Old then not OK)
       and then (if OK'Old then OK = (Size (Item) <= Room (Work, Last'Old)))
       and then (if OK
                 then
                   Last = Last'Old + Size (Item)
                   and then (for all I in Work'First .. Last'Old => Work (I) = Work'Old (I))
                   and then (for all I in 1 .. Size (Item) => Work (Last'Old + I) = Buffer (Item.First + (I - 1)))
                 else Last = Last'Old and then Work = Work'Old);

   --  Append a copy of Work (Item), which lies in the part written so far
   procedure Append_Copy (Work : in out Bytes; Last : in out Length; Item : Slice; OK : in out Boolean)
   with
     Pre  => Is_Cursor (Work, Last) and then Within (Item, Work) and then Item.Last <= Last,
     Post =>
       Is_Cursor (Work, Last)
       and then (if not OK'Old then not OK)
       and then (if OK'Old then OK = (Size (Item) <= Room (Work, Last'Old)))
       and then (if OK
                 then
                   Last = Last'Old + Size (Item)
                   and then (for all I in Work'First .. Last'Old => Work (I) = Work'Old (I))
                   and then (for all I in 1 .. Size (Item) => Work (Last'Old + I) = Work'Old (Item.First + (I - 1)))
                 else Last = Last'Old and then Work = Work'Old);

   --  Append the characters of Literal, each taken as one byte
   procedure Append_Literal (Work : in out Bytes; Last : in out Length; Literal : String; OK : in out Boolean)
   with
     Pre  => Is_Cursor (Work, Last),
     Post =>
       Is_Cursor (Work, Last)
       and then (if not OK'Old then not OK)
       and then (if OK'Old then OK = (Length (Literal'Length) <= Room (Work, Last'Old)))
       and then (if OK
                 then
                   Last = Last'Old + Length (Literal'Length)
                   and then (for all I in Work'First .. Last'Old => Work (I) = Work'Old (I))
                   and then (for all I in 1 .. Length (Literal'Length) =>
                               Work (Last'Old + I) = Byte (Character'Pos (Literal (Literal'First + Integer (I - 1)))))
                 else Last = Last'Old and then Work = Work'Old);

   --  Append the decimal form of Value, `.to_s` of an integer: Decimal_Size (Value) bytes, a '-' if Value is
   --  negative, then the digits '0' .. '9'
   procedure Append_Integer (Work : in out Bytes; Last : in out Length; Value : S64; OK : in out Boolean)
   with
     Pre  => Is_Cursor (Work, Last),
     Post =>
       Is_Cursor (Work, Last)
       and then (if not OK'Old then not OK)
       and then (if OK'Old then OK = (Decimal_Size (Value) <= Room (Work, Last'Old)))
       and then (if OK
                 then
                   Last = Last'Old + Decimal_Size (Value)
                   and then (for all I in Work'First .. Last'Old => Work (I) = Work'Old (I))
                   and then (if Value < 0 then Work (Last'Old + 1) = 45)
                   and then (for all I in Last'Old + 1 + (if Value < 0 then 1 else 0) .. Last => Work (I) in 48 .. 57)
                   and then (if Value = 0 then Last = Last'Old + 1 and then Work (Last) = 48)
                 else Last = Last'Old and then Work = Work'Old);

   --  Reverse the characters of the UTF-8 string Item of Work in place, `.reverse` of the expression language, which
   --  reverses by characters (code points), as the Python, Java, JavaScript and Ruby targets do.  A character of
   --  several bytes keeps its bytes in order.  For ASCII it is the reverse of the bytes.  The bytes outside Item do
   --  not change.
   --
   --  The operation is total.  A string that is not well formed UTF-8 is reversed in units, so that the result has the
   --  bytes of Item and no error arises: every byte that is not a continuation byte (16#80# .. 16#BF#) begins a unit,
   --  which is that byte and the continuation bytes that follow it, and continuation bytes at the start of Item are a
   --  unit of their own.  The units stand in reverse order, the bytes of each in their order.  For a well formed
   --  string the units are the characters.
   procedure Reverse_Characters (Work : in out Bytes; Item : Slice)
   with
     Pre  => Within (Item, Work),
     Post =>
       (for all I in Work'Range => (if I not in Item.First .. Item.Last then Work (I) = Work'Old (I)))
       and then (if (for all I in Item.First .. Item.Last => Work'Old (I) < 128)
                 then (for all I in Item.First .. Item.Last => Work (I) = Work'Old (Item.First + (Item.Last - I))));

end Kaitai.Composing;
