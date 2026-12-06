with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with String_Table;
with Test_Support;   use Test_Support;

package body String_Table_Tests is

   procedure Run is
      use String_Table;
      --  Three entries, each an offset into the pool and a value, then the pool "the", "rain", "day"
      Data       : constant Bytes (1 .. 23) :=
        (3,
         0,
         10,
         0,
         4,
         20,
         0,
         9,
         30,
         0,
         16#74#,
         16#68#,
         16#65#,
         0,
         16#72#,
         16#61#,
         16#69#,
         16#6E#,
         0,
         16#64#,
         16#61#,
         16#79#,
         0);
      --  No entry, an empty pool
      Empty      : constant Bytes (1 .. 1) := (1 => 0);
      --  The offset of the only entry lies behind the pool, and the pool has no terminator at its end
      Past       : constant Bytes (1 .. 6) := (1, 7, 1, 0, 16#61#, 0);
      Open_Ended : constant Bytes (1 .. 6) := (1, 0, 1, 0, 16#61#, 16#62#);
      S          : Stream := Open (Data);
      V          : String_Table.T;

      --  The name of the entry that is read, and whether it could be
      procedure Name_Of
        (Table : String_Table.T; Buffer : Bytes; Index : Length; Text : out Slice; Outcome : out Status_Kind)
      is
         Item : Entry_Type.T;
      begin
         Get_Entries (Table, Buffer, Index, Item);
         if Entry_Type.Valid (Item) then
            Entry_Type.Name (Item, Buffer, Pool_Window (Table), Text, Outcome);
         else
            Text := (First => 1, Last => 0);
            Outcome := End_Of_Stream;
         end if;
      end Name_Of;

      Text    : Slice;
      Outcome : Status_Kind;
   begin
      Group ("examples string_table");
      Parse (V, Data, S);
      Check (Valid (V) and then Belongs_To (V, Data), "parses the data");
      if Valid (V) and then Belongs_To (V, Data) then
         Check (Entries_Count (V) = 3, "three entries");
         Check
           (Pool_Window (V).First = 11 and then Size (Pool_Window (V)) = 13,
            "the window of the pool is the bytes that the pool was parsed from");
         Name_Of (V, Data, 0, Text, Outcome);
         Check
           (Outcome = Success and then Size (Text) = 3 and then Data (Text.First) = 16#74#, "the first name is the");
         Name_Of (V, Data, 1, Text, Outcome);
         Check
           (Outcome = Success and then Size (Text) = 4 and then Data (Text.First) = 16#72#, "the second name is rain");
         Name_Of (V, Data, 2, Text, Outcome);
         Check
           (Outcome = Success and then Size (Text) = 3 and then Data (Text.First) = 16#64#, "the third name is day");
      end if;

      S := Open (Empty);
      Parse (V, Empty, S);
      Check (Valid (V) and then Belongs_To (V, Empty), "parses the empty table");
      if Valid (V) and then Belongs_To (V, Empty) then
         Check (Entries_Count (V) = 0 and then Size (Pool_Window (V)) = 0, "no entry and an empty window");
      end if;

      S := Open (Past);
      Parse (V, Past, S);
      Check (Valid (V) and then Belongs_To (V, Past), "parses the table with an offset behind the pool");
      if Valid (V) and then Belongs_To (V, Past) then
         Name_Of (V, Past, 0, Text, Outcome);
         Check (Outcome /= Success, "the name behind the end of the window is not read");
      end if;

      S := Open (Open_Ended);
      Parse (V, Open_Ended, S);
      if Valid (V) and then Belongs_To (V, Open_Ended) then
         Name_Of (V, Open_Ended, 0, Text, Outcome);
         Check (Outcome /= Success, "the name that has no terminator inside the window is not read");
      else
         Check (True, "the pool without a terminator is not parsed");
      end if;
   end Run;

end String_Table_Tests;
