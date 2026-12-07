with Arithmetic_Bounds_Tests;
with Arithmetic_Tests;
with Bits_Arith_Tests;
with Bits_Tests;
with Byte_Arrays_Tests;
with Decoding_Tests;
with Extras_Tests;
with Float_Arithmetic_Tests;
with Foreign_Tests;
with Processing_Tests;
with Sample_Parser_Tests;
with Streams_Tests;
with Strings_Tests;
with Substreams_Tests;
with Writers_Tests;
with Zlib_Tests;

procedure Tests_Part_1 is
begin
   Decoding_Tests.Run;
   Streams_Tests.Run;
   Bits_Tests.Run;
   Byte_Arrays_Tests.Run;
   Strings_Tests.Run;
   Substreams_Tests.Run;
   Processing_Tests.Run;
   Zlib_Tests.Run;
   Arithmetic_Tests.Run;
   Arithmetic_Bounds_Tests.Run;
   Float_Arithmetic_Tests.Run;
   Bits_Arith_Tests.Run;
   Sample_Parser_Tests.Run;
   Extras_Tests.Run;
   Foreign_Tests.Run;
   Writers_Tests.Run;
end Tests_Part_1;
