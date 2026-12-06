with Kaitai.Decoding; use Kaitai.Decoding;
with Kaitai.Floats;   use Kaitai.Floats;
with Kaitai.Types;    use Kaitai.Types;
with Test_Support;    use Test_Support;

package body Float_Array_Tests is

   --  True if X is negative, also if it is -0.0
   function Is_Negative (X : F64) return Boolean
   is (F64'Copy_Sign (1.0, X) < 0.0);

   procedure Run is
      --  f8le: 1.5, -1.0, 2.0, 0.0, -0.0 (at 41 .. 80)
      Wide         : constant Bytes (41 .. 80) :=
        (16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#F8#,
         16#3F#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#F0#,
         16#BF#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#40#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#80#);
      --  f4be: 1.0, 2.0, -3.0, 2.0, and then an infinity (at 5 .. 24)
      Narrow       : constant Bytes (5 .. 24) :=
        (16#3F#,
         16#80#,
         16#00#,
         16#00#,
         16#40#,
         16#00#,
         16#00#,
         16#00#,
         16#C0#,
         16#40#,
         16#00#,
         16#00#,
         16#40#,
         16#00#,
         16#00#,
         16#00#,
         16#7F#,
         16#80#,
         16#00#,
         16#00#);
      --  f8be: a not-a-number between two numbers (at 1 .. 24)
      Not_A_Number : constant Bytes (1 .. 24) :=
        (16#3F#,
         16#F0#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#7F#,
         16#F8#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#BF#,
         16#F0#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#,
         16#00#);
   begin
      Group ("Decoding.Min_Float and Max_Float");

      Check
        (Float_Elements_OK (Wide, (First => 41, Last => 80), 8)
         and then not Float_Elements_OK (Wide, (First => 41, Last => 80), 4 + 3)
         and then not Float_Elements_OK (Wide, (First => 41, Last => 79), 8)
         and then not Float_Elements_OK (Wide, (First => 41, Last => 40), 8),
         "elements fit");
      Check (Float_Element (Wide, 41, 8, Little_Endian) = 1.5, "f8le element");
      Check (Float_Element (Narrow, 13, 4, Big_Endian) = -3.0, "f4be element");

      declare
         Three : constant Slice := (First => 41, Last => 64);
      begin
         Check (Floats_Finite (Wide, Three, 8, Little_Endian), "finite");
         Check (Min_Float (Wide, Three, 8, Little_Endian) = -1.0, "f8le min");
         Check (Max_Float (Wide, Three, 8, Little_Endian) = 2.0, "f8le max");
      end;

      declare
         One : constant Slice := (First => 49, Last => 56);
      begin
         Check
           (Min_Float (Wide, One, 8, Little_Endian) = -1.0 and then Max_Float (Wide, One, 8, Little_Endian) = -1.0,
            "one element is min and max");
      end;

      declare
         Four : constant Slice := (First => 5, Last => 20);
      begin
         Check (Min_Float (Narrow, Four, 4, Big_Endian) = -3.0, "f4be min");
         Check (Max_Float (Narrow, Four, 4, Big_Endian) = 2.0, "f4be max");
      end;

      --  Equal elements that differ in their bits: the first is the result, as the minimum of Python is
      declare
         Zero_First  : constant Slice := (First => 65, Last => 80);
         Minus_First : constant Slice := (First => 73, Last => 80);
         Zeros       : constant Bytes (1 .. 16) :=
           (16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#80#,
            16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#00#,
            16#00#);
      begin
         Check
           (not Is_Negative (Min_Float (Wide, Zero_First, 8, Little_Endian))
            and then not Is_Negative (Max_Float (Wide, Zero_First, 8, Little_Endian)),
            "0.0 then -0.0: the first one");
         Check
           (Is_Negative (Min_Float (Wide, Minus_First, 8, Little_Endian))
            and then Is_Negative (Max_Float (Wide, Minus_First, 8, Little_Endian)),
            "one -0.0");
         Check
           (Is_Negative (Min_Float (Zeros, (First => 1, Last => 16), 8, Little_Endian))
            and then Is_Negative (Max_Float (Zeros, (First => 1, Last => 16), 8, Little_Endian)),
            "-0.0 then 0.0: the first one");
      end;

      --  An infinity or a not-a-number among the elements: no minimum, no maximum
      Check
        (not Floats_Finite (Narrow, (First => 5, Last => 24), 4, Big_Endian)
         and then Floats_Finite (Narrow, (First => 5, Last => 20), 4, Big_Endian),
         "an infinity is not finite");
      Check
        (not Floats_Finite (Not_A_Number, (First => 1, Last => 24), 8, Big_Endian)
         and then Floats_Finite (Not_A_Number, (First => 1, Last => 8), 8, Big_Endian)
         and then Floats_Finite (Not_A_Number, (First => 17, Last => 24), 8, Big_Endian),
         "a not-a-number is not finite");
   end Run;

end Float_Array_Tests;
