with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Test_Support;   use Test_Support;

package body Seek_Tests is

   procedure Run is
      Data : constant Bytes (1 .. 8) := (1, 2, 3, 4, 5, 6, 7, 8);
      S    : Stream;
      Skip : U8;
      Bits : U64;
   begin
      Group ("Seek_Or_End");

      S := Open (Data);
      Seek_Or_End (S, 3);
      Check (OK (S) and then Pos (S) = 3, "a position inside the data");
      Read_U1 (Data, S, Skip);
      Check (OK (S) and then Skip = 4 and then Pos (S) = 4, "the next read starts there");

      S := Open (Data);
      Seek_Or_End (S, 0);
      Check (OK (S) and then Pos (S) = 0, "the start");

      S := Open (Data);
      Seek_Or_End (S, 8);
      Check (OK (S) and then Pos (S) = 8 and then Is_EOF (S), "the end");

      S := Open (Data);
      Seek_Or_End (S, 9);
      Check (OK (S) and then Pos (S) = 8 and then Is_EOF (S), "one beyond the end is the end");

      S := Open (Data);
      Seek_Or_End (S, S64'Last);
      Check (OK (S) and then Pos (S) = 8, "the largest position is the end");
      Read_U1 (Data, S, Skip);
      Check (not OK (S) and then Status (S) = End_Of_Stream, "a read there fails");

      S := Open (Data);
      Seek_Or_End (S, -1);
      Check (not OK (S) and then Status (S) = End_Of_Stream and then Pos (S) = 0, "a negative position fails");

      S := Open (Data);
      Seek_Or_End (S, S64'First);
      Check (not OK (S) and then Pos (S) = 0, "the smallest position fails");

      S := Open (Data (1 .. 0));
      Seek_Or_End (S, 5);
      Check (OK (S) and then Pos (S) = 0 and then Is_EOF (S), "an empty stream stays at its end");

      --  a failed stream stays failed and does not move
      S := Open (Data);
      Seek (S, 9);
      Seek_Or_End (S, 2);
      Check (not OK (S) and then Pos (S) = 0, "a failed stream does not move");

      --  bits that are left are dropped, as Seek does
      S := Open (Data);
      Read_Bits_Int_Be (Data, S, 3, Bits);
      Check (Bits = 0 and then Bits_Left (S) = 5, "a bit field leaves bits");
      Seek_Or_End (S, 9);
      Check (OK (S) and then Bits_Left (S) = 0 and then Pos (S) = 8, "bits left are dropped");
   end Run;

end Seek_Tests;
