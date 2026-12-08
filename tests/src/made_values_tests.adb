with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Made_Values;
with Test_Support;   use Test_Support;

package body Made_Values_Tests is

   --  The bytes of a string, for the comparison with what an accessor wrote
   function Chars (Item : String) return Bytes is
      Result : Bytes (1 .. Length (Item'Length));
   begin
      for I in Result'Range loop
         Result (I) := Byte (Character'Pos (Item (Item'First + Integer (I - 1))));
      end loop;
      return Result;
   end Chars;

   procedure Run is
      --  id = 1000, temperature = -5, name = "Ada!", mark = "#Ada!"
      Data : constant Bytes := (16#E8#, 16#03#, 16#FB#, 65, 100, 97, 33, 35, 65, 100, 97, 33);
      S    : Stream := Open (Data);
      This : Made_Values.T;
   begin
      Group ("examples made_values");
      Made_Values.Parse (This, Data, S);
      Check (Made_Values.Valid (This), "parses");
      if not Made_Values.Valid (This) then
         return;
      end if;

      declare
         Work    : Bytes (5 .. 24) := (others => 0);
         Last    : Length;
         Outcome : Status_Kind;
      begin
         Made_Values.Label (This, Data, Work, Last, Outcome);
         Check
           (Outcome = Success and then Last = 13 and then Work (5 .. Last) = Chars ("1000:Ada!"),
            "the text of an integer, a literal and a field are written from Storage'First");
         Check (Work (14 .. 24) = (1 .. 11 => 0), "nothing behind the value is touched");

         Made_Values.Temperature_Text (This, Work, Last, Outcome);
         Check (Outcome = Success and then Work (5 .. Last) = Chars ("-5"), "a negative number has its sign");

         Made_Values.Backwards (This, Data, Work, Last, Outcome);
         Check (Outcome = Success and then Work (5 .. Last) = Chars ("!adA"), "reverse");

         Made_Values.Line (This, Data, Work, Last, Outcome);
         Check (Outcome = Success and then Work (5 .. Last) = Chars ("Ada!=-5"), "an f-string");

         Made_Values.Frame (This, Work, Last, Outcome);
         Check
           (Outcome = Success and then Work (5 .. Last) = (2, 16#E8#, 3, 3),
            "bytes that are made from integers, a shift is a division");
      end;

      declare
         Exact   : Bytes (1 .. 9) := (others => 7);
         Small   : Bytes (3 .. 10) := (others => 9);
         Last    : Length;
         Outcome : Status_Kind;
      begin
         Made_Values.Label (This, Data, Exact, Last, Outcome);
         Check
           (Outcome = Success and then Last = 9 and then Exact = Chars ("1000:Ada!"),
            "a Storage that has just room for the value, which is less than the most it could need");
         Made_Values.Label (This, Data, Small, Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 2, "a Storage that is too small is reported");
         Made_Values.Label (This, Data, Exact (1 .. 0), Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 0, "an empty Storage is too small");
      end;

      Check
        (Made_Values.Label (This, Data).Size = 9
         and then Made_Values.Label (This, Data).Data (1 .. 9) = Chars ("1000:Ada!"),
         "the function returns a Text of the size of the value");
      Check (Made_Values.Temperature_Text (This).Size = 2, "the text of an integer of one byte");
      Check (Made_Values.Frame (This).Size = 4, "the function of computed bytes");
      Check (Made_Values.Label_Length (This, Data) = 9, "the length of a made string, without making it");
      Check (Made_Values.Frame_Last (This) = 3, "the last byte of computed bytes");
      Check (Made_Values.Is_Marked (This, Data), "a concatenation is compared with a field piece by piece");
   end Run;

end Made_Values_Tests;
