--  Test program for the development machine.  The exit status tells whether
--  all tests passed.

with Ada.Command_Line;
with All_Tests;
with Circular_Tests;
with Cut_Chain_Tests;
with Bits_Arith_Tests;
with Casts_Tests;
with Shared_Header_Tests;
with String_Table_Tests;
with Files_Tests;
with Late_Instance_Tests;
with Float_Array_Tests;
with Float_Reading_Tests;
with Float_Steps_Tests;
with Repeat_Bits_Use_Tests;
with Repeat_Elements_Tests;
with Repeat_Instance_Tests;
with Repeat_Process_Tests;
with Repeat_Second_Tests;
with Repeat_Switch_Tests;
with Test_Support;
with Tree_Tests;

procedure Tests_Main is
begin
   Bits_Arith_Tests.Run;
   Casts_Tests.Run;
   Shared_Header_Tests.Run;
   String_Table_Tests.Run;
   Circular_Tests.Run;
   Cut_Chain_Tests.Run;
   Files_Tests.Run;
   Late_Instance_Tests.Run;
   Float_Array_Tests.Run;
   Float_Reading_Tests.Run;
   Float_Steps_Tests.Run;
   Repeat_Bits_Use_Tests.Run;
   Repeat_Elements_Tests.Run;
   Repeat_Instance_Tests.Run;
   Repeat_Process_Tests.Run;
   Repeat_Second_Tests.Run;
   Repeat_Switch_Tests.Run;
   Tree_Tests.Run;
   All_Tests;
   if Test_Support.Failures > 0 then
      Ada.Command_Line.Set_Exit_Status (Ada.Command_Line.Failure);
   end if;
end Tests_Main;
