with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Kaitai.Writers;
with Build_Model;
with Test_Support;

package body Build_Model_Tests is

   package B renames Build_Model.Builder;
   package Item_B renames Build_Model.Item_Type.Builder;
   package Body_B renames Build_Model.Body_T_Type.Builder;

   --  The names of the items and the label, one after the other
   Names : constant Bytes (1 .. 9) := (16#61#, 16#62#, 16#63#, 16#7A#, 16#41#, 16#42#, 16#43#, 16#44#, 16#20#);

   --  magic, version 2, kind 2 (packed), two items ("abc" 0x0102 and "z" 5), flags 1, extra 0x1234, a body of 5 bytes
   --  (a = 0x0A0B, b = 7, the rest zero), label "ABCD", trailer 9
   Expected : constant Bytes (1 .. 29) :=
     (16#42#,
      16#4D#,
      2,
      2,
      2,
      3,
      16#61#,
      16#62#,
      16#63#,
      16#02#,
      16#01#,
      1,
      16#7A#,
      5,
      0,
      1,
      16#34#,
      16#12#,
      5,
      16#0B#,
      16#0A#,
      7,
      0,
      0,
      16#41#,
      16#42#,
      16#43#,
      16#44#,
      9);

   --  the same with no item and no extra number, and a body that fills its size
   Short : constant Bytes (1 .. 15) :=
     (16#42#, 16#4D#, 1, 1, 0, 0, 3, 16#0B#, 16#0A#, 7, 16#41#, 16#42#, 16#43#, 16#44#, 9);

   Target : Bytes (1 .. 40) := (others => 0);

   --  Builds the value of Expected, or, with Full False, the one of Short
   procedure Build (W : in out Kaitai.Writers.Writer; Full : Boolean) is
      Bd    : B.T;
      Item  : Item_B.T;
      Bdy   : Body_B.T;
      Sub   : Kaitai.Writers.Writer;
      Count : constant U8 := (if Full then 2 else 0);
   begin
      B.Start (Bd, W);
      B.Put_Magic (Bd, Target, W);
      B.Put_Version (Bd, Target, W, (if Full then 2 else 1));
      B.Put_Kind (Bd, Target, W, (if Full then Build_Model.Kind_Packed else Build_Model.Kind_Plain));
      B.Put_Num_Items (Bd, Target, W, Count);
      if Full then
         B.Begin_Items (Bd, W, Item);
         Item_B.Put_Len (Item, Target, W, 3);
         Item_B.Put_Name (Item, Target, W, Names, (First => 1, Last => 3));
         Item_B.Put_Value (Item, Target, W, 16#0102#);
         B.End_Items (Bd, Item);
         B.Begin_Items (Bd, W, Item);
         Item_B.Put_Len (Item, Target, W, 1);
         Item_B.Put_Name (Item, Target, W, Names, (First => 4, Last => 4));
         Item_B.Put_Value (Item, Target, W, 5);
         B.End_Items (Bd, Item);
      end if;
      B.Put_Flags (Bd, Target, W, (if Full then 1 else 0));
      if Full then
         B.Put_Extra (Bd, Target, W, 16#1234#);
      end if;
      B.Put_Len_Body (Bd, Target, W, (if Full then 5 else 3));
      B.Begin_Body (Bd, Target, W, Sub, Bdy);
      Body_B.Put_A (Bdy, Target, Sub, 16#0A0B#);
      Body_B.Put_B (Bdy, Target, Sub, 7);
      B.End_Body (Bd, W, Sub, Bdy);
      B.Put_Label (Bd, Target, W, Names, (First => 5, Last => 8));
      B.Put_Trailer (Bd, Target, W, 9);
   end Build;

   procedure Run is
      W : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target);
      R : Build_Model.T;
   begin
      Test_Support.Group ("Build_Model builders");

      Build (W, Full => True);
      Test_Support.Check (Kaitai.Writers.OK (W), "the full value is built");
      Test_Support.Check (Size (Kaitai.Writers.Written (W)) = 29, "the full value has 29 bytes");
      Test_Support.Check (Target (1 .. 29) = Expected, "the bytes are those of the description");

      declare
         S : Stream := Open (Target (1 .. 29));
      begin
         Build_Model.Parse (R, Target (1 .. 29), S);
         Test_Support.Check (Build_Model.Valid (R), "the built bytes are parsed");
         Test_Support.Check (Build_Model.Check (R), "the parsed value can be written again");
         Test_Support.Check
           (Build_Model.Num_Items (R) = 2 and then Build_Model.Extra (R) = 16#1234#, "the fields read back");
      end;

      Target := (others => 0);
      W := Kaitai.Writers.Open (Target);
      Build (W, Full => False);
      Test_Support.Check (Kaitai.Writers.OK (W), "the short value is built");
      Test_Support.Check
        (Target (1 .. 15) = Short, "no item and no extra number: the bytes are those of the description");

      declare
         S : Stream := Open (Target (1 .. 15));
      begin
         Build_Model.Parse (R, Target (1 .. 15), S);
         Test_Support.Check (Build_Model.Valid (R) and then Build_Model.Num_Items (R) = 0, "the short value is parsed");
      end;
   end Run;

end Build_Model_Tests;
