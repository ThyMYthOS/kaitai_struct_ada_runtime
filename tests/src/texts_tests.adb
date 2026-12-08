with Kaitai.Byte_Arrays; use Kaitai.Byte_Arrays;
with Kaitai.Composing;
with Kaitai.Strings;
with Kaitai.Texts;       use Kaitai.Texts;
with Kaitai.Types;       use Kaitai.Types;
with Test_Support;       use Test_Support;

package body Texts_Tests is

   --  Short name for the type of lengths and positions
   subtype Count is Kaitai.Types.Length;

   --  The result of an accessor whose capacity follows from the description, as generated code returns it: a
   --  function of a constrained subtype, which needs neither heap nor secondary stack
   subtype Version_Text is Text (24);

   --  "v" + version.to_s + "-" + Tag, the example of a made string; the version is any S64, the tag has 3 bytes at most
   function Key (Version : S64; Tag : Bytes) return Version_Text with Pre => Tag'Length <= 3 is
      Work   : Bytes (1 .. 24) := (others => 0);
      Last   : Count := 0;
      OK     : Boolean := True;
      Result : Version_Text;
   begin
      Kaitai.Composing.Append_Literal (Work, Last, "v", OK);
      Kaitai.Composing.Append_Integer (Work, Last, Version, OK);
      Kaitai.Composing.Append_Literal (Work, Last, "-", OK);
      Kaitai.Composing.Append_Bytes (Work, Last, Tag, OK);
      Assign (Result, Work (1 .. (if OK then Last else 0)));
      return Result;
   end Key;

   procedure Run is
      Abc   : constant Bytes (11 .. 13) := (65, 66, 67);
      Input : constant Bytes (5 .. 14) := (1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
   begin
      Group ("Texts.Assign, Content");
      declare
         Item : Text (8);
      begin
         Check (Item.Size = 0, "a Text starts empty");
         Assign (Item, Abc);
         Check (Item.Size = 3 and then Item.Data (1 .. 3) = (65, 66, 67), "Assign from bytes with other bounds");
         Check (Content (Item) = (First => 1, Last => 3), "Content");
         Check (Kaitai.Strings.Equal_Literal (Item.Data, Content (Item), "ABC"), "Content is a slice of Data");
         Assign (Item, Input, (First => 7, Last => 10));
         Check (Item.Size = 4 and then Item.Data (1 .. 4) = (3, 4, 5, 6), "Assign from a slice of a buffer");
         Assign (Item, Input, (First => 8, Last => 7));
         Check (Item.Size = 0 and then Is_Empty (Content (Item)), "Assign from an empty slice");
         Assign (Item, Input (5 .. 12));
         Check (Item.Size = 8 and then Item.Data = (1, 2, 3, 4, 5, 6, 7, 8), "Assign of exactly the capacity");
         Assign (Item, (1 .. 0 => 0));
         Check (Item.Size = 0, "Assign of nothing");
      end;
      declare
         Item : Text (0);
      begin
         Assign (Item, (1 .. 0 => 0));
         Check (Item.Size = 0 and then Equal_Literal (Item, ""), "capacity 0");
      end;

      Group ("Texts.Equal and =");
      declare
         Left  : Text (8);
         Right : Text (3);
         Other : Text (5);
      begin
         Assign (Left, Abc);
         Assign (Right, Abc);
         Assign (Other, Abc);
         Check (Left = Right and then Right = Left and then Left = Other, "equal with different capacities");
         --  The bytes behind Size do not count
         Left.Data (4) := 99;
         Check (Left = Right, "bytes after Size do not count");
         Left.Size := 4;
         Check (Left /= Right, "the same bytes, one more");
         Left.Size := 3;
         Left.Data (3) := 68;
         Check (Left /= Right, "one byte differs");
         Assign (Left, (1 .. 0 => 0));
         Assign (Right, (1 .. 0 => 0));
         Check (Left = Right, "both empty");
         Assign (Right, Abc);
         Check (Left /= Right, "empty against not empty");

         Check (Equal (Right, (65, 66, 67)), "Equal with bytes");
         Check (not Equal (Right, (65, 66)), "Equal with fewer bytes");
         Check (not Equal (Right, (65, 66, 67, 68)), "Equal with more bytes");
         Check (not Equal (Right, (65, 66, 68)), "Equal with a different byte");
         Check (Equal (Left, (5 .. 4 => 0)), "Equal, both empty");
         Check (Equal (Right, Input, (First => 5, Last => 7)) = False, "Equal with a slice of a buffer, different");
         Check (Equal (Right, (1, 2, 3, 65, 66, 67, 4), (First => 4, Last => 6)), "Equal with a slice of a buffer");
         Check (Equal (Left, Input, (First => 9, Last => 8)), "Equal with an empty slice");
         Check (Equal_Literal (Right, "ABC"), "Equal_Literal");
         Check (not Equal_Literal (Right, "ABD"), "Equal_Literal, different");
         Check (not Equal_Literal (Right, "AB"), "Equal_Literal, shorter");
         Check (not Equal_Literal (Right, "ABCD"), "Equal_Literal, longer");
         Check (Equal_Literal (Left, ""), "Equal_Literal, empty");
      end;

      Group ("Texts.Compare");
      declare
         Smaller : Text (8);
         Bigger  : Text (4);
      begin
         Assign (Smaller, (1, 2, 3));
         Assign (Bigger, (1, 2, 3));
         Check (Compare (Smaller, Bigger) = Same, "same");
         Assign (Bigger, (1, 2, 4));
         Check (Compare (Smaller, Bigger) = Less, "the first difference decides");
         Check (Compare (Bigger, Smaller) = Greater, "and the other way round");
         Assign (Bigger, (1, 2, 3, 0));
         Check (Compare (Smaller, Bigger) = Less, "the shorter one is less");
         Assign (Bigger, (1 .. 0 => 0));
         Check (Compare (Smaller, Bigger) = Greater and then Compare (Bigger, Bigger) = Same, "empty");
      end;

      Group ("Texts.Compare with bytes and slices");
      declare
         Item : Text (8);
         Buf  : constant Bytes (5 .. 12) := (9, 1, 2, 3, 4, 1, 2, 5);
      begin
         Assign (Item, (1, 2, 3));
         Check (Compare (Item, Bytes'(1, 2, 3)) = Same, "bytes, same");
         Check (Compare (Item, Bytes'(1, 2, 4)) = Less, "bytes, less");
         Check (Compare (Item, Bytes'(1, 2)) = Greater, "bytes, the longer is greater");
         Check (Compare (Item, Bytes'(1, 2, 3, 0)) = Less, "bytes, the shorter is less");
         Check (Compare (Item, Bytes'(1 .. 0 => 0)) = Greater, "bytes, against empty");
         Check (Compare (Item, Buf, (First => 6, Last => 8)) = Same, "slice, same");
         Check (Compare (Item, Buf, (First => 10, Last => 12)) = Less, "slice, less");
         Check (Compare (Item, Buf, (First => 5, Last => 8)) = Less, "slice, less at the first byte");
         Check (Compare (Item, Buf, (First => 9, Last => 8)) = Greater, "slice, empty");
         Assign (Item, (1 .. 0 => 0));
         Check (Compare (Item, Buf, (First => 9, Last => 8)) = Same, "both empty");
         Check (Compare (Item, Bytes'(1 .. 0 => 0)) = Same, "both empty, bytes");
      end;

      Group ("Texts.First_Byte, Last_Byte, Min_Byte, Max_Byte");
      declare
         Item : Text (8);
      begin
         Assign (Item, (7, 200, 3, 90));
         Check (First_Byte (Item) = 7 and then Last_Byte (Item) = 90, "first and last");
         Check (Min_Byte (Item) = 3 and then Max_Byte (Item) = 200, "least and largest");
         Item.Data (5) := 0;
         Item.Data (6) := 255;
         Check (Min_Byte (Item) = 3 and then Max_Byte (Item) = 200, "bytes behind Size do not count");
         Assign (Item, (1 => 42));
         Check
           (First_Byte (Item) = 42
            and then Last_Byte (Item) = 42
            and then Min_Byte (Item) = 42
            and then Max_Byte (Item) = 42,
            "one byte");
         Assign (Item, (1 .. 0 => 0));
         Check (Min_Byte (Item) = 255 and then Max_Byte (Item) = 0, "empty");
      end;

      Group ("Texts.To_Integer");
      declare
         Item : Text (8);
      begin
         Assign (Item, (49, 50, 51));
         Check (To_Integer_OK (Item, 10) and then To_Integer (Item, 10) = 123, "decimal");
         Check (To_Integer_OK (Item, 8) and then To_Integer (Item, 8) = 83, "octal");
         Check (not To_Integer_OK (Item, 2), "not binary");
         Assign (Item, (45, 55));
         Check (To_Integer_OK (Item, 10) and then To_Integer (Item, 10) = -7, "negative");
         Assign (Item, (49, 120));
         Check (not To_Integer_OK (Item, 10), "not a number");
         Assign (Item, (1 .. 0 => 0));
         Check (not To_Integer_OK (Item, 10), "empty");
      end;

      Group ("Texts, a made value returned by a function");
      declare
         Tag : constant Bytes (3 .. 5) := (65, 67, 75);
      begin
         Check (Equal_Literal (Key (1, Tag), "v1-ACK"), "version 1");
         Check (Equal_Literal (Key (-12, Tag), "v-12-ACK"), "negative version");
         Check (Key (S64'First, Tag).Size = 0, "an empty value if the pieces do not fit");
         Check
           (Equal_Literal (Key (S64'Last, (1 .. 0 => 0)), "v9223372036854775807-"), "empty tag, the longest number");
         Check (Key (1, Tag) = Key (1, Tag) and then Key (1, Tag) /= Key (2, Tag), "values compare");
      end;
   end Run;

end Texts_Tests;
