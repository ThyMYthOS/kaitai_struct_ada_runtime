--  Test program for a microcontroller: part 1 of the tests.  There is nowhere
--  to return to, so it prints DONE and stops; the result is the line before
--  that.

with Ada.Text_IO;
with Test_Support;
with Tests_Part_1;

procedure Target_Tests_1 is
begin
   Tests_Part_1;
   Test_Support.Summary;
   Ada.Text_IO.Put_Line ("DONE");
   loop
      null;
   end loop;
end Target_Tests_1;
