with Cut_Chain;      use Cut_Chain;
with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Test_Support;   use Test_Support;

package body Cut_Chain_Tests is

   procedure Run is
      --  A frame with tag 1 and a body of 2 bytes, which is a frame with tag 2 and an empty body; then a sealed frame
      --  with tag 3 and a vault of 2 bytes that are, with the processing undone (xor 16#55#), a sealed frame with tag 4
      --  and an empty vault
      Data : constant Bytes (1 .. 8) := (1, 2, 2, 0, 3, 2, 16#51#, 16#55#);
      S    : Stream := Open (Data);
      V    : Cut_Chain.T;
   begin
      Group ("example cut_chain");
      Parse (V, Data, S);
      Check (Valid (V) and then Is_EOF (S), "parses all 8 bytes");
      if Valid (V) and then Belongs_To (V, Data) then
         declare
            Top     : constant Body_Type.T := Frame_Type.Body_Field (Plain (V));
            Inner   : Frame_Type.T;
            Outcome : Status_Kind;
         begin
            Check (Body_Type.Has_Inner (Top), "the body has an inner frame");
            Check (Body_Type.Inner_Raw (Top) = (First => 3, Last => 4), "the record keeps the slice of the bytes");
            Deferred.Body_Inner (Top, Data, Inner, Outcome);
            Check (Outcome = Success and then Frame_Type.Valid (Inner), "the inner frame is parsed from the slice");
            if Outcome = Success then
               Check (Frame_Type.Tag (Inner) = 2, "its tag is 2");
               Check
                 (not Body_Type.Has_Inner (Frame_Type.Body_Field (Inner)), "its body has no inner frame, as len is 0");
            end if;
         end;

         declare
            Vault   : constant Vault_Type.T := Sealed_Type.Vault (Hidden (V));
            Storage : Bytes (1 .. 4) := (others => 99);
            Small   : Bytes (1 .. 1) := (others => 99);
            Inner   : Sealed_Type.T;
            Outcome : Status_Kind;
         begin
            Check (Vault_Type.Inner_Raw (Vault) = (First => 7, Last => 8), "the record keeps the processed bytes");
            Deferred.Vault_Inner (Vault, Data, Storage, Inner, Outcome);
            Check
              (Outcome = Success and then Sealed_Type.Valid (Inner),
               "the processing is undone into the storage and the inner frame is parsed from there");
            if Outcome = Success then
               Check (Sealed_Type.Tag (Inner) = 4, "its tag is 4");
               Check (Storage (1 .. 2) = (4, 0), "the storage holds the bytes without the processing");
            end if;
            Deferred.Vault_Inner (Vault, Data, Small, Inner, Outcome);
            Check (Outcome = Capacity_Exceeded and then not Sealed_Type.Valid (Inner), "a storage that is too small");
         end;
      end if;

      declare
         Cut : constant Bytes (1 .. 3) := (1, 2, 2);
         S2  : Stream := Open (Cut);
         V2  : Cut_Chain.T;
      begin
         Parse (V2, Cut, S2);
         Check (not Valid (V2) and then Status (S2) = End_Of_Stream, "a body that is longer than the input fails");
      end;

      declare
         --  Nested one level, and a frame that may hold none
         Nested : constant Bytes (1 .. 4) := (1, 2, 2, 0);
         S3     : Stream := Open (Nested);
         S4     : Stream := Open (Nested);
         F3     : Frame_Type.T;
         F4     : Frame_Type.T;
      begin
         Frame_Type.Parse (F3, Nested, S3, 0);
         Check (not Frame_Type.Valid (F3) and then Status (S3) = Limit_Exceeded, "Depth 0 refuses the cut field");
         Frame_Type.Parse (F4, Nested, S4, 1);
         Check (Frame_Type.Valid (F4) and then Is_EOF (S4), "Depth 1 accepts one level");
      end;
   end Run;

end Cut_Chain_Tests;
