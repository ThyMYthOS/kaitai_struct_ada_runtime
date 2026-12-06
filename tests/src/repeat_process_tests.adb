with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Kaitai.Writers;
with Repeat_Process;
with Test_Support;   use Test_Support;

package body Repeat_Process_Tests is

   procedure Run is
      use Repeat_Process;
      --  Two elements of bufs with the key 5A, then two blocks that are rotated right by one bit
      Data    : constant Bytes (1 .. 15) :=
        (16#02#,
         16#00#,
         16#00#,
         16#00#,
         16#5A#,
         16#11#,
         16#22#,
         16#33#,
         16#44#,
         16#55#,
         16#66#,
         16#03#,
         16#80#,
         16#02#,
         16#04#);
      --  2**31 - 1 elements of three bytes, and nothing after the key
      Huge    : constant Bytes (1 .. 5) := (16#FF#, 16#FF#, 16#FF#, 16#7F#, 16#5A#);
      S       : Stream := Open (Data);
      This    : Repeat_Process.T;
      Where   : Bufs_Cursor;
      Slot    : Slice;
      Target  : Bytes (1 .. 8) := (others => 0);
      Last    : Length;
      Outcome : Status_Kind;
      Place   : Blocks_Cursor;
      Block   : Block_Type.T;
      Storage : Bytes (1 .. 4) := (others => 0);
      Out_W   : Bytes (1 .. 15) := (others => 16#EE#);
      W       : Kaitai.Writers.Writer := Kaitai.Writers.Open (Out_W);
   begin
      Group ("examples repeat_process");
      Parse (This, Data, S);
      Check (Valid (This) and then Is_EOF (S), "parses all fifteen bytes");
      if Valid (This) and then Belongs_To (This, Data) then
         Check (Bufs_Count (This) = 2 and then Blocks_Count (This) = 2, "counts");
         Where := Bufs_First (This);
         Next (This, Data, Where, Slot);
         Bufs (This, Data, Slot, Target, Last, Outcome);
         Check
           (Outcome = Success and then Last = 3 and then Target (1 .. 3) = (16#4B#, 16#78#, 16#69#),
            "bufs[0] is the first three bytes with the key");
         Next (This, Data, Where, Slot);
         Bufs (This, Data, Slot, Target, Last, Outcome);
         Check
           (Outcome = Success
            and then Last = 3
            and then Target (1 .. 3) = (16#1E#, 16#0F#, 16#3C#)
            and then not Has_Element (Where),
            "bufs[1] and no third");
         Place := Blocks_First (This);
         Next (This, Data, Place, Slot);
         Blocks (This, Data, Slot, Storage, Block, Outcome);
         Check
           (Outcome = Success
            and then Block_Type.Valid (Block)
            and then Block_Type.A (Block) = 16#81#
            and then Block_Type.B (Block) = 16#40#,
            "blocks[0] is rotated back");
         Next (This, Data, Place, Slot);
         Blocks (This, Data, Slot, Storage, Block, Outcome);
         Check
           (Outcome = Success
            and then Block_Type.Valid (Block)
            and then Block_Type.A (Block) = 16#01#
            and then Block_Type.B (Block) = 16#02#,
            "blocks[1]");
         Write (This, Data, Out_W, W);
         Check
           (Kaitai.Writers.OK (W) and then Size (Kaitai.Writers.Written (W)) = 15 and then Out_W = Data,
            "written as the raw bytes");
      end if;

      --  A count of 2**31 - 1 and no data for it: the first element fails, and the loop ends there
      S := Open (Huge);
      Parse (This, Huge, S);
      Check (not Valid (This) and then Status (S) = End_Of_Stream, "2**31 - 1 elements in five bytes");
   end Run;

end Repeat_Process_Tests;
