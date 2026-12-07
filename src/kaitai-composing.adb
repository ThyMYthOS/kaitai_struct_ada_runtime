package body Kaitai.Composing
  with SPARK_Mode
is

   function Decimal_Size (Value : S64) return Length is
      Magnitude : constant U64 := (if Value < 0 then U64 (-(Value + 1)) + 1 else U64 (Value));
      Digits_Of : constant Length :=
        (if Magnitude < 10
         then 1
         elsif Magnitude < 100
         then 2
         elsif Magnitude < 1_000
         then 3
         elsif Magnitude < 10_000
         then 4
         elsif Magnitude < 100_000
         then 5
         elsif Magnitude < 1_000_000
         then 6
         elsif Magnitude < 10_000_000
         then 7
         elsif Magnitude < 100_000_000
         then 8
         elsif Magnitude < 1_000_000_000
         then 9
         elsif Magnitude < 10_000_000_000
         then 10
         elsif Magnitude < 100_000_000_000
         then 11
         elsif Magnitude < 1_000_000_000_000
         then 12
         elsif Magnitude < 10_000_000_000_000
         then 13
         elsif Magnitude < 100_000_000_000_000
         then 14
         elsif Magnitude < 1_000_000_000_000_000
         then 15
         elsif Magnitude < 10_000_000_000_000_000
         then 16
         elsif Magnitude < 100_000_000_000_000_000
         then 17
         elsif Magnitude < 1_000_000_000_000_000_000
         then 18
         elsif Magnitude < 10_000_000_000_000_000_000
         then 19
         else 20);
   begin
      return Digits_Of + (if Value < 0 then 1 else 0);
   end Decimal_Size;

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

   procedure Reverse_Characters (Work : in out Bytes; Item : Slice) is
      Old   : constant Bytes (Work'Range) := Work
      with Ghost;
      Count : constant Length := Size (Item);

      function Is_Continuation (B : Byte) return Boolean
      is (B in 16#80# .. 16#BF#);

      --  Reverse Work (From .. To) in place
      procedure Reverse_Range (From, To : Length)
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
   begin
      if Count < 2 then
         return;
      end if;
      Reverse_Range (Item.First, Item.Last);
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
               Reverse_Range (Position, Stop);
               Position := Stop + 1;
            else
               Position := Position + 1;
            end if;
         end loop;
      end;
   end Reverse_Characters;

end Kaitai.Composing;
