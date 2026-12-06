with Casts_Tests;
with Circular_Tests;
with Cut_Chain_Tests;
with Float_Reading_Tests;
with Float_Steps_Tests;
with Late_Instance_Tests;
with Prefixed_Tests;
with Repeat_Bits_Use_Tests;
with Repeat_Elements_Tests;
with Repeat_Instance_Tests;
with Repeat_Process_Tests;
with Repeat_Second_Tests;
with Repeat_Switch_Tests;
with Showcase_Tests;
with String_Table_Tests;
with Tree_Tests;
with Write_Model_Tests;

procedure Tests_Part_3 is
begin
   Prefixed_Tests.Run;
   Showcase_Tests.Run;
   Write_Model_Tests.Run;
   Casts_Tests.Run;
   String_Table_Tests.Run;
   Circular_Tests.Run;
   Cut_Chain_Tests.Run;
   Late_Instance_Tests.Run;
   Float_Reading_Tests.Run;
   Float_Steps_Tests.Run;
   Repeat_Bits_Use_Tests.Run;
   Repeat_Elements_Tests.Run;
   Repeat_Instance_Tests.Run;
   Repeat_Process_Tests.Run;
   Repeat_Second_Tests.Run;
   Repeat_Switch_Tests.Run;
   Tree_Tests.Run;
end Tests_Part_3;
