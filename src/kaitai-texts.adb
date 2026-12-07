with Kaitai.Strings;

package body Kaitai.Texts
  with SPARK_Mode
is

   procedure Assign (Item : in out Text; Source : Bytes) is
      Count : constant Length := Length (Source'Length);
   begin
      Item.Size := Count;
      if Count > 0 then
         Item.Data (1 .. Count) := Source;
      end if;
   end Assign;

   procedure Assign (Item : in out Text; Buffer : Bytes; Source : Slice) is
      Count : constant Length := Size (Source);
   begin
      Item.Size := Count;
      if Count > 0 then
         Item.Data (1 .. Count) := Buffer (Source.First .. Source.Last);
      end if;
   end Assign;

   function "=" (Left, Right : Text) return Boolean is
   begin
      if Left.Size /= Right.Size then
         return False;
      end if;
      for I in 1 .. Left.Size loop
         pragma Loop_Invariant (for all J in 1 .. I - 1 => Left.Data (J) = Right.Data (J));
         if Left.Data (I) /= Right.Data (I) then
            return False;
         end if;
      end loop;
      return True;
   end "=";

   function Equal (Item : Text; Expected : Bytes) return Boolean is
   begin
      if Item.Size /= Length (Expected'Length) then
         return False;
      end if;
      for I in 1 .. Item.Size loop
         pragma Loop_Invariant (for all J in 1 .. I - 1 => Item.Data (J) = Expected (Expected'First + (J - 1)));
         if Item.Data (I) /= Expected (Expected'First + (I - 1)) then
            return False;
         end if;
      end loop;
      return True;
   end Equal;

   function Equal (Item : Text; Buffer : Bytes; Other : Slice) return Boolean is
   begin
      if Item.Size /= Size (Other) then
         return False;
      end if;
      for I in 1 .. Item.Size loop
         pragma Loop_Invariant (for all J in 1 .. I - 1 => Item.Data (J) = Buffer (Other.First + (J - 1)));
         if Item.Data (I) /= Buffer (Other.First + (I - 1)) then
            return False;
         end if;
      end loop;
      return True;
   end Equal;

   function Equal_Literal (Item : Text; Literal : String) return Boolean
   is (Kaitai.Strings.Equal_Literal (Item.Data, Content (Item), Literal));

   function Compare (Left, Right : Text) return Kaitai.Byte_Arrays.Order
   is (Kaitai.Byte_Arrays.Compare (Left.Data (1 .. Left.Size), Right.Data (1 .. Right.Size)));

end Kaitai.Texts;
