with Kaitai.Processing;

package body Kaitai.Composing
  with SPARK_Mode
is

   procedure Append_Bytes (Work : in out Bytes; Last : in out Length; Source : Bytes; OK : in out Boolean) is
   begin
      if OK then
         if Length (Source'Length) <= Room (Work, Last) then
            Work (Last + 1 .. Last + Length (Source'Length)) := Source;
            Last := Last + Length (Source'Length);
         else
            OK := False;
         end if;
      end if;
   end Append_Bytes;

   procedure Append_Byte (Work : in out Bytes; Last : in out Length; Value : Byte; OK : in out Boolean) is
   begin
      if OK then
         if Room (Work, Last) >= 1 then
            Work (Last + 1) := Value;
            Last := Last + 1;
         else
            OK := False;
         end if;
      end if;
   end Append_Byte;

   procedure Append_Slice (Work : in out Bytes; Last : in out Length; Buffer : Bytes; Item : Slice; OK : in out Boolean)
   is
   begin
      if OK then
         if Size (Item) <= Room (Work, Last) then
            if not Is_Empty (Item) then
               Work (Last + 1 .. Last + Size (Item)) := Buffer (Item.First .. Item.Last);
            end if;
            Last := Last + Size (Item);
         else
            OK := False;
         end if;
      end if;
   end Append_Slice;

   procedure Append_Xor_One
     (Work : in out Bytes; Last : in out Length; Buffer : Bytes; Item : Slice; Key : Byte; OK : in out Boolean) is
   begin
      if OK then
         if Size (Item) <= Room (Work, Last) then
            if not Is_Empty (Item) then
               Kaitai.Processing.Xor_One (Buffer (Item.First .. Item.Last), Key, Work (Last + 1 .. Last + Size (Item)));
            end if;
            Last := Last + Size (Item);
         else
            OK := False;
         end if;
      end if;
   end Append_Xor_One;

   procedure Append_Xor_Many
     (Work : in out Bytes; Last : in out Length; Buffer : Bytes; Item : Slice; Key : Bytes; OK : in out Boolean) is
   begin
      if OK then
         if Size (Item) <= Room (Work, Last) then
            if not Is_Empty (Item) then
               Kaitai.Processing.Xor_Many
                 (Buffer (Item.First .. Item.Last), Key, Work (Last + 1 .. Last + Size (Item)));
            end if;
            Last := Last + Size (Item);
         else
            OK := False;
         end if;
      end if;
   end Append_Xor_Many;

   procedure Append_Rotated
     (Work : in out Bytes; Last : in out Length; Buffer : Bytes; Item : Slice; Amount : Integer; OK : in out Boolean) is
   begin
      if OK then
         if Size (Item) <= Room (Work, Last) then
            if not Is_Empty (Item) then
               Kaitai.Processing.Rotate_Left
                 (Buffer (Item.First .. Item.Last), Amount, Work (Last + 1 .. Last + Size (Item)));
            end if;
            Last := Last + Size (Item);
         else
            OK := False;
         end if;
      end if;
   end Append_Rotated;

   procedure Append_Copy (Work : in out Bytes; Last : in out Length; Item : Slice; OK : in out Boolean) is
   begin
      if OK then
         if Size (Item) <= Room (Work, Last) then
            if not Is_Empty (Item) then
               Work (Last + 1 .. Last + Size (Item)) := Work (Item.First .. Item.Last);
            end if;
            Last := Last + Size (Item);
         else
            OK := False;
         end if;
      end if;
   end Append_Copy;

   procedure Append_Literal (Work : in out Bytes; Last : in out Length; Literal : String; OK : in out Boolean) is
      Count : constant Length := Length (Literal'Length);
   begin
      if OK then
         if Count <= Room (Work, Last) then
            for I in 1 .. Count loop
               pragma Loop_Invariant (for all J in Work'First .. Last => Work (J) = Work'Loop_Entry (J));
               pragma
                 Loop_Invariant
                   (for all J in 1 .. I - 1 =>
                      Work (Last + J) = Byte (Character'Pos (Literal (Literal'First + Integer (J - 1)))));
               Work (Last + I) := Byte (Character'Pos (Literal (Literal'First + Integer (I - 1))));
            end loop;
            Last := Last + Count;
         else
            OK := False;
         end if;
      end if;
   end Append_Literal;

   procedure Append_Integer (Work : in out Bytes; Last : in out Length; Value : S64; OK : in out Boolean) is
      Count    : constant Length := Decimal_Size (Value);
      Negative : constant Boolean := Value < 0;
      Rest     : U64 := (if Value < 0 then U64 (-(Value + 1)) + 1 else U64 (Value));
   begin
      if OK then
         if Count <= Room (Work, Last) then
            declare
               Sign   : constant Length := (if Negative then 1 else 0);
               Origin : constant Length := Last + 1 + Sign;
            begin
               if Negative then
                  Work (Last + 1) := 45;
               end if;
               for K in reverse 0 .. Count - Sign - 1 loop
                  pragma Loop_Invariant (for all J in Work'First .. Last => Work (J) = Work'Loop_Entry (J));
                  pragma Loop_Invariant (if Negative then Work (Last + 1) = 45);
                  pragma Loop_Invariant (for all J in Origin + K + 1 .. Last + Count => Work (J) in 48 .. 57);
                  pragma Loop_Invariant (if Value = 0 then Rest = 0);
                  pragma
                    Loop_Invariant (if Value = 0 then (for all J in Origin + K + 1 .. Last + Count => Work (J) = 48));
                  Work (Origin + K) := Byte (48 + Rest mod 10);
                  Rest := Rest / 10;
               end loop;
            end;
            Last := Last + Count;
         else
            OK := False;
         end if;
      end if;
   end Append_Integer;

   --  Reverse Work (From .. To) in place
   procedure Reverse_Range (Work : in out Bytes; From, To : Length)
   with
     Pre  => From in Work'Range and then To in From .. Work'Last,
     Post =>
       (for all I in Work'Range =>
          (if I not in From .. To then Work (I) = Work'Old (I) else Work (I) = Work'Old (From + (To - I))))
   is
      Left  : Length := From;
      Right : Length := To;
   begin
      while Left < Right loop
         pragma Loop_Variant (Increases => Left);
         pragma Loop_Invariant (Left in From .. To and then Right in From .. To);
         pragma Loop_Invariant (Left - From = To - Right);
         pragma
           Loop_Invariant
             (for all I in Work'Range =>
                (if I not in From .. To
                 then Work (I) = Work'Loop_Entry (I)
                 elsif I < Left or else I > Right
                 then Work (I) = Work'Loop_Entry (From + (To - I))
                 else Work (I) = Work'Loop_Entry (I)));
         declare
            Tmp : constant Byte := Work (Left);
         begin
            Work (Left) := Work (Right);
            Work (Right) := Tmp;
         end;
         Left := Left + 1;
         Right := Right - 1;
      end loop;
   end Reverse_Range;

   procedure Reverse_Bytes (Work : in out Bytes; Item : Slice) is
   begin
      if Size (Item) >= 2 then
         Reverse_Range (Work, Item.First, Item.Last);
      end if;
   end Reverse_Bytes;

   procedure Reverse_Characters (Work : in out Bytes; Item : Slice) is
      Old   : constant Bytes (Work'Range) := Work
      with Ghost;
      Count : constant Length := Size (Item);

      function Is_Continuation (B : Byte) return Boolean
      is (B in 16#80# .. 16#BF#);

   begin
      if Count < 2 then
         return;
      end if;
      Reverse_Range (Work, Item.First, Item.Last);
      --  Every continuation byte now stands in front of the byte that begins its character
      declare
         Position : Length := Item.First;
         Stop     : Length;
      begin
         while Position <= Item.Last loop
            pragma Loop_Variant (Increases => Position);
            pragma Loop_Invariant (Position in Item.First .. Item.Last);
            pragma
              Loop_Invariant (for all I in Work'Range => (if I not in Item.First .. Item.Last then Work (I) = Old (I)));
            pragma
              Loop_Invariant
                (if (for all I in Item.First .. Item.Last => Old (I) < 128)
                   then (for all I in Item.First .. Item.Last => Work (I) = Old (Item.First + (Item.Last - I))));
            if Is_Continuation (Work (Position)) then
               Stop := Position;
               while Stop < Item.Last and then Is_Continuation (Work (Stop)) loop
                  pragma Loop_Variant (Increases => Stop);
                  pragma Loop_Invariant (Stop in Position .. Item.Last);
                  pragma Loop_Invariant (for all I in Position .. Stop - 1 => Is_Continuation (Work (I)));
                  Stop := Stop + 1;
               end loop;
               Reverse_Range (Work, Position, Stop);
               Position := Stop + 1;
            else
               Position := Position + 1;
            end if;
         end loop;
      end;
   end Reverse_Characters;

   procedure Keep_Substring
     (Work : in out Bytes; Last : in out Length; Start : Length; From, To : S64; Enc : Kaitai.Strings.Encoding)
   is
      Old   : constant Bytes (Work'Range) := Work
      with Ghost;
      Item  : constant Slice := (First => Start + 1, Last => Last);
      Part  : constant Slice := Kaitai.Strings.Substring (Work, Item, From, To, Enc);
      Count : constant Length := Size (Part);
   begin
      for J in 1 .. Count loop
         pragma Loop_Invariant (for all I in Work'First .. Start => Work (I) = Old (I));
         pragma Loop_Invariant (for all I in 1 .. J - 1 => Work (Start + I) = Old (Part.First + (I - 1)));
         pragma Loop_Invariant (for all I in Start + J .. Work'Last => Work (I) = Old (I));
         Work (Start + J) := Work (Part.First + (J - 1));
      end loop;
      Last := Start + Count;
   end Keep_Substring;

end Kaitai.Composing;
