--  Test program for a microcontroller: part 2 of the tests.  See
--  Target_Tests_1.

with Ada.Text_IO;
with Test_Support;
with Tests_Part_2;

procedure Target_Tests_2 is
begin
   Tests_Part_2;
   Test_Support.Summary;
   Ada.Text_IO.Put_Line ("DONE");
   loop
      null;
   end loop;
end Target_Tests_2;
