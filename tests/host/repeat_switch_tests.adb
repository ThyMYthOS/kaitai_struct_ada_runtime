with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Kaitai.Writers;
with Repeat_Switch;
with Test_Support;   use Test_Support;

package body Repeat_Switch_Tests is

   procedure Run is
      use Repeat_Switch;
      --  Two items, of the kinds 1 (small) and 2 (big), then mode 1 and two extras of the type small
      Data     : constant Bytes (1 .. 23) :=
        (16#02#,
         16#00#,
         16#00#,
         16#00#,
         16#01#,
         16#02#,
         16#11#,
         16#22#,
         16#33#,
         16#44#,
         16#55#,
         16#66#,
         16#01#,
         16#02#,
         16#00#,
         16#00#,
         16#00#,
         16#71#,
         16#72#,
         16#73#,
         16#81#,
         16#82#,
         16#83#);
      --  The same with the kinds 1 and 9: the second item is bytes, as no case names 9, and the mode is 5, so the
      --  extras are of the type nothing and read none of the six last bytes
      Other    : constant Bytes (1 .. 23) :=
        (16#02#,
         16#00#,
         16#00#,
         16#00#,
         16#01#,
         16#09#,
         16#11#,
         16#22#,
         16#33#,
         16#44#,
         16#55#,
         16#66#,
         16#05#,
         16#02#,
         16#00#,
         16#00#,
         16#00#,
         16#71#,
         16#72#,
         16#73#,
         16#81#,
         16#82#,
         16#83#);
      --  The second extra ends inside the element
      Short    : constant Bytes (1 .. 21) := Data (1 .. 21);
      --  A count of 2**31 - 1 items and nothing after it
      Huge     : constant Bytes (1 .. 4) := (16#FF#, 16#FF#, 16#FF#, 16#7F#);
      --  No item, mode 5 and 2**31 - 1 extras, which are all of the type nothing: they read nothing, so the loop of
      --  Parse ends with the first
      Nothing  : constant Bytes (1 .. 9) := (16#00#, 16#00#, 16#00#, 16#00#, 16#05#, 16#FF#, 16#FF#, 16#FF#, 16#7F#);
      --  The same with mode 1: every extra is three bytes and there are none
      Missing  : constant Bytes (1 .. 9) := (16#00#, 16#00#, 16#00#, 16#00#, 16#01#, 16#FF#, 16#FF#, 16#FF#, 16#7F#);
      S        : Stream := Open (Data);
      This     : Repeat_Switch.T;
      Item     : Items_Element;
      Extra    : Extras_Element;
      Position : Items_Cursor;
      Where    : Extras_Cursor;
      Target   : Bytes (1 .. 23) := (others => 16#EE#);
      W        : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target);
   begin
      Group ("examples repeat_switch");
      Parse (This, Data, S);
      Check (Valid (This) and then Is_EOF (S), "parses all 23 bytes");
      if Valid (This) and then Belongs_To (This, Data) then
         Check (Items_Count (This) = 2 and then Extras_Count (This) = 2, "counts");
         Position := Items_First (This);
         Next (This, Data, Position, Item);
         Check (Valid (Item) and then Items_Case (Item) = Items_Is_Small, "items[0] is small");
         if Items_Case (Item) = Items_Is_Small then
            Check
              (Small_Type.A (Items_As_Small (Item)) = 16#11# and then Small_Type.B (Items_As_Small (Item)) = 16#3322#,
               "items[0] holds 11 and 3322");
         end if;
         Next (This, Data, Position, Item);
         Check (Valid (Item) and then Items_Case (Item) = Items_Is_Big, "items[1] is big");
         if Items_Case (Item) = Items_Is_Big then
            Check
              (Big_Type.V (Items_As_Big (Item)) = 16#5544# and then Size (Big_Type.Rest (Items_As_Big (Item))) = 1,
               "items[1] holds 5544 and one byte");
         end if;
         Check (not Has_Element (Position), "no third item");
         Get_Items (This, Data, 1, Item);
         Check (Valid (Item) and then Items_Case (Item) = Items_Is_Big, "Get_Items (1) is the second");
         Where := Extras_First (This);
         Next (This, Data, Where, Extra);
         Check (Valid (Extra) and then Extras_Case (Extra) = Extras_Is_Small, "extras[0] is small");
         Get_Extras (This, Data, 1, Extra);
         Check
           (Valid (Extra)
            and then Extras_Case (Extra) = Extras_Is_Small
            and then Small_Type.B (Extras_As_Small (Extra)) = 16#8382#,
            "extras[1] holds 8382");
         Write (This, Data, Target, W);
         Check
           (Kaitai.Writers.OK (W) and then Size (Kaitai.Writers.Written (W)) = 23 and then Target = Data, "written");
      end if;

      --  A code that no case names is bytes; with the mode 5 the extras are nothing, and the six bytes stay unread
      S := Open (Other);
      Parse (This, Other, S);
      Check (Valid (This) and then Remaining (S) = 6, "parses 17 bytes");
      if Valid (This) and then Belongs_To (This, Other) then
         Get_Items (This, Other, 1, Item);
         Check
           (Valid (Item) and then Items_Case (Item) = Items_Is_Bytes and then Size (Items_As_Bytes (Item)) = 3,
            "items[1] is bytes");
         Get_Extras (This, Other, 1, Extra);
         Check (Valid (Extra) and then Extras_Case (Extra) = Extras_Is_Nothing, "extras[1] is nothing");
      end if;

      S := Open (Short);
      Parse (This, Short, S);
      Check (not Valid (This) and then Status (S) = End_Of_Stream, "the second extra ends inside the element");

      --  A huge count and no data for it
      S := Open (Huge);
      Parse (This, Huge, S);
      Check (not Valid (This) and then Status (S) = End_Of_Stream, "2**31 - 1 items in four bytes");
      S := Open (Missing);
      Parse (This, Missing, S);
      Check (not Valid (This) and then Status (S) = End_Of_Stream, "2**31 - 1 extras of three bytes in nine bytes");

      --  Elements that read nothing: the loop ends with the first, and so do Get_Extras and Parse
      S := Open (Nothing);
      Parse (This, Nothing, S);
      Check
        (Valid (This) and then Is_EOF (S) and then Extras_Count (This) = 16#7FFF_FFFF#,
         "2**31 - 1 elements that read nothing, in nine bytes");
      if Valid (This) then
         Get_Extras (This, Nothing, 16#7FFF_FFFE#, Extra);
         Check (Valid (Extra) and then Extras_Case (Extra) = Extras_Is_Nothing, "the last of them is found at once");
      end if;
   end Run;

end Repeat_Switch_Tests;
