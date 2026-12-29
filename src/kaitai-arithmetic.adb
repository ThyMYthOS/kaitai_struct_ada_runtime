with Ada.Unchecked_Conversion;

package body Kaitai.Arithmetic
  with SPARK_Mode
is

   --  The unsigned integer with the same 64 bits as Value: Value itself if it is not negative, 2**63 or more otherwise
   function To_U64 is new Ada.Unchecked_Conversion (S64, U64);

   function Bit_And (Left, Right : S64) return S64 is
      L : constant U64 := To_U64 (Left);
      R : constant U64 := To_U64 (Right);
      C : constant U64 := L and R;
   begin
      pragma Assert (C <= L and then C <= R);
      pragma Assert (if Left >= 0 then L = U64 (Left));
      pragma Assert (if Right >= 0 then R = U64 (Right));
      pragma Assert (if Left >= 0 or else Right >= 0 then C < 2**63);
      return Decoding.To_S64 (C);
   end Bit_And;

   function Bit_Or (Left, Right : S64) return S64 is
      L : constant U64 := To_U64 (Left);
      R : constant U64 := To_U64 (Right);
      C : constant U64 := L or R;
   begin
      if Left >= 0 and then Right >= 0 then
         pragma Assert (L = U64 (Left) and then R = U64 (Right));
         pragma Assert (C >= L and then C >= R);
         pragma Assert (C <= L + R);
         pragma Assert (C < 2**63);
         if Left < 256 and then Right < 256 then
            pragma Assert (C < 256);
         end if;
         if Left < 65_536 and then Right < 65_536 then
            pragma Assert (C < 65_536);
         end if;
      end if;
      return Decoding.To_S64 (C);
   end Bit_Or;

   function Bit_Xor (Left, Right : S64) return S64 is
      L : constant U64 := To_U64 (Left);
      R : constant U64 := To_U64 (Right);
      C : constant U64 := L xor R;
   begin
      if Left >= 0 and then Right >= 0 then
         pragma Assert (L = U64 (Left) and then R = U64 (Right));
         pragma Assert (C <= L + R);
         pragma Assert (C < 2**63);
         if Left < 256 and then Right < 256 then
            pragma Assert (C < 256);
         end if;
         if Left < 65_536 and then Right < 65_536 then
            pragma Assert (C < 65_536);
         end if;
      end if;
      return Decoding.To_S64 (C);
   end Bit_Xor;

   function Bit_Shift_Right (Value, Amount : S64) return S64 is
      V : constant U64 := To_U64 (Value);
      C : constant U64 := Shift_Right_Arithmetic (V, Natural (Amount));
   begin
      if Value >= 0 then
         pragma Assert (V = U64 (Value));
         pragma Assert (C <= V);
      else
         pragma Assert (V = U64 (Value - S64'First) + 2**63);
         pragma Assert (C >= V);
         pragma Assert (V >= 2**63 and then V - 2**63 = U64 (Value - S64'First));
         pragma Assert (S64 (V - 2**63) = Value - S64'First);
         pragma Assert (Decoding.To_S64 (V) = Value);
         pragma Assert (Decoding.To_S64 (C) >= Value);
      end if;
      return Decoding.To_S64 (C);
   end Bit_Shift_Right;

end Kaitai.Arithmetic;
