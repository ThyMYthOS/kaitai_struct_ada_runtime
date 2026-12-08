with Const_Values;
with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Test_Support;   use Test_Support;

package body Const_Values_Tests is

   procedure Run is
      Data : constant Bytes := (16#4B#, 16#53#, 16#59#);
      S    : Stream := Open (Data);
      This : Const_Values.T;
   begin
      Group ("examples const_values");
      Const_Values.Parse (This, Data, S);
      Check (Const_Values.Valid (This), "parses");
      if not Const_Values.Valid (This) then
         return;
      end if;

      declare
         Work    : Bytes (5 .. 14) := (others => 0);
         Last    : Length;
         Outcome : Status_Kind;
      begin
         Const_Values.Magic (This, Work, Last, Outcome);
         Check
           (Outcome = Success and then Last = 7 and then Work (5 .. Last) = (16#4B#, 16#53#, 16#59#),
            "a constant array of bytes is written from Storage'First");
         Check (Work (8 .. 14) = (1 .. 7 => 0), "nothing behind the value is touched");

         Const_Values.Greeting (This, Work, Last, Outcome);
         Check
           (Outcome = Success
            and then Last = 11
            and then Work (5 .. Last) = (16#67#, 16#72#, 16#C3#, 16#BC#, 16#C3#, 16#9F#, 16#65#),
            "a string with characters that are not ASCII is written as UTF-8 bytes");

         Const_Values.Joined (This, Work, Last, Outcome);
         Check
           (Outcome = Success and then Last = 8 and then Work (5 .. Last) = (16#61#, 16#62#, 16#63#, 16#64#),
            "the concatenation of two literals is made when the code is generated");
      end;

      declare
         Small   : Bytes (1 .. 2) := (others => 9);
         Last    : Length;
         Outcome : Status_Kind;
      begin
         Const_Values.Magic (This, Small, Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 0, "a Storage that is too small is reported");
         Check (Small = (9, 9), "and is left as it was");
         Const_Values.Magic (This, Small (2 .. 2), Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 1, "Last is Storage'First - 1 then");
      end;

      Check
        (Const_Values.Magic (This).Size = 3 and then Const_Values.Magic (This).Data = Data, "the function of Magic");
      Check
        (Const_Values.Greeting (This).Size = 7 and then Const_Values.Joined (This).Size = 4,
         "the function returns a Text of the size of the constant");
      Check (Const_Values.Greeting_Length (This) = 5, "the length of a string counts characters, not bytes");
      Check (Const_Values.Magic_Last (This) = 89, "the last byte of a constant array");
      Check (Const_Values.Tag_Is_Magic (This, Data), "a field is compared with a literal");
   end Run;

end Const_Values_Tests;
