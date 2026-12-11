--  Test program for the development machine.  It runs the parts of the tests
--  that tests/target/ runs on a microcontroller, and the tests that need a
--  file system.  The exit status tells whether all tests passed.

with Ada.Command_Line;
with Build_Model_Tests;
with Files_Tests;
with Set_Model_Tests;
with Test_Support;
with Tests_Part_1;
with Tests_Part_2;
with Tests_Part_3;

procedure Tests_Main is
begin
   Files_Tests.Run;
   Build_Model_Tests.Run;
   Set_Model_Tests.Run;
   Tests_Part_1;
   Tests_Part_2;
   Tests_Part_3;
   Test_Support.Summary;
   if Test_Support.Failures > 0 then
      Ada.Command_Line.Set_Exit_Status (Ada.Command_Line.Failure);
   end if;
end Tests_Main;
