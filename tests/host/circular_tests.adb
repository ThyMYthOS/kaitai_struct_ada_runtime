with Circular_A;
with Circular_B;
with Circular_B.Deferred;
with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Test_Support;   use Test_Support;

package body Circular_Tests is

   Max_Depth : constant := Circular_A.Max_Depth;

   Chain : Bytes (1 .. 2 * (Max_Depth + 2)) := (others => 1);

   --  Levels values of circular_a nested in each other: a code, then the initial of a circular_b, which is `A` (16#41#)
   --  where another circular_a follows, and 0 after the last one
   procedure Make_Chain (Levels : Positive; Last : out Index) with Pre => Levels <= Max_Depth + 2 is
   begin
      for I in 1 .. Levels loop
         Chain (Index (2 * I - 1)) := 16#50#;
         Chain (Index (2 * I)) := (if I = Levels then 0 else 16#41#);
      end loop;
      Last := Index (2 * Levels);
   end Make_Chain;

   procedure Run is
      --  Two levels: code 16#50#, then a circular_b with initial 16#41#, whose back_ref is a circular_a with the code
      --  16#43#, then a circular_b with the initial 16#4B#, which has none
      Data : constant Bytes (1 .. 4) := (16#50#, 16#41#, 16#43#, 16#4B#);
      S    : Stream := Open (Data);
      V    : Circular_A.T;
   begin
      Group ("examples circular_a and circular_b");
      Circular_A.Parse (V, Data, S, Max_Depth);
      Check (Circular_A.Valid (V) and then Is_EOF (S), "parses all 4 bytes");
      if Circular_A.Valid (V) and then Circular_A.Belongs_To (V, Data) then
         declare
            Two     : constant Circular_B.T := Circular_A.Two (V);
            Back    : Circular_A.T;
            Outcome : Status_Kind;
         begin
            Check (Circular_A.Code (V) = 16#50# and then Circular_B.Initial (Two) = 16#41#, "the first level");
            if Circular_B.Has_Back_Ref (Two) and then Circular_B.Belongs_To (Two, Data) then
               Circular_B.Deferred.Back_Ref (Two, Data, Back, Outcome);
               Check (Outcome = Success and then Circular_A.Valid (Back), "Back_Ref parses the next circular_a");
               if Circular_A.Valid (Back) then
                  Check
                    (Circular_A.Code (Back) = 16#43#
                     and then Circular_B.Initial (Circular_A.Two (Back)) = 16#4B#
                     and then not Circular_B.Has_Back_Ref (Circular_A.Two (Back)),
                     "the second level has no back_ref");
               end if;
            else
               Check (False, "the first circular_b has a back_ref");
            end if;
         end;
      end if;

      Group ("circular depth");
      declare
         Last : Index;
      begin
         --  Max_Depth + 1 values nested in each other are accepted, one more is not
         Make_Chain (Max_Depth + 1, Last);
         declare
            S1 : Stream := Open (Chain (1 .. Last));
            V1 : Circular_A.T;
         begin
            Circular_A.Parse (V1, Chain (1 .. Last), S1, Max_Depth);
            Check (Circular_A.Valid (V1) and then Is_EOF (S1), "Max_Depth + 1 levels are accepted");
         end;
         Make_Chain (Max_Depth + 2, Last);
         declare
            S2 : Stream := Open (Chain (1 .. Last));
            V2 : Circular_A.T;
         begin
            Circular_A.Parse (V2, Chain (1 .. Last), S2, Max_Depth);
            Check (not Circular_A.Valid (V2) and then Status (S2) = Limit_Exceeded, "Max_Depth + 2 levels are refused");
         end;
      end;
   end Run;

end Circular_Tests;
