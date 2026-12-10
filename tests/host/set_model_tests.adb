with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Kaitai.Writers;
with Set_Model;
with Test_Support;

package body Set_Model_Tests is

   use type Set_Model.Mode_Enum;

   --  magic, version 1, mode 1 (idle), a note (0x1234), low 3, high 10, offset 16, name "ABCD"
   Input : constant Bytes (1 .. 14) :=
     (16#53#, 16#4D#, 1, 1, 1, 16#34#, 16#12#, 16#3A#, 16#10#, 16#00#, 16#41#, 16#42#, 16#43#, 16#44#);

   Changed : constant Bytes (1 .. 14) :=
     (16#53#, 16#4D#, 3, 2, 1, 16#34#, 16#12#, 16#FA#, 16#FE#, 16#FF#, 16#41#, 16#42#, 16#43#, 16#44#);

   --  the same without the note
   Plain : constant Bytes (1 .. 12) :=
     (16#53#, 16#4D#, 1, 1, 0, 16#3A#, 16#10#, 16#00#, 16#41#, 16#42#, 16#43#, 16#44#);

   Target : Bytes (1 .. 32) := (others => 0);

   procedure Run is
      R       : Set_Model.T;
      S       : Stream := Open (Input);
      Written : Length := 0;
   begin
      Test_Support.Group ("Set_Model setters");
      Set_Model.Parse (R, Input, S);
      Test_Support.Check (Set_Model.Valid (R), "the input is parsed");

      if Set_Model.Valid (R) then
         --  what Parse gives satisfies Check, so Write needs nothing more
         Test_Support.Check (Set_Model.Check (R), "a parsed value satisfies Check");

         Set_Model.Set_Version (R, Input, 3);
         Set_Model.Set_Mode (R, Input, Set_Model.Mode_Run);
         Set_Model.Set_Low (R, Input, 15);
         Set_Model.Set_Offset (R, Input, -2);
         Test_Support.Check
           (Set_Model.Version (R) = 3
            and then Set_Model.Mode (R) = Set_Model.Mode_Run
            and then Set_Model.Low (R) = 15
            and then Set_Model.High (R) = 10
            and then Set_Model.Offset (R) = -2,
            "the fields are as set, the others as they were");
         Test_Support.Check (Set_Model.Check (R), "after valid changes Check holds");

         if Set_Model.Check (R) then
            declare
               W : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target);
            begin
               Set_Model.Write (R, Input, Target, W);
               Written := Kaitai.Writers.Pos (W);
               Test_Support.Check (Kaitai.Writers.OK (W) and then Written = 14, "the changed value is written");
            end;
         end if;

         if Written = 14 then
            Test_Support.Check (Target (1 .. 14) = Changed, "the bytes are those of the changed value");

            --  and reading them again gives the value that was set
            declare
               Again : Set_Model.T;
               S2    : Stream := Open (Target (1 .. 14));
            begin
               Set_Model.Parse (Again, Target (1 .. 14), S2);
               Test_Support.Check
                 (Set_Model.Valid (Again)
                  and then Set_Model.Version (Again) = 3
                  and then Set_Model.Mode (Again) = Set_Model.Mode_Run
                  and then Set_Model.Low (Again) = 15
                  and then Set_Model.Offset (Again) = -2
                  and then Set_Model.Note (Again) = 16#1234#,
                  "it reads back as it was set");
            end;
         end if;
      end if;

      Test_Support.Group ("Set_Model Check refuses");
      declare
         Bad : Set_Model.T;
         SB  : Stream := Open (Input);
      begin
         Set_Model.Parse (Bad, Input, SB);
         if Set_Model.Valid (Bad) then
            --  the description accepts versions 1 to 3 only
            Set_Model.Set_Version (Bad, Input, 9);
            Test_Support.Check (not Set_Model.Check (Bad), "a version that valid does not accept");
            --  not the enumeration
            Set_Model.Set_Version (Bad, Input, 2);
            Set_Model.Set_Mode_Value (Bad, Input, 7);
            Test_Support.Check (not Set_Model.Check (Bad), "a number that is not a label of the enumeration");
            Set_Model.Set_Mode_Value (Bad, Input, 2);
            Test_Support.Check (Set_Model.Check (Bad), "and a label again");
            --  the note is there, the flag says it is not
            Set_Model.Set_Has_Note (Bad, Input, 0);
            Test_Support.Check (not Set_Model.Check (Bad), "a flag that disagrees with the note that is there");
            Set_Model.Set_Has_Note (Bad, Input, 5);
            Test_Support.Check (Set_Model.Check (Bad), "and a flag that agrees");
         --  Write requires Check, so a caller that does not test it is not accepted by GNATprove; a test only
         --  shows that the refusal is not a failure of the value as it is

         end if;
      end;

      declare
         Without : Set_Model.T;
         SW      : Stream := Open (Plain);
      begin
         Set_Model.Parse (Without, Plain, SW);
         if Set_Model.Valid (Without) then
            Set_Model.Set_Has_Note (Without, Plain, 1);
            Test_Support.Check (not Set_Model.Check (Without), "a flag for a note that is not there");
            Set_Model.Set_Has_Note (Without, Plain, 0);
            Test_Support.Check (Set_Model.Check (Without), "the flag as it was");
         end if;
      end;
   end Run;

end Set_Model_Tests;
