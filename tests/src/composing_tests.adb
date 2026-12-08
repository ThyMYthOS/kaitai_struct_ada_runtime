with Kaitai.Composing; use Kaitai.Composing;
with Kaitai.Strings;
with Kaitai.Types;     use Kaitai.Types;
with Reverse_Vectors;
with Test_Support;     use Test_Support;

package body Composing_Tests is

   --  Short name for the type of lengths and positions
   subtype Count is Kaitai.Types.Length;

   --  The decimal forms that Python's str gives for these values, which `.to_s` of the expression language gives too
   type Case_Entry is record
      Value : S64;
      Image : String (1 .. 20);
      Size  : Count;
   end record;

   Cases : constant array (1 .. 18) of Case_Entry :=
     ((0, "0                   ", 1),
      (1, "1                   ", 1),
      (-1, "-1                  ", 2),
      (9, "9                   ", 1),
      (10, "10                  ", 2),
      (-9, "-9                  ", 2),
      (-10, "-10                 ", 3),
      (99, "99                  ", 2),
      (100, "100                 ", 3),
      (12_345_678, "12345678            ", 8),
      (2**31 - 1, "2147483647          ", 10),
      (2**31, "2147483648          ", 10),
      (-(2**31), "-2147483648         ", 11),
      (10**18, "1000000000000000000 ", 19),
      (10**18 - 1, "999999999999999999  ", 18),
      (S64'Last, "9223372036854775807 ", 19),
      (S64'First + 1, "-9223372036854775807", 20),
      (S64'First, "-9223372036854775808", 20));

   --  Size of the arrays that the tests write to
   Storage_Size : constant := 40;

   --  True if Work (Work'First .. Last) are the characters of Literal
   function Is_Literal (Work : Bytes; Last : Count; Literal : String) return Boolean
   is (Kaitai.Strings.Equal_Literal (Work, (First => Work'First, Last => Last), Literal))
   with Pre => Last in Work'First - 1 .. Work'Last;

   --  True if Append_Integer writes what Kaitai.Strings.Put_Integer, an independent implementation, writes, and
   --  Decimal_Size and To_Integer agree with it
   function Agrees (Value : S64) return Boolean is
      Mine   : Bytes (1 .. Storage_Size) := (others => 0);
      Theirs : Bytes (1 .. 20) := (others => 0);
      Last   : Count := 0;
      Other  : Count;
      OK     : Boolean := True;
   begin
      Append_Integer (Mine, Last, Value, OK);
      Kaitai.Strings.Put_Integer (Value, Theirs, Other);
      return
        OK
        and then Last = Other
        and then Last <= Storage_Size
        and then Mine (1 .. Last) = Theirs (1 .. Other)
        and then Last = Decimal_Size (Value)
        and then Kaitai.Strings.To_Integer_OK (Mine, (First => 1, Last => Last), 10)
        and then Kaitai.Strings.To_Integer (Mine, (First => 1, Last => Last), 10) = Value;
   end Agrees;

   --  The value of a hexadecimal digit
   function Hex_Value (C : Character) return Byte
   is (if C in '0' .. '9'
       then Byte (Character'Pos (C) - Character'Pos ('0'))
       elsif C in 'A' .. 'F'
       then Byte (Character'Pos (C) - Character'Pos ('A') + 10)
       else 0);

   --  Write the bytes that Text names in hexadecimal, two digits for each, to Work (1 .. Last)
   procedure Decode_Hex (Text : String; Work : out Bytes; Last : out Count)
   with Pre => Work'First = 1 and then Text'Length mod 2 = 0 and then Text'Length / 2 <= Work'Length
   is
      Position : Integer := Text'First;
   begin
      Work := (others => 0);
      Last := 0;
      while Position < Text'Last loop
         pragma Loop_Variant (Increases => Position);
         pragma Loop_Invariant (Last <= Work'Last);
         pragma Loop_Invariant (Last = Count ((Position - Text'First) / 2));
         pragma Loop_Invariant ((Position - Text'First) mod 2 = 0);
         pragma Loop_Invariant (Position in Text'First .. Text'Last);
         Last := Last + 1;
         Work (Last) := Hex_Value (Text (Position)) * 16 + Hex_Value (Text (Position + 1));
         Position := Position + 2;
      end loop;
   end Decode_Hex;

   --  The reverse of Input (Input'First + 1 .. Input'Last - 1) in units, written plainly: a unit is a byte that is
   --  no continuation byte and the continuation bytes behind it, or the continuation bytes at the start; the units are
   --  written in the opposite order
   procedure Model (Input : Bytes; First, Last : Count; Output : in out Bytes) is
      Write_At : Count := First;
      Finish   : Count := Last;
      Start    : Count;
   begin
      while Finish >= First and then Write_At <= Output'Last loop
         Start := Finish;
         while Start > First and then Input (Start) in 16#80# .. 16#BF# loop
            Start := Start - 1;
         end loop;
         for From in Start .. Finish loop
            exit when Write_At > Output'Last;
            Output (Write_At) := Input (From);
            Write_At := Write_At + 1;
         end loop;
         exit when Start = First;
         Finish := Start - 1;
      end loop;
   end Model;

   procedure Run is
   begin
      Group ("Composing.Decimal_Size and Append_Integer");
      for E of Cases loop
         declare
            Last : Count := 0;
            OK   : Boolean := True;
            Work : Bytes (1 .. Storage_Size) := (others => 7);
            Text : constant String := E.Image (1 .. Integer (E.Size));
         begin
            Check (Decimal_Size (E.Value) = E.Size, "Decimal_Size of " & Text);
            Append_Integer (Work, Last, E.Value, OK);
            Check (OK and then Last = E.Size and then Is_Literal (Work, Last, Text), "Append_Integer " & Text);
            Check (Work (Last + 1) = 7, "nothing written after " & Text);
         end;
      end loop;

      declare
         Failed : Boolean := False;
         Power  : S64 := 1;
      begin
         for Step in 0 .. 62 loop
            for Delta_Value in S64 range -1 .. 1 loop
               if not Agrees (Power + Delta_Value) or else not Agrees (-(Power + Delta_Value)) then
                  Failed := True;
               end if;
            end loop;
            if Step < 62 then
               Power := Power * 2;
            end if;
         end loop;
         Check (not Failed, "Append_Integer agrees with Put_Integer and To_Integer around the powers of two");
      end;
      declare
         Failed : Boolean := False;
         Power  : S64 := 1;
      begin
         for Step in 0 .. 18 loop
            for Delta_Value in S64 range -1 .. 1 loop
               if not Agrees (Power + Delta_Value) or else not Agrees (-(Power + Delta_Value)) then
                  Failed := True;
               end if;
            end loop;
            if Step < 18 then
               Power := Power * 10;
            end if;
         end loop;
         Check (Agrees (S64'First) and then Agrees (S64'Last), "the ends of S64");
         Check (not Failed, "Append_Integer agrees with Put_Integer and To_Integer around the powers of ten");
      end;

      Group ("Composing.Append_Integer, capacity");
      declare
         Last : Count := 0;
         OK   : Boolean := True;
         Work : Bytes (1 .. 3) := (others => 7);
      begin
         Append_Integer (Work, Last, -12, OK);
         Check (OK and then Last = 3 and then Is_Literal (Work, Last, "-12"), "exactly fits");
         Append_Integer (Work, Last, 1, OK);
         Check
           (not OK and then Last = 3 and then Is_Literal (Work, Last, "-12"), "one more does not fit, nothing changes");
      end;
      declare
         Last : Count := 0;
         OK   : Boolean := True;
         Work : Bytes (1 .. 3) := (others => 7);
      begin
         Append_Integer (Work, Last, -123, OK);
         Check (not OK and then Last = 0 and then Work = (7, 7, 7), "one byte too few: nothing is written");
      end;
      declare
         Last : Count := 4;
         OK   : Boolean := True;
         Work : Bytes (5 .. 4) := (5 .. 4 => 0);
      begin
         Append_Integer (Work, Last, 0, OK);
         Check (not OK and then Last = 4, "empty array");
      end;
      declare
         Last : Count := 4;
         OK   : Boolean := True;
         Work : Bytes (5 .. 1) := (5 .. 1 => 0);
      begin
         Check
           (Is_Cursor (Work, Last) and then Room (Work, Last) = 0, "an empty array that ends below its first index");
         Append_Literal (Work, Last, "", OK);
         Check (OK and then Last = 4, "nothing appended to it");
         Append_Integer (Work, Last, 7, OK);
         Check (not OK and then Last = 4, "one byte does not fit into it");
      end;

      Group ("Composing.Append_Bytes, Append_Slice, Append_Copy, Append_Literal");
      declare
         Input : constant Bytes (11 .. 20) := (1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
         Last  : Count := 0;
         OK    : Boolean := True;
         Work  : Bytes (1 .. 12) := (others => 99);
      begin
         Append_Bytes (Work, Last, (65, 66), OK);
         Check (OK and then Last = 2 and then Work (1 .. 3) = (65, 66, 99), "bytes");
         Append_Slice (Work, Last, Input, (First => 13, Last => 15), OK);
         Check
           (OK and then Last = 5 and then Work (1 .. 6) = (65, 66, 3, 4, 5, 99), "slice of a buffer with other bounds");
         Append_Slice (Work, Last, Input, (First => 14, Last => 13), OK);
         Check (OK and then Last = 5, "empty slice");
         Append_Bytes (Work, Last, (1 .. 0 => 0), OK);
         Check (OK and then Last = 5, "no bytes");
         Append_Copy (Work, Last, (First => 2, Last => 4), OK);
         Check (OK and then Last = 8 and then Work (1 .. 9) = (65, 66, 3, 4, 5, 66, 3, 4, 99), "copy of earlier bytes");
         Append_Copy (Work, Last, (First => 1, Last => 0), OK);
         Check (OK and then Last = 8, "empty copy");
         Append_Literal (Work, Last, "xy", OK);
         Check (OK and then Last = 10 and then Work (9 .. 11) = (120, 121, 99), "literal");
         Append_Literal (Work, Last, "", OK);
         Check (OK and then Last = 10, "empty literal");
         Append_Literal (Work, Last, "abc", OK);
         Check
           (not OK and then Last = 10 and then Work (11 .. 12) = (99, 99), "literal that does not fit changes nothing");
         Append_Bytes (Work, Last, (1 => 1), OK);
         Check
           (not OK and then Last = 10 and then Work (11) = 99, "sticky: a later append that would fit does nothing");
         Append_Integer (Work, Last, 5, OK);
         Check (not OK and then Last = 10 and then Work (11) = 99, "sticky for an integer");
         Append_Copy (Work, Last, (First => 1, Last => 1), OK);
         Check (not OK and then Last = 10 and then Work (11) = 99, "sticky for a copy");
      end;

      Group ("Composing.Append_Xor_One, Append_Xor_Many, Append_Rotated");
      declare
         Input : constant Bytes (11 .. 20) := (1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
         Last  : Count := 0;
         OK    : Boolean := True;
         Work  : Bytes (1 .. 12) := (others => 99);
      begin
         Append_Xor_One (Work, Last, Input, (First => 13, Last => 15), 15, OK);
         Check (OK and then Last = 3 and then Work (1 .. 4) = (12, 11, 10, 99), "xor with one byte");
         Append_Xor_Many (Work, Last, Input, (First => 13, Last => 16), (1, 2), OK);
         Check
           (OK and then Last = 7 and then Work (4 .. 8) = (2, 6, 4, 4, 99),
            "xor with bytes that are used again from their start");
         Append_Rotated (Work, Last, Input, (First => 11, Last => 11), 1, OK);
         Append_Rotated (Work, Last, Input, (First => 11, Last => 11), 9, OK);
         Append_Rotated (Work, Last, Input, (First => 11, Last => 11), -1, OK);
         Check
           (OK and then Last = 10 and then Work (8 .. 11) = (2, 2, 128, 99),
            "rotate to the left by an amount modulo 8, also for an amount that is above 7 or negative");
         Append_Xor_One (Work, Last, Input, (First => 14, Last => 13), 255, OK);
         Append_Xor_Many (Work, Last, Input, (First => 14, Last => 13), (1 => 1), OK);
         Append_Rotated (Work, Last, Input, (First => 14, Last => 13), 3, OK);
         Check (OK and then Last = 10 and then Work (11) = 99, "an empty slice appends nothing");
         Append_Xor_One (Work, Last, Input, (First => 11, Last => 13), 1, OK);
         Check (not OK and then Last = 10 and then Work (11 .. 12) = (99, 99), "what does not fit changes nothing");
         Append_Xor_Many (Work, Last, Input, (First => 11, Last => 11), (1 => 1), OK);
         Append_Rotated (Work, Last, Input, (First => 11, Last => 11), 1, OK);
         Check
           (not OK and then Last = 10 and then Work (11) = 99, "sticky: a later append that would fit does nothing");
      end;

      Group ("Composing.Append_Byte");
      declare
         Last : Count := 3;
         OK   : Boolean := True;
         Work : Bytes (4 .. 5) := (others => 99);
      begin
         Append_Byte (Work, Last, 200, OK);
         Check (OK and then Last = 4 and then Work = (200, 99), "one byte, from Work'First");
         Append_Byte (Work, Last, 0, OK);
         Check (OK and then Last = 5 and then Work = (200, 0), "a second byte, which fills Work");
         Append_Byte (Work, Last, 7, OK);
         Check (not OK and then Last = 5 and then Work = (200, 0), "no room: nothing changes");
         OK := True;
         Last := 0;
         Append_Byte (Work (1 .. 0), Last, 7, OK);
         Check (not OK and then Last = 0, "an empty array has no room");
      end;
      declare
         Last : Count := 0;
         OK   : Boolean := True;
         Work : Bytes (1 .. 4) := (others => 0);
      begin
         Append_Literal (Work, Last, "abcd", OK);
         Check (OK and then Last = 4, "fills the array");
         Append_Slice (Work, Last, (1 .. 0 => 0), (First => 1, Last => 0), OK);
         Check (OK and then Last = 4, "an empty append to a full array succeeds");
         Append_Copy (Work, Last, (First => 5, Last => 4), OK);
         Check (OK and then Last = 4, "an empty copy to a full array succeeds");
      end;

      Group ("Composing, a made value");
      declare
         --  "v" + version.to_s + "-" + tag, as a description would make it
         Tag  : constant Bytes (101 .. 103) := (65, 67, 75);
         Last : Count := 0;
         OK   : Boolean := True;
         Work : Bytes (1 .. 8) := (others => 0);
      begin
         Append_Literal (Work, Last, "v", OK);
         Append_Integer (Work, Last, 12, OK);
         Append_Literal (Work, Last, "-", OK);
         Append_Slice (Work, Last, Tag, (First => 101, Last => 103), OK);
         Check (OK and then Is_Literal (Work, Last, "v12-ACK"), "one flat list of appends, one test");
         Reverse_Characters (Work, (First => 1, Last => Last));
         Check (Is_Literal (Work, Last, "KCA-21v"), "reversed in place");
      end;
      declare
         Tag  : constant Bytes (101 .. 103) := (65, 67, 75);
         Last : Count := 0;
         OK   : Boolean := True;
         Work : Bytes (1 .. 6) := (others => 0);
      begin
         Append_Literal (Work, Last, "v", OK);
         Append_Integer (Work, Last, 12, OK);
         Append_Literal (Work, Last, "-", OK);
         Append_Slice (Work, Last, Tag, (First => 101, Last => 103), OK);
         Check (not OK and then Last = 4, "one failure in the middle, the pieces before it stay");
      end;

      Group ("Composing.Reverse_Bytes");
      declare
         Work : Bytes (3 .. 12) := (65, 66, 67, 68, 69, 70, 71, 72, 73, 74);
      begin
         Reverse_Bytes (Work, (First => 5, Last => 9));
         Check (Work = (65, 66, 71, 70, 69, 68, 67, 72, 73, 74), "five bytes in the middle, the rest unchanged");
         Reverse_Bytes (Work, (First => 5, Last => 9));
         Check (Work = (65, 66, 67, 68, 69, 70, 71, 72, 73, 74), "twice is the identity");
         Reverse_Bytes (Work, (First => 6, Last => 5));
         Reverse_Bytes (Work, (First => 6, Last => 6));
         Check (Work = (65, 66, 67, 68, 69, 70, 71, 72, 73, 74), "empty and one byte");
         Reverse_Bytes (Work, (First => 3, Last => 12));
         Check (Work = (74, 73, 72, 71, 70, 69, 68, 67, 66, 65), "all of it");
         Work := (16#C3#, 16#BC#, 16#61#, 16#E9#, 16#F6#, 0, 0, 0, 0, 0);
         Reverse_Bytes (Work, (First => 3, Last => 7));
         Check
           (Work (3 .. 7) = (16#F6#, 16#E9#, 16#61#, 16#BC#, 16#C3#),
            "bytes above 127 are single characters, not parts of one");
      end;

      Group ("Composing.Reverse_Characters");
      declare
         Work : Bytes (1 .. 10) := (65, 66, 67, 68, 69, 70, 71, 72, 73, 74);
      begin
         Reverse_Characters (Work, (First => 3, Last => 7));
         Check (Work = (65, 66, 71, 70, 69, 68, 67, 72, 73, 74), "ASCII in the middle, the rest unchanged");
         Reverse_Characters (Work, (First => 5, Last => 4));
         Check (Work = (65, 66, 71, 70, 69, 68, 67, 72, 73, 74), "empty item");
         Reverse_Characters (Work, (First => 5, Last => 5));
         Check (Work = (65, 66, 71, 70, 69, 68, 67, 72, 73, 74), "one byte");
      end;
      declare
         Work : Bytes (1 .. 9) := (16#C3#, 16#BC#, 16#61#, 16#E6#, 16#97#, 16#A5#, 16#F0#, 16#9F#, 16#98#);
      begin
         Reverse_Characters (Work, (First => 1, Last => 6));
         Check
           (Work = (16#E6#, 16#97#, 16#A5#, 16#61#, 16#C3#, 16#BC#, 16#F0#, 16#9F#, 16#98#),
            "characters of two and three bytes keep their bytes in order, the rest unchanged");
      end;
      declare
         Table   : String renames Reverse_Vectors.Table;
         Failed  : Natural := 0;
         Seen    : Natural := 0;
         Current : Positive := Table'First;
      begin
         while Current <= Table'Last loop
            declare
               Colon : Positive := Current;
               Semi  : Positive;
            begin
               while Table (Colon) /= ':' loop
                  Colon := Colon + 1;
               end loop;
               Semi := Colon;
               while Table (Semi) /= ';' loop
                  Semi := Semi + 1;
               end loop;
               declare
                  Input     : constant String := Table (Current .. Colon - 1);
                  Expected  : constant String := Table (Colon + 1 .. Semi - 1);
                  Work      : Bytes (1 .. 64);
                  Last      : Count;
                  Want      : Bytes (1 .. 64);
                  Want_Last : Count;
               begin
                  Decode_Hex (Input, Work, Last);
                  Decode_Hex (Expected, Want, Want_Last);
                  Reverse_Characters (Work, (First => 1, Last => Last));
                  if Last /= Want_Last or else Work /= Want then
                     Failed := Failed + 1;
                  end if;
                  Seen := Seen + 1;
               end;
               Current := Semi + 1;
            end;
         end loop;
         Check (Seen = Reverse_Vectors.Count, "all vectors are read");
         Check (Failed = 0, "the reverse of 310 strings in UTF-8 is that of Python");
      end;
      declare
         --  Not well formed UTF-8: every string of up to five bytes from a byte of ASCII, two continuation bytes and
         --  the lead bytes of two, three and four bytes, with a byte of 0 around it
         Alphabet : constant Bytes (1 .. 6) := (16#41#, 16#80#, 16#BF#, 16#C3#, 16#E2#, 16#F0#);
         Failed   : Natural := 0;
         Tested   : Natural := 0;
         Total    : Natural := 1;
      begin
         for Size in 0 .. 5 loop
            for Number in 0 .. Total - 1 loop
               declare
                  Input  : Bytes (1 .. 8) := (others => 0);
                  Output : Bytes (1 .. 8);
                  Wanted : Bytes (1 .. 8);
                  Rest   : Natural := Number;
               begin
                  for K in 1 .. Size loop
                     Input (Count (K) + 1) := Alphabet (Count (Rest mod 6) + 1);
                     Rest := Rest / 6;
                  end loop;
                  Output := Input;
                  Wanted := Input;
                  Reverse_Characters (Output, (First => 2, Last => Count (Size) + 1));
                  Model (Input, 2, Count (Size) + 1, Wanted);
                  Tested := Tested + 1;
                  if Output /= Wanted then
                     Failed := Failed + 1;
                  end if;
               end;
            end loop;
            Total := Total * 6;
         end loop;
         Check (Tested = 1 + 6 + 36 + 216 + 1296 + 7776, "all strings are tested");
         Check (Failed = 0, "malformed UTF-8 is reversed in units and no byte is lost");
      end;
   end Run;

end Composing_Tests;
