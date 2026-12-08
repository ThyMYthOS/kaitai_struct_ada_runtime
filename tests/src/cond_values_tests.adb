with Kaitai.Streams; use Kaitai.Streams;
with Kaitai.Types;   use Kaitai.Types;
with Cond_Values;
with Test_Support;   use Test_Support;

package body Cond_Values_Tests is

   --  The bytes of a string, for the comparison with what an accessor wrote
   function Chars (Item : String) return Bytes is
      Result : Bytes (1 .. Length (Item'Length));
   begin
      for I in Result'Range loop
         Result (I) := Byte (Character'Pos (Item (Item'First + Integer (I - 1))));
      end loop;
      return Result;
   end Chars;

   --  sel = 1: the choices take the field and the processed field
   procedure Run_Selected is
      --  name = "Ada!", raw = 1 2 3, key = 15, packed = 10 20 30 xor 15
      Data    : constant Bytes := (1, 65, 100, 97, 33, 1, 2, 3, 15, 5, 27, 17);
      S       : Stream := Open (Data);
      This    : Cond_Values.T;
      Work    : Bytes (3 .. 12) := (others => 0);
      Last    : Length;
      Outcome : Status_Kind;
   begin
      Cond_Values.Parse (This, Data, S);
      Check (Cond_Values.Valid (This), "parses, sel = 1");
      if not Cond_Values.Valid (This) then
         return;
      end if;

      Cond_Values.Title (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Last = 6 and then Work (3 .. Last) = Chars ("Ada!"),
         "a field of the input is chosen over a literal, and copied from Storage'First");
      Check (Cond_Values.Title (This, Data).Size = 4, "the function returns a Text of the chosen value");
      Check (Cond_Values.Title_Length (This, Data) = 4, "the length of the chosen field, without a copy");
      Check (Cond_Values.Title_Is_Ada (This, Data), "the chosen field is compared with a literal where it is");

      Cond_Values.Shown (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Work (3 .. Last) = Chars ("Ada!"),
         "a field of the input is chosen over a value that is made");

      Cond_Values.Chosen (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Last = 5 and then Work (3 .. Last) = (10, 20, 30),
         "processed bytes are chosen over plain bytes: the processing is done in the Storage");
      Check (Cond_Values.Chosen_First_Field (This, Data) = 10, "the first byte of the processed bytes");
      Check (Cond_Values.Has_Chosen_First (This, Data), "the first byte exists");
      Check (Cond_Values.Chosen (This, Data).Size = 3, "the Text of processed bytes");
      Check
        (Cond_Values.Fixed (This, Data) = (First => 6, Last => 8),
         "a condition that is a constant chooses its branch when the code is generated");

      Cond_Values.Chosen (This, Data, Work (3 .. 4), Last, Outcome);
      Check (Outcome = Capacity_Exceeded, "a Storage that is too small is reported");
   end Run_Selected;

   --  sel = 0: the choices take the literal, the made value and the plain bytes
   procedure Run_Other is
      Data    : constant Bytes := (0, 65, 100, 97, 33, 1, 2, 3, 15, 5, 27, 17);
      S       : Stream := Open (Data);
      This    : Cond_Values.T;
      Work    : Bytes (1 .. 10) := (others => 0);
      Last    : Length;
      Outcome : Status_Kind;
   begin
      Cond_Values.Parse (This, Data, S);
      Check (Cond_Values.Valid (This), "parses, sel = 0");
      if not Cond_Values.Valid (This) then
         return;
      end if;

      Cond_Values.Title (This, Data, Work, Last, Outcome);
      Check (Outcome = Success and then Last = 4 and then Work (1 .. Last) = Chars ("none"), "the literal is chosen");
      Check (Cond_Values.Title_Length (This, Data) = 4, "the length of the literal");
      Check (not Cond_Values.Title_Is_Ada (This, Data), "the literal is not the name");

      Cond_Values.Shown (This, Data, Work, Last, Outcome);
      Check (Outcome = Success and then Work (1 .. Last) = Chars ("#0"), "the value that is made is chosen");

      Cond_Values.Chosen (This, Data, Work, Last, Outcome);
      Check
        (Outcome = Success and then Last = 3 and then Work (1 .. Last) = (1, 2, 3),
         "plain bytes are chosen: nothing is processed");
      Check (Cond_Values.Chosen_First_Field (This, Data) = 1, "the first byte of the plain bytes");
   end Run_Other;

   procedure Run is
   begin
      Group ("examples cond_values");
      Run_Selected;
      Run_Other;
   end Run;

end Cond_Values_Tests;
