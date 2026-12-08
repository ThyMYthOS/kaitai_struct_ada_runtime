with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Substring_Values;
with Test_Support;   use Test_Support;

package body Substring_Values_Tests is

   --  The bytes of a string, for the comparison with what an accessor wrote
   function Chars (Item : String) return Bytes is
      Result : Bytes (1 .. Length (Item'Length));
   begin
      for I in Result'Range loop
         Result (I) := Byte (Character'Pos (Item (Item'First + Integer (I - 1))));
      end loop;
      return Result;
   end Chars;

   --  "A", n with tilde (2 bytes), "b", the euro sign (3 bytes), "c", a character of 4 bytes, "d", "x": 8 characters in
   --  14 bytes
   Title : constant Bytes :=
     (65, 16#C3#, 16#B1#, 98, 16#E2#, 16#82#, 16#AC#, 99, 16#F0#, 16#9F#, 16#98#, 16#80#, 100, 120);

   function Input (First, Last : Byte) return Bytes is
   begin
      --  code = "LOG45602": kind "LO", number 456, body of 2 bytes
      return Chars ("LOG45602") & Title & (First, Last) & (7, 8);
   end Input;

   procedure Run_First is
      Data    : constant Bytes := Input (1, 4);
      S       : Stream := Open (Data);
      This    : Substring_Values.T;
      Work    : Bytes (5 .. 40) := (others => 0);
      Last    : Length;
      Outcome : Status_Kind;
   begin
      Substring_Values.Parse (This, Data, S);
      Check (Substring_Values.Valid (This), "parses: the size of body is a substring of code, to_i");
      if not Substring_Values.Valid (This) then
         return;
      end if;
      Check (Size (Substring_Values.Body_Field (This)) = 2, "the size of body is 2");

      Check (Substring_Values.Kind (This, Data) = (First => 1, Last => 2), "ASCII: the first two bytes, no copy");
      Check (Substring_Values.Is_Log (This, Data), "a part of a string compared with a literal");
      Check (Substring_Values.Has_Number (This, Data) and then Substring_Values.Number (This, Data) = 456, "to_i");

      declare
         Part : constant Slice := Substring_Values.Between (This, Data);
      begin
         Check
           (Part = (First => 10, Last => 15) and then Data (Part.First .. Part.Last) = Title (2 .. 7),
            "UTF-8: characters 1 .. 3 are 2 + 1 + 3 bytes, a part of the input");
      end;
      Check (Substring_Values.Between_Length (This, Data) = 3, "the length counts characters");
      Check (Substring_Values.Initial (This, Data) = (First => 9, Last => 9), "the first character");
      Check
        (Substring_Values.Ending (This, Data) = (First => 21, Last => 22),
         "a negative start counts from the end, a bound beyond the end is the end");

      Substring_Values.Short_Code (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Last = 9 and then Work (5 .. Last) = Chars ("LO>LO"),
         "a part of a made value, made into the Storage");
      Check (Substring_Values.Short_Code (This, Data).Size = 5, "the function returns a Text");

      Substring_Values.Headline (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Work (5 .. Last) = Chars ("[A] 456"),
         "parts of a field and of a literal inside a made value");
      Check (Substring_Values.Headline (This, Data).Size = 7, "the Text of the made value");

      Substring_Values.Heading (This, Data, Work, Last, Outcome);
      Check (Outcome = Success and then Work (5 .. Last) = Chars ("none"), "the other branch of a conditional");

      Substring_Values.Short_Code (This, Data, Work (5 .. 8), Last, Outcome);
      Check (Outcome = Capacity_Exceeded, "a Storage that is too small is reported");
      Substring_Values.Headline (This, Data, Work (5 .. 10), Last, Outcome);
      Check (Outcome = Capacity_Exceeded, "a Storage that is one byte too small is reported");
   end Run_First;

   procedure Run_Second is
      --  first = 5, last = 9: the 4-byte character, "d", "x", then the end
      Data    : constant Bytes := Input (5, 9);
      S       : Stream := Open (Data);
      This    : Substring_Values.T;
      Work    : Bytes (1 .. 40) := (others => 0);
      Last    : Length;
      Outcome : Status_Kind;
   begin
      Substring_Values.Parse (This, Data, S);
      Check (Substring_Values.Valid (This), "parses, first = 5");
      if not Substring_Values.Valid (This) then
         return;
      end if;
      Check
        (Substring_Values.Between (This, Data) = (First => 17, Last => 22),
         "a bound beyond the end is the end: the character of 4 bytes, d and x");
      Check (Substring_Values.Between_Length (This, Data) = 3, "three characters");

      Substring_Values.Heading (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Work (1 .. Last) = Title (1 .. 4),
         "the first three characters (A, n with tilde, b) of a field, made into the Storage");
      Substring_Values.Headline (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Work (1 .. Last) = Chars ("[") & Title (1 .. 8) & Chars ("] 456"),
         "five characters, 8 bytes, of a field inside a made value");
   end Run_Second;

   procedure Run_Empty is
      --  first = 6, last = 2: the end is before the start
      Data : constant Bytes := Input (6, 2);
      S    : Stream := Open (Data);
      This : Substring_Values.T;
   begin
      Substring_Values.Parse (This, Data, S);
      Check (Substring_Values.Valid (This), "parses, first > last");
      if not Substring_Values.Valid (This) then
         return;
      end if;
      Check (Size (Substring_Values.Between (This, Data)) = 0, "the end before the start: empty, as in Python");
      Check (Substring_Values.Between_Length (This, Data) = 0, "its length is 0");
   end Run_Empty;

   procedure Run is
   begin
      Group ("examples substring_values");
      Run_First;
      Run_Second;
      Run_Empty;
   end Run;

end Substring_Values_Tests;
