with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Late_Instance;  use Late_Instance;
with Test_Support;   use Test_Support;

package body Late_Instance_Tests is

   procedure Run is
      --  A record with tag 1 and the instance at position 3, a block with k 7 and a record with tag 2, which has no
      --  instance
      Data : constant Bytes (1 .. 6) := (1, 3, 0, 7, 2, 0);
      S    : Stream := Open (Data);
      V    : Late_Instance.T;
   begin
      Group ("example late_instance");
      Parse (V, Data, S);
      Check (Valid (V) and then not Is_EOF (S), "parses the record and leaves the instance");
      if Valid (V) and then Belongs_To (V, Data) then
         declare
            Head    : constant Record_Type.T := Late_Instance.Head (V);
            Block   : Block_Type.T;
            Outcome : Status_Kind;
         begin
            Check (Record_Type.Has_Far (Head), "the record has the instance, since ofs is not 0");
            Deferred.Record_Far (Head, Data, Block, Outcome);
            Check (Outcome = Success and then Block_Type.Valid (Block), "the instance is parsed at position 3");
            if Outcome = Success then
               Check (Block_Type.K (Block) = 7, "its k is 7");
               Check
                 (Record_Type.Tag (Block_Type.Back (Block)) = 2
                  and then not Record_Type.Has_Far (Block_Type.Back (Block)),
                  "its record has tag 2 and no instance");
            end if;
         end;
      end if;

      declare
         Beyond  : constant Bytes (1 .. 2) := (1, 9);
         S2      : Stream := Open (Beyond);
         R       : Record_Type.T;
         Block   : Block_Type.T;
         Outcome : Status_Kind;
      begin
         Record_Type.Parse (R, Beyond, S2, Max_Depth);
         Check (Record_Type.Valid (R), "a position beyond the data is no error of Parse");
         if Record_Type.Valid (R) and then Record_Type.Has_Far (R) then
            Deferred.Record_Far (R, Beyond, Block, Outcome);
            Check
              (Outcome /= Success and then not Block_Type.Valid (Block), "the instance at a position beyond the data");
         end if;
      end;

      declare
         S3      : Stream := Open (Data);
         R       : Record_Type.T;
         Block   : Block_Type.T;
         Outcome : Status_Kind;
      begin
         Record_Type.Parse (R, Data, S3, 0);
         Check (Record_Type.Valid (R), "Depth 0 does not stop Parse of a record");
         if Record_Type.Valid (R) and then Record_Type.Has_Far (R) then
            Deferred.Record_Far (R, Data, Block, Outcome);
            Check (Outcome = Limit_Exceeded and then not Block_Type.Valid (Block), "Depth 0 refuses the instance");
         end if;
      end;
   end Run;

end Late_Instance_Tests;
