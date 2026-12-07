with Composing_Tests;
with Examples_Tests;
with Float_Array_Tests;
with Process_Cycle_Tests;
with Seek_Tests;
with Shared_Header_Tests;
with Texts_Tests;

procedure Tests_Part_2 is
begin
   Composing_Tests.Run;
   Examples_Tests.Run;
   Float_Array_Tests.Run;
   Process_Cycle_Tests.Run;
   Seek_Tests.Run;
   Shared_Header_Tests.Run;
   Texts_Tests.Run;
end Tests_Part_2;
