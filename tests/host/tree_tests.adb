with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Kaitai.Writers;
with Test_Support;   use Test_Support;
with Tree;

package body Tree_Tests is

   Max_Length : constant := 3 * (Tree.Max_Depth + 2) + 4;

   Chain : Bytes (1 .. Max_Length) := (others => 1);

   --  Directories nested in each other, Levels of them: each has one entry that is a directory, the innermost has
   --  none. After them comes a link that has no tail.
   procedure Dir_Chain (Levels : Positive; Last : out Index) with Pre => Levels <= Tree.Max_Depth + 2 is
   begin
      Chain := (others => 1);
      Last := Index (3 * (Levels - 1) + 1);
      Chain (Last) := 0;
      Chain (Last + 1) := 7;
      Chain (Last + 2) := 0;
      Last := Last + 2;
   end Dir_Chain;

   --  An empty directory, then Levels links, each with a tail that has the next one, the last one with none
   procedure Link_Chain (Levels : Positive; Last : out Index) with Pre => Levels <= Tree.Max_Depth + 2 is
   begin
      Chain := (others => 1);
      Chain (1) := 0;
      Last := Index (2 * Levels + 1);
      Chain (Last) := 0;
   end Link_Chain;

   procedure Run is
      use Tree;
      --  The root directory has two entries: a file with the name 5, and a directory with the name 6 that holds one
      --  entry, a file with the name 7. Then comes a link with the value 9, whose tail has a link with the value 8
      --  that has no tail.
      Data : constant Bytes (1 .. 12) := (2, 0, 5, 1, 6, 1, 0, 7, 9, 1, 8, 0);
      S    : Stream := Open (Data);
      V    : Tree.T;
   begin
      Group ("examples tree");
      Parse (V, Data, S);
      Check (Valid (V) and then Is_EOF (S), "parses all 12 bytes");
      if Valid (V) and then Belongs_To (V, Data) then
         declare
            Root  : constant Dir_Type.T := Tree.Root (V);
            Pos   : Deferred.Dir_Entries_Cursor := Deferred.Dir_Entries_First (Root);
            First : Entry_Type.T;
            Next  : Entry_Type.T;
            Count : Natural := 0;
         begin
            Check (Dir_Type.Num_Entries (Root) = 2 and then Dir_Type.Entries_Count (Root) = 2, "two entries");
            if Dir_Type.Belongs_To (Root, Data) and then Deferred.Dir_Entries_Belongs_To (Pos, Data) then
               while Deferred.Dir_Entries_Has_Element (Pos) and then Count < 5 loop
                  pragma Loop_Invariant (Deferred.Dir_Entries_Belongs_To (Pos, Data));
                  Deferred.Dir_Entries_Next (Root, Data, Pos, Next);
                  exit when not Entry_Type.Valid (Next);
                  Count := Count + 1;
                  if Count = 1 then
                     First := Next;
                  end if;
               end loop;
               Check (Count = 2, "the elements are parsed one after the other");
               Check
                 (Entry_Type.Valid (First)
                  and then Entry_Type.Kind (First) = 0
                  and then Entry_Type.Name (First) = 5
                  and then not Entry_Type.Has_Sub (First),
                  "the first entry is a file");
               if Entry_Type.Valid (Next) and then Entry_Type.Has_Sub (Next) then
                  declare
                     Sub   : constant Dir_Type.T := Entry_Type.Sub (Next);
                     Inner : Entry_Type.T;
                  begin
                     Check (Entry_Type.Name (Next) = 6, "the second entry is a directory with the name 6");
                     Check (Dir_Type.Entries_Count (Sub) = 1, "it holds one entry");
                     if Dir_Type.Belongs_To (Sub, Data) and then Dir_Type.Entries_Count (Sub) = 1 then
                        Deferred.Dir_Get_Entries (Sub, Data, 0, Inner);
                        Check
                          (Entry_Type.Valid (Inner)
                           and then Entry_Type.Name (Inner) = 7
                           and then not Entry_Type.Has_Sub (Inner),
                           "Dir_Get_Entries finds the entry in it");
                     end if;
                  end;
               else
                  Check (False, "the second entry is a directory");
               end if;
            else
               Check (False, "the cursor lies in the buffer");
            end if;
         end;
         declare
            Head    : constant Link_Type.T := Tree.First (V);
            Tail    : constant Tail_Type.T := Link_Type.Tail (Head);
            Rest    : Link_Type.T;
            Outcome : Status_Kind;
         begin
            Check (Link_Type.Value (Head) = 9 and then Tail_Type.More (Tail) = 1, "the first link has a tail");
            if Tail_Type.Has_Next (Tail) and then Tail_Type.Belongs_To (Tail, Data) then
               Deferred.Tail_Next (Tail, Data, Rest, Outcome);
               Check (Outcome = Success and then Link_Type.Valid (Rest), "Tail_Next parses the next link");
               if Link_Type.Valid (Rest) then
                  Check
                    (Link_Type.Value (Rest) = 8 and then not Tail_Type.Has_Next (Link_Type.Tail (Rest)),
                     "the next link has the value 8 and no tail");
               end if;
            else
               Check (False, "the tail has a next link");
            end if;
         end;
      end if;

      Group ("tree depth");
      declare
         Last : Index;
      begin
         --  Max_Depth + 1 values nested in each other are accepted, one more is not: each nesting costs a level
         Dir_Chain (Max_Depth + 1, Last);
         declare
            S1 : Stream := Open (Chain (1 .. Last));
            V1 : Tree.T;
         begin
            Parse (V1, Chain (1 .. Last), S1);
            Check (Valid (V1) and then Is_EOF (S1), "Max_Depth + 1 directories are accepted");
         end;
         Dir_Chain (Max_Depth + 2, Last);
         declare
            S2 : Stream := Open (Chain (1 .. Last));
            V2 : Tree.T;
         begin
            Parse (V2, Chain (1 .. Last), S2);
            Check (not Valid (V2) and then Status (S2) = Limit_Exceeded, "Max_Depth + 2 directories are refused");
         end;
         Link_Chain (Max_Depth + 1, Last);
         declare
            S3 : Stream := Open (Chain (1 .. Last));
            V3 : Tree.T;
         begin
            Parse (V3, Chain (1 .. Last), S3);
            Check (Valid (V3) and then Is_EOF (S3), "Max_Depth + 1 links are accepted");
         end;
         Link_Chain (Max_Depth + 2, Last);
         declare
            S4 : Stream := Open (Chain (1 .. Last));
            V4 : Tree.T;
         begin
            Parse (V4, Chain (1 .. Last), S4);
            Check (not Valid (V4) and then Status (S4) = Limit_Exceeded, "Max_Depth + 2 links are refused");
         end;
      end;

      Group ("tree huge count");
      declare
         --  255 entries and no data for them: Parse stops at the first
         Tiny : constant Bytes (1 .. 1) := (1 => 255);
         S5   : Stream := Open (Tiny);
         V5   : Tree.T;
      begin
         Parse (V5, Tiny, S5);
         Check (not Valid (V5) and then Status (S5) = End_Of_Stream, "a count of 255 with no entry fails at the first");
      end;

      Group ("tree write");
      declare
         Data   : constant Bytes (1 .. 12) := (2, 0, 5, 1, 6, 1, 0, 7, 9, 1, 8, 0);
         S      : Stream := Open (Data);
         V      : Tree.T;
         Target : Bytes (1 .. 40) := (others => 99);
         W      : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target);
      begin
         Parse (V, Data, S);
         if Valid (V) and then Belongs_To (V, Data) then
            Write (V, Data, Target, W);
            Check
              (Kaitai.Writers.OK (W) and then Size (Kaitai.Writers.Written (W)) = 12 and then Target (1 .. 12) = Data,
               "the value is written again, bytes equal (late repetition, late field)");
            declare
               Short : Bytes (1 .. 7) := (others => 99);
               W2    : Kaitai.Writers.Writer := Kaitai.Writers.Open (Short);
            begin
               Write (V, Data, Short, W2);
               Check
                 (not Kaitai.Writers.OK (W2) and then Kaitai.Writers.Status (W2) = Capacity_Exceeded,
                  "a target without room is Capacity_Exceeded");
            end;
            declare
               Root  : constant Dir_Type.T := Tree.Root (V);
               Out_1 : Bytes (1 .. 40) := (others => 99);
               W3    : Kaitai.Writers.Writer := Kaitai.Writers.Open (Out_1);
               Out_2 : Bytes (1 .. 40) := (others => 99);
               W4    : Kaitai.Writers.Writer := Kaitai.Writers.Open (Out_2);
            begin
               --  Each nesting costs a level, as in Parse: the root has entries, which need one, and the directory
               --  inside one of them needs another
               Deferred.Dir_Write (Root, Data, Out_1, W3, 0);
               Check
                 (not Kaitai.Writers.OK (W3) and then Kaitai.Writers.Status (W3) = Limit_Exceeded,
                  "Depth 0 is not enough for the entries of the root");
               Deferred.Dir_Write (Root, Data, Out_2, W4, 2);
               Check (Kaitai.Writers.OK (W4) and then Size (Kaitai.Writers.Written (W4)) = 8, "Depth 2 is enough");
            end;
         else
            Check (False, "parses for Write");
         end if;
      end;
      declare
         Last   : Index;
         Target : Bytes (1 .. Max_Length + 8) := (others => 99);
      begin
         --  the deepest nesting that Parse accepts is written, and written the same
         Dir_Chain (Tree.Max_Depth + 1, Last);
         declare
            D  : constant Bytes := Chain (1 .. Last);
            S1 : Stream := Open (D);
            V1 : Tree.T;
            W1 : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target);
         begin
            Parse (V1, D, S1);
            if Valid (V1) and then Belongs_To (V1, D) then
               Write (V1, D, Target, W1);
               Check
                 (Kaitai.Writers.OK (W1)
                  and then Size (Kaitai.Writers.Written (W1)) = D'Length
                  and then Target (1 .. D'Length) = D,
                  "Max_Depth + 1 directories are written again");
            else
               Check (False, "Max_Depth + 1 directories parse");
            end if;
         end;
         Link_Chain (Tree.Max_Depth + 1, Last);
         declare
            D  : constant Bytes := Chain (1 .. Last);
            S1 : Stream := Open (D);
            V1 : Tree.T;
            W1 : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target);
         begin
            Parse (V1, D, S1);
            if Valid (V1) and then Belongs_To (V1, D) then
               Write (V1, D, Target, W1);
               Check
                 (Kaitai.Writers.OK (W1)
                  and then Size (Kaitai.Writers.Written (W1)) = D'Length
                  and then Target (1 .. D'Length) = D,
                  "Max_Depth + 1 links are written again");
            else
               Check (False, "Max_Depth + 1 links parse");
            end if;
         end;
      end;
   end Run;

end Tree_Tests;
