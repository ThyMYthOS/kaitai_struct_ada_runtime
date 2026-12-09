with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Kaitai.Writers; use Kaitai.Writers;
with Test_Support;   use Test_Support;

package body Writers_Multi_Tests is

   Marker : constant U8 := 16#A5#;

   function Is_Marker (Buf : Bytes) return Boolean
   is (for all B of Buf => B = Marker);

   procedure Run is
      Buf  : Bytes (1 .. 30) := (others => Marker);
      Src  : constant Bytes (40 .. 49) := (1, 2, 3, 4, 0, 5, 6, 0, 0, 7);
      Zero : constant Bytes (1 .. 0) := (others => 0);
      Two  : constant Bytes := (0, 0);
      Four : constant Bytes := (0, 0, 0, 0);
      Odd  : constant Bytes := (16#FF#, 16#FE#, 16#FD#);
      W    : Writer := Open (Buf (6 .. 25));
      S    : Stream;
      D    : Slice;
   begin
      Group ("Writers terminator of several bytes");
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 43), Two);
      Check (OK (W) and then Pos (W) = 6 and then Buf (6 .. 11) = (1, 2, 3, 4, 0, 0), "units and the terminator");
      Check (Is_Marker (Buf (1 .. 5)) and then Is_Marker (Buf (12 .. 30)), "nothing around");
      Write_Bytes_Term_Multi (Buf, W, Zero, Two);
      Check (OK (W) and then Pos (W) = 8 and then Buf (12 .. 13) = (0, 0), "no units: only the terminator");
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 41), Four);
      Check (Status (W) = Validation_Expr and then Pos (W) = 8, "units of the wrong length are refused");
      Check (Is_Marker (Buf (14 .. 30)), "and nothing is written");

      Buf := (others => Marker);
      W := Open (Buf (6 .. 25));
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 41), Four);
      Check (Status (W) = Validation_Expr and then Pos (W) = 0, "a part of a unit is refused");
      W := Open (Buf (6 .. 25));
      Write_Bytes_Term_Multi (Buf, W, Odd, Two);
      Check (Status (W) = Validation_Expr and then Is_Marker (Buf), "odd length for two bytes");
      W := Open (Buf (6 .. 25));
      Write_Bytes_Term_Multi (Buf, W, Odd, (0, 0, 0));
      Check (OK (W) and then Pos (W) = 6 and then Buf (6 .. 11) = (16#FF#, 16#FE#, 16#FD#, 0, 0, 0), "three and three");
      Write_Bytes_Term_Multi (Buf, W, Src (45 .. 48), Two);
      Check
        (Status (W) = Validation_Expr and then Pos (W) = 6 and then Is_Marker (Buf (12 .. 30)),
         "a terminator at a multiple of its length inside is refused");
      Buf := (others => Marker);
      W := Open (Buf (6 .. 25));
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 41) & Src (45 .. 46), Two);
      Check (OK (W) and then Buf (6 .. 11) = (1, 2, 5, 6, 0, 0), "units without the terminator");
      Buf := (others => Marker);
      W := Open (Buf (6 .. 25));
      Write_Bytes_Term_Multi (Buf, W, Src (43 .. 46), Two);
      Check
        (OK (W) and then Buf (6 .. 11) = (4, 0, 5, 6, 0, 0),
         "a terminator across two units is no terminator: 4 0 | 5 6");

      Buf := (others => Marker);
      W := Open (Buf (6 .. 11));
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 43), Two);
      Check (OK (W) and then Remaining (W) = 0, "exactly enough room");
      W := Open (Buf (6 .. 10));
      Buf := (others => Marker);
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 43), Two);
      Check (Status (W) = Capacity_Exceeded and then Pos (W) = 0 and then Is_Marker (Buf), "one byte short");
      W := Open (Buf (6 .. 6));
      Write_Bytes_Term_Multi (Buf, W, Zero, Two);
      Check (Status (W) = Capacity_Exceeded and then Is_Marker (Buf), "room for a part of the terminator");
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 43), Four);
      Check (Status (W) = Capacity_Exceeded, "the first failure is kept");

      Buf := (others => Marker);
      W := Open (Buf (6 .. 25));
      Write_Bytes_Term_Multi (Buf, W, Src (40 .. 43), Two);
      Write_Bytes_Term_Multi (Buf, W, Src (45 .. 46), Two);
      S := Open (Buf (Written (W).First .. Written (W).Last));
      Read_Bytes_Term_Multi (Buf, S, Two, False, True, True, D);
      Check (OK (S) and then Size (D) = 4 and then Pos (S) = 6, "the reader finds the first string");
      Read_Bytes_Term_Multi (Buf, S, Two, False, True, True, D);
      Check (OK (S) and then Size (D) = 2 and then Is_EOF (S), "and the second");
   end Run;

end Writers_Multi_Tests;
