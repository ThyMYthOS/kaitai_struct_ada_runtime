with Kaitai.Types;   use Kaitai.Types;
with Kaitai.Writers; use Kaitai.Writers;
with Test_Support;   use Test_Support;

package body Writers_Seek_Tests is

   Marker : constant U8 := 16#A5#;

   function Is_Marker (Buf : Bytes) return Boolean
   is (for all B of Buf => B = Marker);

   procedure Run is
      Buf : Bytes (1 .. 30) := (others => Marker);
      W   : Writer := Open (Buf (6 .. 25));
      Sub : Writer;
   begin
      Group ("Writers Seek_Zeroed");
      Write_U2le (Buf, W, 16#0201#);
      Seek_Zeroed (Buf, W, 8);
      Check (OK (W) and then Pos (W) = 8 and then Size (Written (W)) = 8, "moves beyond Written");
      Check
        (Buf (6 .. 13) = (1, 2, 0, 0, 0, 0, 0, 0) and then Is_Marker (Buf (1 .. 5)) and then Is_Marker (Buf (14 .. 30)),
         "the gap is zero and nothing around it changes");
      Write_U1 (Buf, W, 7);
      Check (OK (W) and then Buf (14) = 7 and then Size (Written (W)) = 9, "writing goes on from there");

      Seek_Zeroed (Buf, W, 3);
      Check (OK (W) and then Pos (W) = 3 and then Size (Written (W)) = 9, "moves back and keeps Written");
      Check (Buf (6 .. 14) = (1, 2, 0, 0, 0, 0, 0, 0, 7), "and what was written");
      Seek_Zeroed (Buf, W, 9);
      Check (OK (W) and then Pos (W) = 9 and then Size (Written (W)) = 9, "to the end of Written: nothing to fill");
      Check (Is_Marker (Buf (15 .. 30)), "so nothing changes");

      Seek_Zeroed (Buf, W, 20);
      Check
        (OK (W)
         and then Pos (W) = 20
         and then Size (Written (W)) = 20
         and then Buf (15 .. 25) = (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
         "to the end of the window");
      Check (Is_Marker (Buf (26 .. 30)), "and not beyond it");
      Seek_Zeroed (Buf, W, 21);
      Check (Status (W) = Capacity_Exceeded and then Pos (W) = 20, "beyond the window fails and stays");
      Seek_Zeroed (Buf, W, 0);
      Check (Status (W) = Capacity_Exceeded and then Pos (W) = 20, "the first failure is kept");

      Buf := (others => Marker);
      W := Open (Buf (6 .. 25));
      Seek_Zeroed (Buf, W, 21);
      Check
        (Status (W) = Capacity_Exceeded and then Pos (W) = 0 and then Is_Marker (Buf),
         "beyond the window: nothing is written");

      Buf := (others => Marker);
      W := Open (Buf (6 .. 25));
      Write_Bits_Int_Be (Buf, W, 3, 5);
      Check (Bits_Free (W) = 5, "a bit field is open");
      Seek_Zeroed (Buf, W, 4);
      Check
        (OK (W) and then Bits_Free (W) = 0 and then Pos (W) = 4 and then Buf (6 .. 9) = (16#A0#, 0, 0, 0),
         "a bit field in progress ends, its free bits are zero");

      Buf := (others => Marker);
      W := Open (Buf (6 .. 25));
      Write_U1 (Buf, W, 1);
      Subwriter (Buf, W, 6, Sub);
      Seek_Zeroed (Buf, Sub, 4);
      Write_U1 (Buf, Sub, 9);
      Check (OK (Sub) and then Pos (Sub) = 5 and then Buf (6 .. 12) = (1, 0, 0, 0, 0, 9, 0), "in a subwriter");
      Check (Pos (W) = 7 and then Is_Marker (Buf (13 .. 30)), "the parent is where it was");
      Seek_Zeroed (Buf, Sub, 7);
      Check (Status (Sub) = Capacity_Exceeded and then Is_Marker (Buf (13 .. 30)), "and it cannot leave its window");

      Buf := (others => Marker);
      W := Open (Buf (6 .. 5));
      Seek_Zeroed (Buf, W, 0);
      Check (OK (W) and then Pos (W) = 0, "an empty window, to its start");
      Seek_Zeroed (Buf, W, 1);
      Check (Status (W) = Capacity_Exceeded and then Is_Marker (Buf), "and not beyond it");
   end Run;

end Writers_Seek_Tests;
