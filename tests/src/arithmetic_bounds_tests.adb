with Kaitai.Arithmetic; use Kaitai.Arithmetic;
with Kaitai.Types;      use Kaitai.Types;
with Test_Support;      use Test_Support;

package body Arithmetic_Bounds_Tests is

   --  Operands that reach the edges: small values, powers of two and their neighbours, and both bounds
   Samples : constant array (Positive range <>) of S64 :=
     (S64'First,
      S64'First + 1,
      -2**62,
      -16#1_0000_0001#,
      -256,
      -255,
      -16,
      -3,
      -2,
      -1,
      0,
      1,
      2,
      3,
      5,
      15,
      16,
      127,
      128,
      240,
      255,
      256,
      16#FFFF#,
      16#1_0000#,
      16#7FFF_FFFF#,
      16#8000_0000#,
      16#FFFF_FFFF#,
      16#1_0000_0000#,
      2**62 - 1,
      2**62,
      S64'Last - 1,
      S64'Last);

   procedure Run is
      And_Wrong   : Natural := 0;
      Or_Wrong    : Natural := 0;
      Xor_Wrong   : Natural := 0;
      Shift_Wrong : Natural := 0;
      Byte_Wrong  : Natural := 0;
      Value       : S64;

      --  The bounds of Bit_And, Bit_Or and Bit_Xor for one pair of operands
      procedure Both (Left, Right : S64) is
         A : constant S64 := Bit_And (Left, Right);
         O : constant S64 := Bit_Or (Left, Right);
         X : constant S64 := Bit_Xor (Left, Right);
      begin
         if (Left >= 0 and then (A < 0 or else A > Left)) or else (Right >= 0 and then (A < 0 or else A > Right)) then
            And_Wrong := And_Wrong + 1;
         end if;
         if Left >= 0 and then Right >= 0 then
            if O < Left or else O < Right or else O - Left > Right then
               Or_Wrong := Or_Wrong + 1;
            end if;
            if X < 0 or else X - Left > Right then
               Xor_Wrong := Xor_Wrong + 1;
            end if;
         end if;
      end Both;
   begin
      Group ("Bounds of bit operations");

      for Left of Samples loop
         for Right of Samples loop
            Both (Left, Right);
         end loop;
         for Amount in S64 range 0 .. 63 loop
            Value := Bit_Shift_Right (Left, Amount);
            if (Left >= 0 and then (Value < 0 or else Value > Left))
              or else (Left < 0 and then (Value < Left or else Value > -1))
            then
               Shift_Wrong := Shift_Wrong + 1;
            end if;
         end loop;
      end loop;
      Check (And_Wrong = 0, "and: not negative and not above a non-negative operand");
      Check (Or_Wrong = 0, "or: not below an operand and not above the sum");
      Check (Xor_Wrong = 0, "xor: not negative and not above the sum");
      Check (Shift_Wrong = 0, "shift to the right: between the value and 0 or -1");

      --  Every pair of bytes, which is what masks and shifts of fields of one byte see
      for Left in S64 range 0 .. 255 loop
         for Right in S64 range 0 .. 255 loop
            Both (Left, Right);
            if Bit_Or (Left, Right) > 255 or else Bit_Xor (Left, Right) > 255 or else Bit_And (Left, Right) > 255 then
               Byte_Wrong := Byte_Wrong + 1;
            end if;
         end loop;
      end loop;
      Check (And_Wrong = 0 and then Or_Wrong = 0 and then Xor_Wrong = 0, "the bounds hold for every pair of bytes");
      Check (Byte_Wrong = 0, "bytes stay bytes");

      --  The nibbles of a packed decimal byte lie in 0 .. 15 and make the byte again
      Byte_Wrong := 0;
      for B in S64 range 0 .. 255 loop
         declare
            High : constant S64 := Bit_Shift_Right (Bit_And (B, 240), 4);
            Low  : constant S64 := Bit_And (B, 15);
         begin
            if High not in 0 .. 15 or else Low not in 0 .. 15 or else High * 16 + Low /= B then
               Byte_Wrong := Byte_Wrong + 1;
            end if;
         end;
      end loop;
      Check (Byte_Wrong = 0, "the two nibbles of a byte");
   end Run;

end Arithmetic_Bounds_Tests;
