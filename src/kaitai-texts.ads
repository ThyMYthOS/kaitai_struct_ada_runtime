--  A byte array or a string that is a value of its own: the result of a function, a local variable, a field of a
--  record.  Where a made value (see Kaitai.Composing) has a size that follows from the description, a generated
--  function returns it as a Text of that capacity.  The type needs no heap and no secondary stack as long as the
--  subtype of the result is constrained: `subtype Name_Text is Text (16);` and `function Name return Name_Text`.
--
--  One type serves bytes and strings.  As a slice of the input does not say whether it holds bytes or a string, nor
--  in which encoding, a Text does not either; the code that uses it knows from the description and picks
--  Kaitai.Byte_Arrays or Kaitai.Strings for the operations that depend on it.  Operations that look at the bytes
--  only are here.

with Kaitai.Byte_Arrays;
with Kaitai.Types; use Kaitai.Types;

package Kaitai.Texts
  with Pure, SPARK_Mode, Always_Terminates
is

   use type Kaitai.Byte_Arrays.Order;

   --  The capacities that Text has: every length that an array of bytes can have
   subtype Capacity_Range is Length range 0 .. Length'Last - 1;

   --  At most Capacity bytes.  The bytes are Data (1 .. Size); those after Size are of no meaning and are not looked
   --  at by any operation of this package, so two Texts with the same content are equal in the sense of "=" below
   --  but not necessarily in that of a comparison of the records component by component.
   type Text
     (Capacity : Capacity_Range)  --  the most bytes that the value can have
   is record
      Size : Length := 0;  --  number of bytes that the value has, at most Capacity
      Data : Bytes (1 .. Capacity) := (others => 0);  --  the bytes of the value are Data (1 .. Size)
   end record
   with Predicate => Text.Size <= Text.Capacity;

   --  The bytes of Item as a slice of Item.Data, which is the buffer to give with it: to Kaitai.Strings.Equal_Literal
   --  and the like, and for a copy `Item.Data (1 .. Item.Size)`
   function Content (Item : Text) return Slice
   is (First => 1, Last => Item.Size)
   with Inline, Post => Within (Content'Result, Item.Data) and then Size (Content'Result) = Item.Size;

   --  Make Item hold the bytes of Source, which must fit
   procedure Assign (Item : in out Text; Source : Bytes)
   with
     Pre  => Length (Source'Length) <= Item.Capacity,
     Post =>
       Item.Capacity = Item'Old.Capacity
       and then Item.Size = Length (Source'Length)
       and then (for all I in 1 .. Item.Size => Item.Data (I) = Source (Source'First + (I - 1)));

   --  Make Item hold the bytes of Source of Buffer, which must fit
   procedure Assign (Item : in out Text; Buffer : Bytes; Source : Slice)
   with
     Pre  => Within (Source, Buffer) and then Size (Source) <= Item.Capacity,
     Post =>
       Item.Capacity = Item'Old.Capacity
       and then Item.Size = Size (Source)
       and then (for all I in 1 .. Item.Size => Item.Data (I) = Buffer (Source.First + (I - 1)));

   --  True if Left and Right hold the same bytes; their capacities may differ
   function "=" (Left, Right : Text) return Boolean
   with
     Post =>
       "="'Result = (Left.Size = Right.Size and then (for all I in 1 .. Left.Size => Left.Data (I) = Right.Data (I)));

   --  True if Item holds exactly the bytes of Expected
   function Equal (Item : Text; Expected : Bytes) return Boolean
   with
     Post =>
       Equal'Result
       = (Item.Size = Length (Expected'Length)
          and then (for all I in 1 .. Item.Size => Item.Data (I) = Expected (Expected'First + (I - 1))));

   --  True if Item holds exactly the bytes of Other of Buffer
   function Equal (Item : Text; Buffer : Bytes; Other : Slice) return Boolean
   with
     Pre  => Within (Other, Buffer),
     Post =>
       Equal'Result
       = (Item.Size = Size (Other)
          and then (for all I in 1 .. Item.Size => Item.Data (I) = Buffer (Other.First + (I - 1))));

   --  True if the bytes of Item are exactly the characters of Literal, each Character taken as one byte
   function Equal_Literal (Item : Text; Literal : String) return Boolean
   with
     Post =>
       Equal_Literal'Result
       = (Item.Size = Length (Literal'Length)
          and then (for all I in 1 .. Item.Size =>
                      Item.Data (I) = Byte (Character'Pos (Literal (Literal'First + Integer (I - 1))))));

   --  Left compared with Right byte by byte, as Kaitai.Byte_Arrays.Compare does
   function Compare (Left, Right : Text) return Kaitai.Byte_Arrays.Order
   with Post => Compare'Result = Kaitai.Byte_Arrays.Compare (Left.Data (1 .. Left.Size), Right.Data (1 .. Right.Size));

end Kaitai.Texts;
