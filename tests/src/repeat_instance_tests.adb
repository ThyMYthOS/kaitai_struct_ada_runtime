with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Repeat_Instance;
with Test_Support;   use Test_Support;

package body Repeat_Instance_Tests is

   procedure Run is
      use Repeat_Instance;
      --  A table at 12 of two entries of four bytes
      Data    : constant Bytes (1 .. 20) :=
        (16#0C#,
         16#00#,
         16#00#,
         16#00#,
         16#04#,
         16#00#,
         16#00#,
         16#00#,
         16#02#,
         16#00#,
         16#00#,
         16#00#,
         16#11#,
         16#11#,
         16#11#,
         16#11#,
         16#22#,
         16#22#,
         16#22#,
         16#22#);
      --  The same, but with three entries: the third is not there
      Short   : constant Bytes (1 .. 20) :=
        (16#0C#,
         16#00#,
         16#00#,
         16#00#,
         16#04#,
         16#00#,
         16#00#,
         16#00#,
         16#03#,
         16#00#,
         16#00#,
         16#00#,
         16#11#,
         16#11#,
         16#11#,
         16#11#,
         16#22#,
         16#22#,
         16#22#,
         16#22#);
      --  A position at 0: there is no table of structures (if: ofs > 0), and the three entries of bytes are the header
      Zero    : constant Bytes (1 .. 12) :=
        (16#00#, 16#00#, 16#00#, 16#00#, 16#04#, 16#00#, 16#00#, 16#00#, 16#03#, 16#00#, 16#00#, 16#00#);
      --  A table far beyond the data, and no entry in it
      Beyond  : constant Bytes (1 .. 12) :=
        (16#00#, 16#00#, 16#00#, 16#10#, 16#04#, 16#00#, 16#00#, 16#00#, 16#00#, 16#00#, 16#00#, 16#00#);
      --  2**31 - 1 entries of four bytes at 12, in twelve bytes
      Huge    : constant Bytes (1 .. 12) :=
        (16#0C#, 16#00#, 16#00#, 16#00#, 16#04#, 16#00#, 16#00#, 16#00#, 16#FF#, 16#FF#, 16#FF#, 16#7F#);
      --  2**31 - 1 entries of no byte: they read nothing, so the loop ends with the first
      Nothing : constant Bytes (1 .. 12) :=
        (16#0C#, 16#00#, 16#00#, 16#00#, 16#00#, 16#00#, 16#00#, 16#00#, 16#FF#, 16#FF#, 16#FF#, 16#7F#);
      S       : Stream := Open (Data);
      This    : Repeat_Instance.T;
      Where   : Entries_Cursor;
      Slot    : Slice;
      There   : Records_Cursor;
      Item    : Rec_Type.T;
      Outcome : Status_Kind;
   begin
      Group ("examples repeat_instance");
      Parse (This, Data, S);
      Check (Valid (This) and then Belongs_To (This, Data), "parses the header");
      if Valid (This) and then Belongs_To (This, Data) then
         Entries (This, Data, Where, Outcome);
         Check (Outcome = Success and then Remaining (Where) = 2, "two entries");
         if Outcome = Success and then Remaining (Where) = 2 then
            Next (This, Data, Where, Slot);
            Check (Size (Slot) = 4 and then Data (Slot.First) = 16#11#, "the first entry");
            Next (This, Data, Where, Slot);
            Check (Size (Slot) = 4 and then Data (Slot.First) = 16#22# and then not Has_Element (Where), "the second");
         end if;
         Check (Has_Records (This), "there are records");
         if Has_Records (This) then
            Records (This, Data, There, Outcome);
            Check (Outcome = Success and then Remaining (There) = 2, "two records");
            if Outcome = Success and then Remaining (There) = 2 then
               Next (This, Data, There, Item);
               Check (Rec_Type.Valid (Item) and then Rec_Type.A (Item) = 16#1111#, "the first record");
            end if;
         end if;
      end if;

      --  The third entry is not there: the procedure says so, and there is no element to go through
      S := Open (Short);
      Parse (This, Short, S);
      if Valid (This) and then Belongs_To (This, Short) then
         Entries (This, Short, Where, Outcome);
         Check (Outcome = End_Of_Stream and then not Has_Element (Where), "a missing entry");
      end if;

      S := Open (Zero);
      Parse (This, Zero, S);
      if Valid (This) and then Belongs_To (This, Zero) then
         Check (not Has_Records (This), "no table of structures at 0");
         Entries (This, Zero, Where, Outcome);
         Check (Outcome = Success and then Remaining (Where) = 3, "three entries at 0, which are the header");
      end if;

      --  A position beyond the data is not an error where nothing is read from it
      S := Open (Beyond);
      Parse (This, Beyond, S);
      if Valid (This) and then Belongs_To (This, Beyond) then
         Entries (This, Beyond, Where, Outcome);
         Check (Outcome = Success and then Remaining (Where) = 0, "no entry beyond the data");
      end if;

      --  2**31 - 1 entries and no data for them: the first read fails, and the loop ends there
      S := Open (Huge);
      Parse (This, Huge, S);
      if Valid (This) and then Belongs_To (This, Huge) then
         Entries (This, Huge, Where, Outcome);
         Check (Outcome = End_Of_Stream and then not Has_Element (Where), "2**31 - 1 entries in twelve bytes");
         Records (This, Huge, There, Outcome);
         Check (Outcome = End_Of_Stream and then not Has_Element (There), "2**31 - 1 records in twelve bytes");
      end if;

      --  2**31 - 1 entries that read nothing: the loop ends with the first, and the count stays
      S := Open (Nothing);
      Parse (This, Nothing, S);
      if Valid (This) and then Belongs_To (This, Nothing) then
         Entries (This, Nothing, Where, Outcome);
         Check (Outcome = Success and then Remaining (Where) = 16#7FFF_FFFF#, "2**31 - 1 entries of no byte");
      end if;
   end Run;

end Repeat_Instance_Tests;
