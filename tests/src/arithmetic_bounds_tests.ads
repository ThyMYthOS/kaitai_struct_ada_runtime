--  Tests of the bounds that Kaitai.Arithmetic states for Bit_And, Bit_Or, Bit_Xor and Bit_Shift_Right.  The provers
--  use them for the expressions of generated code, so they must hold for every operand, not only for the ones that
--  generated code happens to pass.

package Arithmetic_Bounds_Tests is

   procedure Run;

end Arithmetic_Bounds_Tests;
