with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Process_Cycle;  use Process_Cycle;
with Test_Support;   use Test_Support;

package body Process_Cycle_Tests is

   procedure Run is
      --  A block with a body of 3 bytes that are, with the processing undone (xor 16#55#), the kind 1 and a block with
      --  a body of 1 byte (the kind 0)
      Data    : constant Bytes (1 .. 4) := (3, 16#54#, 16#54#, 0);
      S       : Stream := Open (Data);
      V       : Process_Cycle.T;
      Storage : Bytes (1 .. 3) := (others => 99);
   begin
      Group ("example process_cycle");
      Parse (V, Data, S);
      Check (Valid (V) and then Is_EOF (S), "parses all 4 bytes");
      if Valid (V) and then Belongs_To (V, Data) then
         declare
            Outer   : constant Block_Type.T := Top (V);
            Inner   : Body_Type.T;
            Outcome : Status_Kind;
         begin
            Check (Block_Type.Body_Raw (Outer) = (First => 2, Last => 4), "the record keeps the processed bytes");
            Block_Type.Body_Field (Outer, Data, Storage, Inner, Outcome);
            Check
              (Outcome = Success and then Body_Type.Valid (Inner),
               "the processing is undone into the storage and the body is parsed from there");
            if Outcome = Success then
               Check
                 (Body_Type.Kind (Inner) = 1 and then Body_Type.Has_Inner (Inner), "its kind is 1, and it has a block");
               Check (Storage = (1, 1, 16#55#), "the storage holds the bytes without the processing");
            end if;
         end;
      end if;

      declare
         --  A block parsed with Depth 0 keeps its bytes, but the body inside it is one level down: the procedure
         --  that parses it refuses with Limit_Exceeded and does not raise Constraint_Error for Depth - 1
         S0      : Stream := Open (Data);
         B0      : Block_Type.T;
         Body_0  : Body_Type.T;
         Outcome : Status_Kind;
      begin
         Block_Type.Parse (B0, Data, S0, 0);
         Check (Block_Type.Valid (B0) and then Is_EOF (S0), "Depth 0 parses the block itself");
         if Block_Type.Valid (B0) and then Block_Type.Belongs_To (B0, Data) then
            Block_Type.Body_Field (B0, Data, Storage, Body_0, Outcome);
            Check
              (Outcome = Limit_Exceeded and then not Body_Type.Valid (Body_0),
               "Depth 0 refuses the body with Limit_Exceeded");
         end if;
      end;
   end Run;

end Process_Cycle_Tests;
