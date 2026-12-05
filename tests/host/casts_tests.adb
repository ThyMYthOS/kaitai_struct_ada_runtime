with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Casts;
with Test_Support;   use Test_Support;

package body Casts_Tests is

   procedure Run is
      use Casts;
      --  Two operations, a number (code 1, 0x1234) and a text (code 2, "hi"), then the head, a number with the value 7,
      --  and at offset 9 a text "ok", which is the instance `trailer`
      Data   : constant Bytes (1 .. 12) := (1, 16#34#, 16#12#, 2, 16#68#, 16#69#, 1, 7, 0, 2, 16#6F#, 16#6B#);
      --  The two operations the other way round: a text, then a number; and the head is a text
      Turned : constant Bytes (1 .. 12) := (2, 16#68#, 16#69#, 1, 16#34#, 16#12#, 2, 16#6F#, 16#6B#, 2, 16#6F#, 16#6B#);
      --  The data end inside the trailer
      Short  : constant Bytes (1 .. 10) := Data (1 .. 10);
      S      : Stream := Open (Data);
      V      : Casts.T;
   begin
      Group ("examples casts");
      Parse (V, Data, S);
      Check (Valid (V) and then Belongs_To (V, Data), "parses the data");
      if Valid (V) and then Belongs_To (V, Data) then
         Check (Has_First_Num (V), "the first operation is a number: its cast has a value");
         if Has_First_Num (V) then
            Check (Num_Type.Value (First_Num (V)) = 16#1234#, "the number is 0x1234");
         end if;
         Check (Has_First_Num_Value (V) and then First_Num_Value_Field (V) = 16#1234#, "the integer of the cast");
         Check (Has_Second_Text (V, Data), "the second operation is a text: its cast has a value");
         if Has_Second_Text (V, Data) then
            declare
               Letters : constant Slice := Second_Text (V, Data);
            begin
               Check (Size (Letters) = 2 and then Data (Letters.First) = 16#68#, "the text is hi");
            end;
         end if;
         Check (Op_Type.Code (Head_Copy (V, Data)) = 1, "the value instance that is the field head");
         Check (Has_Head_Code (V) and then Head_Code (V) = 1, "the integer that is cast to u1");
         declare
            Again   : Op_Type.T;
            Outcome : Status_Kind;
         begin
            Trailer_Op (V, Data, Again, Outcome);
            Check (Outcome = Success and then Op_Type.Valid (Again), "the trailer is parsed under the name trailer_op");
            Check (Op_Type.Code (Again) = 2, "the trailer is a text");
         end;
      end if;

      --  The other way round, the casts have no value
      S := Open (Turned);
      Parse (V, Turned, S);
      Check (Valid (V) and then Belongs_To (V, Turned), "parses the turned data");
      if Valid (V) and then Belongs_To (V, Turned) then
         Check (not Has_First_Num (V), "the first operation is a text: no number");
         Check (not Has_First_Num_Value (V), "no integer of the number either");
         Check (not Has_Second_Text (V, Turned), "the second operation is a number: no text");
      end if;

      --  The trailer is not there
      S := Open (Short);
      Parse (V, Short, S);
      Check (Valid (V) and then Belongs_To (V, Short), "parses the short data");
      if Valid (V) and then Belongs_To (V, Short) then
         declare
            Again   : Op_Type.T;
            Outcome : Status_Kind;
         begin
            Trailer_Op (V, Short, Again, Outcome);
            Check (Outcome /= Success and then not Op_Type.Valid (Again), "the trailer that does not fit has no value");
         end;
      end if;
   end Run;

end Casts_Tests;
