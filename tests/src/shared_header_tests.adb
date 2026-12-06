with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Shared_Header;
with Test_Support;   use Test_Support;

package body Shared_Header_Tests is

   procedure Run is
      use Shared_Header;
      --  Kind 7, version 2, length 5
      Data  : constant Bytes (1 .. 3) := (7, 2, 5);
      --  The body is missing
      Short : constant Bytes (1 .. 2) := (7, 2);
      S     : Stream := Open (Data);
      V     : Shared_Header.T;
   begin
      Group ("examples shared_header");
      Parse (V, Data, S);
      Check (Valid (V), "parses the data");
      if Valid (V) then
         Check (Header_Type.Kind (Header (V)) = 7, "the header is read");
         Check
           (Header_Type.Version (Body_Type.Header_Copy (Body_Field (V))) = 2
            and then Header_Type.Kind (Body_Type.Header_Copy (Body_Field (V))) = 7,
            "the body keeps the header that it was given");
         Check (Body_Type.Total (Body_Field (V)) = 7, "the body reads the version from the header");
      end if;

      S := Open (Short);
      Parse (V, Short, S);
      Check (not Valid (V) and then Status (S) = End_Of_Stream, "a record without a body is not valid");
   end Run;

end Shared_Header_Tests;
