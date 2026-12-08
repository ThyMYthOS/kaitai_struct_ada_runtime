with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Made_Limits;
with Test_Support;   use Test_Support;

package body Made_Limits_Tests is

   --  "hello", a zero byte, "abc" and 1100 bytes "x".  Both arrays are objects of the package, not of the procedure:
   --  the stack of a light run-time library on a microcontroller is small, and no function returns them, which would
   --  put them on a secondary stack
   Data   : Bytes (1 .. 6 + 3 + 1100);
   Memory : Bytes (1 .. 1102);

   procedure Run is
      S    : Stream;
      This : Made_Limits.T;
   begin
      Data := (others => 120);
      Memory := (others => 0);
      Data (1 .. 9) := (104, 101, 108, 108, 111, 0, 97, 98, 99);
      S := Open (Data);
      Group ("examples made_limits");
      Made_Limits.Parse (This, Data, S);
      Check (Made_Limits.Valid (This), "parses");
      if not Made_Limits.Valid (This) then
         return;
      end if;

      --  no bound: the size is known only when the value is made
      declare
         Exact   : Bytes renames Memory (1 .. 7);
         Short   : Bytes renames Memory (1 .. 6);
         Last    : Length;
         Outcome : Status_Kind;
      begin
         Made_Limits.Framed (This, Data, Exact, Last, Outcome);
         Check
           (Outcome = Success and then Last = 7 and then Exact (1) = 60 and then Exact (7) = 62, "no bound: it fits");
         Made_Limits.Framed (This, Data, Short, Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 0, "no bound: one byte too few is reported, not raised");
      end;

      --  bounded below the limit: a value of its own as well
      declare
         Exact   : Bytes renames Memory (1 .. 5);
         Last    : Length;
         Outcome : Status_Kind;
      begin
         Made_Limits.Short_Framed (This, Data, Exact, Last, Outcome);
         Check (Outcome = Success and then Last = 5 and then Exact = (60, 97, 98, 99, 62), "below the limit: it fits");
         Made_Limits.Short_Framed (This, Data, Exact (1 .. 4), Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 0, "below the limit: one byte too few");
         Check (Made_Limits.Short_Framed (This, Data).Size = 5, "below the limit: the function");
      end;

      --  bounded above the limit: only the procedure
      declare
         Exact   : Bytes renames Memory (1 .. 1102);
         Last    : Length;
         Outcome : Status_Kind;
      begin
         Made_Limits.Long_Framed (This, Data, Exact, Last, Outcome);
         Check
           (Outcome = Success and then Last = 1102 and then Exact (1) = 60 and then Exact (1102) = 62,
            "above the limit: it fits");
         Made_Limits.Long_Framed (This, Data, Exact (1 .. 1101), Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 0, "above the limit: one byte too few");
         Made_Limits.Long_Framed (This, Data, Exact (2 .. 1102), Last, Outcome);
         Check (Outcome = Capacity_Exceeded and then Last = 1, "above the limit: Last is Storage'First - 1");
      end;
   end Run;

end Made_Limits_Tests;
