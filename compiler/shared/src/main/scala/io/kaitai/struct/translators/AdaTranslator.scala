package io.kaitai.struct.translators

import io.kaitai.struct.ClassTypeProvider
import io.kaitai.struct.datatype.{BigEndian, DataType, LittleEndian}
import io.kaitai.struct.datatype.DataType._
import io.kaitai.struct.exprlang.Ast
import io.kaitai.struct.format._

/**
  * Raised for everything the Ada backend cannot express. The class compiler
  * adds the path of the attribute and turns it into a compilation error.
  */
class AdaUnsupported(msg: String) extends RuntimeException(msg)

/** The Kaitai type of a translated expression, as far as the Ada backend tells types apart. */
sealed trait VT
case object VInt extends VT
/** A floating-point number; the translation is an `F64` */
case object VFloat extends VT
case object VBool extends VT
case class VEnum(spec: EnumSpec) extends VT
/** A slice of the buffer */
case object VBytes extends VT
case class VBytesLit(bytes: Seq[Int]) extends VT
case class VStr(encoding: String) extends VT
case class VStrLit(s: String) extends VT
/** An integer literal above the largest S64 and below 2**64; it exists only as an operand of a comparison */
case class VU64Lit(n: BigInt) extends VT
case class VUser(cs: ClassSpec) extends VT
/** The number of elements of a repetition; `code` of the translation is that number as S64 */
case object VArray extends VT
case object VStream extends VT
/** `_root._io` */
case object VRootStream extends VT

/**
  * A piece of a value that is made (see "Made bytes and strings" of docs/codegen.md). The codes are Ada expressions
  * of the place where the value is used.
  */
sealed trait MP
/** Bytes that are known when the code is generated; `chars` is the number of characters if they are a string */
case class MLit(bytes: List[Int], chars: Int) extends MP
/** A slice of the buffer: its code, the encoding (normalised) if it is a string, and the most bytes it can have */
case class MSlice(code: String, enc: String, bound: Option[Int]) extends MP
/** `.to_s` of an integer, whose value is in `lo .. hi`: the decimal digits, a minus sign in front if it is negative */
case class MInt(code: String, lo: BigInt, hi: BigInt) extends MP
/** One byte, the value of an integer in `lo .. hi` that lies in 0 .. 255 where the value is defined */
case class MByte(code: String, lo: BigInt, hi: BigInt) extends MP
/** The characters (or the bytes, if `bytewise`) of the parts in the opposite order */
case class MRev(parts: List[MP], bytewise: Boolean) extends MP
/**
  * The characters of the parts that `substring (from, to)` selects (Kaitai.Strings.Substring, in the encoding `enc`
  * that the parts have it). `from` and `to` are codes of S64, the two leaves that follow those of the parts.
  */
case class MSub(parts: List[MP], from: String, to: String, enc: String) extends MP
/** The parts of `a` if the condition holds, those of `b` if not */
case class MCond(cond: String, a: List[MP], b: List[MP]) extends MP
/**
  * The bytes of a field with `process`, as the processing gives them, which is as many as the field has. `op` is `xor1`
  * (a key that is an integer in `key`, a leaf), `xor1c` (the integer in `lit.head`), `xorn` (the bytes of `lit` are
  * the key), `rol` and `ror` (the amount in `key`, a leaf) or `rotc` (the amount, to the left, in `lit.head`).
  */
case class MProc(code: String, bound: Option[Int], op: String, key: String, lit: List[Int]) extends MP

/** A leaf of a made value, in the order in which the parts are made */
case class MLeaf(kind: Char, code: String, lo: BigInt, hi: BigInt, bound: Int, path: List[String])

/**
  * Bytes or a string that the input does not hold: put together from parts. `enc` is the encoding of a string
  * ("ASCII" where it has no character beyond ASCII, whatever the encoding of the parts).
  */
case class Made(parts: List[MP], isStr: Boolean, enc: String) {
  def bound: Option[Int] = Made.bound(parts)
  def hasSlices: Boolean = Made.hasSlices(parts)
  def leaves: List[MLeaf] = Made.leaves(parts, Nil)
}

object Made {
  def bound(parts: List[MP]): Option[Int] =
    parts.foldLeft(Option(0)) { (acc, p) => for (a <- acc; b <- boundOf(p)) yield a + b }

  /** The fewest bytes that the parts make */
  def minSize(parts: List[MP]): Int = parts.map {
    case MLit(b, _) => b.size
    case _: MSlice => 0
    case _: MInt => 1
    case _: MByte => 1
    case MRev(ps, _) => minSize(ps)
    case _: MSub => 0
    case MCond(_, a, b) => math.min(minSize(a), minSize(b))
    case _: MProc => 0
  }.sum

  def boundOf(p: MP): Option[Int] = p match {
    case MLit(b, _) => Some(b.size)
    case MSlice(_, _, b) => b
    case MInt(_, lo, hi) => Some(math.max(lo.toString.length, hi.toString.length))
    case MByte(_, _, _) => Some(1)
    case MRev(ps, _) => bound(ps)
    case MSub(ps, _, _, _) => bound(ps)
    case MCond(_, a, b) => for (x <- bound(a); y <- bound(b)) yield math.max(x, y)
    case MProc(_, b, _, _, _) => b
  }

  def hasSlices(parts: List[MP]): Boolean = parts.exists {
    case _: MSlice => true
    case _: MProc => true
    case MRev(ps, _) => hasSlices(ps)
    case MSub(ps, _, _, _) => hasSlices(ps)
    case MCond(_, a, b) => hasSlices(a) || hasSlices(b)
    case _ => false
  }

  /** The leaves in the order in which the parts are made; `path` holds the conditions under which the parts are made */
  def leaves(parts: List[MP], path: List[String]): List[MLeaf] = parts.flatMap {
    case MSlice(c, _, b) => List(MLeaf('S', c, 0, 0, b.getOrElse(Int.MaxValue), path))
    case MInt(c, lo, hi) => List(MLeaf('I', c, lo, hi, 0, path))
    case MByte(c, lo, hi) => List(MLeaf('B', c, lo, hi, 0, path))
    case MRev(ps, _) => leaves(ps, path)
    case MSub(ps, f, t, _) => leaves(ps, path) ++ List(MLeaf('A', f, 0, 0, 0, path), MLeaf('A', t, 0, 0, 0, path))
    case MCond(c, a, b) => List(MLeaf('C', c, 0, 0, 0, path)) ++ leaves(a, path :+ c) ++ leaves(b, path :+ s"not ($c)")
    case MProc(c, b, op, key, _) =>
      MLeaf('S', c, 0, 0, b.getOrElse(Int.MaxValue), path) ::
        (op match {
          case "xor1" => List(MLeaf('B', key, 0, 255, 0, path))
          case "rol" | "ror" => List(MLeaf('A', key, 0, 0, 0, path))
          case _ => Nil
        })
    case _: MLit => Nil
  }

  /** The parts with neighbouring literals joined and empty ones left out */
  def simplify(parts: List[MP]): List[MP] = {
    val ps = parts.map {
      case MRev(x, bw) => MRev(simplify(x), bw)
      case MSub(x, f, t, e) => MSub(simplify(x), f, t, e)
      case MCond(c, a, b) => MCond(c, simplify(a), simplify(b))
      case other => other
    }
    ps.foldLeft(List[MP]()) {
      case (acc, MLit(b, _)) if b.isEmpty => acc
      case (MLit(a, ca) :: rest, MLit(b, cb)) => MLit(a ++ b, ca + cb) :: rest
      case (acc, p) => p :: acc
    }.reverse
  }

  /** A description of the parts without the codes of the leaves: parts that look the same are made by the same function */
  def shape(parts: List[MP]): String = parts.map {
    case MLit(b, c) => s"L${b.mkString(",")}/$c"
    case MSlice(_, e, b) => s"S$e/${b.getOrElse(-1)}"
    case MInt(_, lo, hi) => s"I$lo..$hi"
    case MByte(_, lo, hi) => s"B$lo..$hi"
    case MRev(ps, bw) => s"R${if (bw) "b" else "c"}(${shape(ps)})"
    case MSub(ps, _, _, e) => s"U$e(${shape(ps)})"
    case MCond(_, a, b) => s"C(${shape(a)}|${shape(b)})"
    case MProc(_, b, op, _, lit) => s"P$op/${b.getOrElse(-1)}/${lit.mkString(",")}"
  }.mkString(";")
}

/** The bytes of a field with `process` as a branch of a conditional expression, which makes them where the choice is made */
case class VProc(part: MProc) extends VT

/** A field of a user type with `process`, as a branch of a conditional expression: its accessor undoes the processing */
case class VProcUser(cs: ClassSpec, name: String) extends VT

/** A choice, by the condition `cond`, between two values of the user type `cs`, of which one comes from a processed field */
case class VCondUser(cs: ClassSpec, cond: String, a: ATr, b: ATr) extends VT

/** A made value; the code of the translation is the call of the function that makes it, or empty if it has no static bound */
case class VMade(m: Made) extends VT

/**
  * Result of the translation of an expression: Ada code, the conditions
  * under which it is defined in evaluation order, and what is known about
  * its value.
  *
  * `prec` is 0 for an atom, 1 for an additive expression, 2 for a
  * relation, 3 for `and then`/`or else`, 4 for something that needs
  * parentheses in any context.
  */
case class ATr(
  code: String,
  prec: Int,
  guards: List[String],
  vt: VT,
  lo: BigInt = AdaTranslator.S64Min,
  hi: BigInt = AdaTranslator.S64Max,
  /** the value as stored, without conversion to S64: code and Ada type */
  native: Option[(String, String)] = None,
  usesBuffer: Boolean = false,
  /** the value is the result of an unconverted use of a component of the current type */
  isLiteral: Boolean = false,
  /** a float: an upper bound of its magnitude (it is finite, so never above the largest F64) */
  mag: Double = Double.MaxValue,
  /** a float literal: its value */
  flit: Option[Double] = None,
  /** bytes or a string that is known when the code is generated and is a constant of the package: its name */
  constName: Option[String] = None,
  /** a slice that is a field of the current type: the field (`hi` is the most bytes that it can have) */
  member: Option[AttrSpec] = None,
  /** the fields that the slices of a conditional expression between slices are, whose size a made value of it needs bounded */
  members: List[AttrSpec] = Nil
) {
  def atom: String = if (prec == 0) code else s"($code)"
}

/** What the translator needs to know from the class compiler. */
trait AdaTranslatorEnv {
  /** Ada name of a field, instance or parameter */
  def memberName(cs: ClassSpec, id: Identifier): String
  /** The name of a member without the suffix that avoids reserved words; derived names are built from it */
  def memberBase(id: Identifier): String
  /** Name of the function that tells whether an optional member exists */
  def presenceName(cs: ClassSpec, id: Identifier): String
  /** Ada name of the package of a type, as written from inside the package tree */
  def packageOf(cs: ClassSpec): String
  /** True if the value instance has a function `Has_X`, that is, is not always defined */
  def valueInstanceHasGuard(cs: ClassSpec, inst: ValueInstanceSpec): Boolean
  /** Ada name of the type of the enumeration */
  def enumTypeName(spec: EnumSpec): String
  /** The encoding of a string, as the Ada library names it */
  def encodingName(enc: String, path: List[String]): String
  /** True if the value instance function needs the buffer as a parameter */
  def valueInstanceUsesBuffer(cs: ClassSpec, inst: ValueInstanceSpec): Boolean
  /** True if the value instance is an integer literal that does not fit S64, which makes it a U64 that no expression can use */
  def valueInstanceIsU64(cs: ClassSpec, inst: ValueInstanceSpec): Boolean
  /** True if the field is stored in the record (it is not a `contents` field) */
  def isStored(attr: AttrLikeSpec): Boolean
  /**
    * What `e` stands for in class `cs` if it is a reference to the parent or the root: the name of
    * the component of the record that holds the value and its type (`Left`), or an expression of
    * `cs` itself that means the same (`Right`).
    */
  def outsideRef(cs: ClassSpec, e: Ast.expr): Option[Either[(String, DataType), Ast.expr]]
  /**
    * None if `Parse` of `cs` parses the instance once, where an expression of the `seq` first needs it, and keeps it in
    * the record, so that expressions can use it as they use a field; otherwise why not.
    */
  def instanceNotKept(cs: ClassSpec, inst: ParseInstanceSpec): Option[String]
  /**
    * None if `Parse` of `cs` keeps an element of the repeated field `a` (which `Parse` goes over without keeping the
    * elements) in the record: the first (key 0), the last (key -1) or the one with the number `key`, a constant of an
    * expression; otherwise why not.
    */
  def keptElement(cs: ClassSpec, a: AttrSpec, key: Int): Option[String]
  /**
    * The name that the variant of the switch `st` has for its case of the type `target` (`Is_<name>`, `As_<name>`), or
    * why the switch has no single such case.
    */
  def switchVariant(st: SwitchType, target: ClassSpec): Either[String, String]
  /** The class of a parameter that the type keeps as a whole value (a copy), if it does */
  def wholeParamClass(cs: ClassSpec, p: ParamDefSpec): Option[ClassSpec]
  /**
    * The name of the constant of the package of `cs` that holds the bytes (a string in UTF-8) of the value instance, if
    * the value of the instance is bytes or a string that is known when the code is generated.
    */
  def constantName(cs: ClassSpec, inst: ValueInstanceSpec): Option[String]
  /**
    * The call of the function of the current type that makes `m`, given the codes of its leaves as arguments (the
    * buffer first, if `m` has slices); `m` has a static bound.
    */
  def madeCall(m: Made, buffer: String): String
  /** Why the accessor of the field `a` of `cs`, which has `process` and a user type, cannot be called from the accessor of a value instance, if so */
  def processedUserNotSupported(cs: ClassSpec, a: AttrSpec): Option[String]
  /** Says that `Valid` of the type `cs` is to state the most bytes that the field `a` can have, which a made value needs */
  def requireSizeBound(cs: ClassSpec, a: AttrSpec): Unit
}

object AdaTranslator {
  /** Encodings with characters of several bytes for which the library has no decoder */
  val MultiByte: Set[String] = Set("SHIFT_JIS", "BIG5", "EUC-KR", "EUC-JP", "GBK", "GB2312", "GB18030")

  /** Encodings in which equal strings are equal bytes also across the two */
  val AsciiOrUtf8: Set[String] = Set("ASCII", "US-ASCII", "UTF-8")

  /** The most bytes of a made value for which the code makes it as a `Kaitai.Texts.Text`, a value of that size on the stack */
  val TextLimit = 1024

  /** The encodings of one byte per character that have ASCII as a subset, so that ASCII text can be joined to them as bytes */
  def asciiCompatible(enc: String): Boolean = {
    val e = enc.toUpperCase
    e == "ASCII" || e == "UTF-8" || singleByteAscii(e)
  }
  def singleByteAscii(enc: String): Boolean =
    enc.toUpperCase.matches("ISO-?8859-\\d+|LATIN-?\\d|ISO_8859-\\d+|WINDOWS-?125\\d|CP125\\d|IBM437|CP437|IBM850|CP850|IBM852|IBM866|KOI8-[RU]")

  val S64Min: BigInt = -(BigInt(1) << 63)
  val S64Max: BigInt = (BigInt(1) << 63) - 1
  val U64Max: BigInt = (BigInt(1) << 64) - 1
  val U32Max: BigInt = (BigInt(1) << 32) - 1
  /** Largest magnitude of both operands for which Kaitai.Float_Arithmetic.Add_OK holds without a question: 2**1022 */
  val FloatAddLimit: Double = math.pow(2, 1022)
  /**
    * Largest magnitude of both operands for which Multiply is not asked about: 2**200. Multiply_OK holds up to 2**500, but
    * the prover shows from the types alone that a product is defined only as long as the operands are known
    * to be small: the product of two f4 is below 2**256, the next one is asked
    */
  val FloatMulLimit: Double = math.pow(2, 200)
  /**
    * Most operations on floats (`+`, `-`, `*`, `to_i`) in one expression. The translation grows with the square of the
    * number, and so does the proof: of a chain of `f4` that is summed, 7 operations were proved and 11 were not (in the
    * time that the provers have at level 1), of `f8`, which are all asked about, 23 were proved; and a line of more
    * than 32766 characters, which a chain of 32 gives, is not accepted by the compiler of Ada
    */
  val FloatOpLimit: Int = 8
  /** Largest magnitude of an f4 */
  val F32Max: Double = 3.4028234663852886E38
  /** Magnitude below which Truncate_OK holds: 2**63 */
  val TwoTo63: Double = math.pow(2, 63)
  val Half: (BigInt, BigInt) = (-(BigInt(1) << 31), (BigInt(1) << 31) - 1)

  /** The encodings in which the order of the bytes of a string is the order of its characters (code points) */
  def byteOrderIsCharOrder(enc: String): Boolean =
    Set("ASCII", "US-ASCII", "UTF-8", "ISO-8859-1", "ISO8859-1", "LATIN1", "ISO_8859-1").contains(enc.toUpperCase)

  /** Size in bytes of an element that a repetition keeps as one slice */
  def fixedElement(dt: DataType): Option[Int] = dt match {
    case Int1Type(_) => Some(1)
    case IntMultiType(_, w, _) => Some(w.width)
    case FloatMultiType(w, _) => Some(w.width)
    case EnumType(_, _, b) => fixedElement(b)
    case _ => None
  }
  /** Aggregate of bytes, as the translator writes a literal array */
  def aggregate(bytes: Seq[Int]): String =
    if (bytes.isEmpty) "(1 .. 0 => 0)"
    else if (bytes.size == 1) f"(1 => 16#${bytes.head}%02X#)"
    else bytes.map(b => f"16#$b%02X#").mkString("(", ", ", ")")

  /** The field is kept as the bytes of the input, because it has `process` */
  def hasProcess(dt: DataType): Boolean = dt match {
    case b: BytesType => b.process.isDefined
    case StrFromBytesType(b, _, _) => b.process.isDefined
    case ut: UserTypeFromBytes => ut.process.isDefined
    case _ => false
  }
  def repeatKind(dt: DataType): String = if (fixedElement(dt).isDefined) "slice" else "cursor"
  def elementSize(dt: DataType): Int = fixedElement(dt).get

  def inS64(lo: BigInt, hi: BigInt): Boolean = lo >= S64Min && hi <= S64Max
  def clip(lo: BigInt, hi: BigInt): (BigInt, BigInt) = (lo.max(S64Min), hi.min(S64Max))
  def inHalf(t: ATr): Boolean = t.lo >= Half._1 && t.hi <= Half._2

  /** Ada type and range of an integer data type */
  def intInfo(dt: DataType): Option[(String, BigInt, BigInt)] = dt match {
    case Int1Type(false) => Some(("U8", 0, 255))
    case Int1Type(true) => Some(("S8", -128, 127))
    case IntMultiType(signed, w, _) =>
      val bits = w.width * 8
      if (signed)
        Some((s"S$bits", -(BigInt(1) << (bits - 1)), (BigInt(1) << (bits - 1)) - 1))
      else
        Some((s"U$bits", BigInt(0), (BigInt(1) << bits) - 1))
    case BitsType(w, _) => Some(("U64", BigInt(0), (BigInt(1) << w) - 1))
    case _ => None
  }
}

/**
  * Translates expressions to Ada. Integer expressions are computed in S64;
  * each use of an operation that can fail adds a condition to `guards`.
  */
class AdaTranslator(val provider: ClassTypeProvider, val env: AdaTranslatorEnv) {
  import AdaTranslator._

  private val typeDetector = new TypeDetector(provider)

  /** Name of the buffer, if there is one in the context */
  var buffer: Option[String] = Some("Buffer")
  /** Name of the stream, if there is one in the context */
  var io: Option[String] = None
  /** The expression is the one of a value instance: `_io` is the stream as `Parse` left it, `This.Io_End` */
  var valueIo: Boolean = false
  /** Codes of values of a user type that are known to be valid */
  var knownValid: Set[String] = Set()
  /** What `_` stands for: Kaitai type and code of the value as stored */
  var iterator: Option[(DataType, String)] = None
  /** The code of `_` has the subtype of the bits of an element of a repetition of bit fields */
  var iteratorTyped: Boolean = false
  /** What `_index` stands for: the code of the number of the element, a `Kaitai.Types.Length` */
  var indexCode: Option[String] = None
  /** The slices of the current record that expressions decode elements from (`This.Sizes`) */
  val sliceUses = scala.collection.mutable.Set[String]()
  /** Set when `_index` was translated */
  var usedIndex: Boolean = false
  /** Value instances being inlined, to find cycles */
  private var inlining: List[String] = Nil
  /** Code that stands for the current record */
  var thisName: String = "This"

  /** A builder reads the fields of nested values that it kept (`B.Hdr_Len` for `hdr.len`) and has no nested value to ask */
  var builderPaths: Boolean = false
  /**
    * True while the expressions of a parse instance are translated: the accessor of an instance is called after the
    * parser has run, so it cannot know where the stream of the type was when the instance is first used
    */
  var inParseInstance: Boolean = false
  /** Codes of the bits of floats that are known to be finite (a validation tests it itself) */
  var finiteKnown: Set[String] = Set()
  /** Types of the library whose operators the generated code uses */
  val ops = scala.collection.mutable.Set[String]()

  private def unsupported(msg: String): Nothing = throw new AdaUnsupported(msg)

  /** True if the expression `e` itself, not one of its parts, is a float: a literal, a float field, a float instance */
  def isFloatNode(e: Ast.expr): Boolean =
    try typeDetector.detectType(e) match {
      case _: FloatType => true
      case _ => false
    } catch {
      case _: Exception => false
    }

  /** The message for an integer literal that expressions cannot take: above the largest S64, or beyond 64 bits */
  private def literalTooBig(n: BigInt): String =
    if (n > S64Max && n <= U64Max)
      s"integer literal $n is above the largest signed 64-bit integer (2**63-1); expressions are computed in signed 64 bits, " +
        "and such a literal is accepted only as an operand of a comparison with an unsigned field (or with another literal)"
    else s"integer literal $n does not fit into 64 bits"

  private def useBuffer(): String = buffer match {
    case Some(b) => b
    case None => unsupported("the expression needs the input buffer, which is not available in a value instance function")
  }

  def conj(gs: List[String]): String = gs.mkString(" and then ")

  def dedupe(gs: List[String]): List[String] = gs.distinct

  private def wrapOp(t: ATr, maxPrec: Int): String =
    if (t.prec <= maxPrec) t.code else s"(${t.code})"

  private def int(code: String, prec: Int, guards: List[String], lo: BigInt, hi: BigInt, ub: Boolean = false, native: Option[(String, String)] = None): ATr = {
    val (l, h) = clip(lo, hi)
    ATr(code, prec, dedupe(guards), VInt, l, h, native, ub)
  }

  private val FA = "Kaitai.Float_Arithmetic."

  private def flt(code: String, prec: Int, guards: List[String], mag: Double, ub: Boolean = false, lit: Option[Double] = None): ATr =
    ATr(code, prec, dedupe(guards), VFloat, usesBuffer = ub, isLiteral = lit.isDefined, mag = math.min(mag, Double.MaxValue), flit = lit)

  /** A float literal of the description as an Ada real literal; one that no F64 holds is an error */
  private def floatLiteral(n: BigDecimal): ATr = {
    val d = n.toDouble
    if (d.isInfinity) unsupported(s"float literal $n, which is beyond the range of a 64-bit float")
    if (d == 0.0 && n != BigDecimal(0)) unsupported(s"float literal $n, which is too small for a 64-bit float")
    val plain = n.bigDecimal.toPlainString
    val text =
      if (plain.length <= 30) (if (plain.contains('.')) plain else plain + ".0")
      else s"${n.bigDecimal.unscaledValue.abs}.0E${-n.bigDecimal.scale}"
    flt(text, 0, Nil, math.abs(d), lit = Some(d))
  }

  /** The value as a float: an integer is converted (see Kaitai.Float_Arithmetic.From_S64) */
  def asFloat(t: ATr): ATr = t.vt match {
    case VFloat => t
    case VInt | VEnum(_) =>
      val m = t.lo.abs.max(t.hi.abs).toDouble
      if (t.isLiteral && t.lo.abs <= (BigInt(1) << 53))
        flt(s"${t.lo}.0", if (t.lo < 0) 1 else 0, Nil, m, lit = Some(t.lo.toDouble))
      else flt(s"${FA}From_S64 (${t.code})", 0, t.guards, m, t.usesBuffer)
    case VU64Lit(n) => unsupported(literalTooBig(n))
    case _ => unsupported("arithmetic on something that is not a number")
  }

  private def isNumber(vt: VT): Boolean = vt match {
    case VInt | VEnum(_) | VFloat => true
    case _ => false
  }

  /** The value of a float of `width` bytes whose bits are `bits`; it is defined only if the float is finite */
  private def floatField(width: Int, bits: String, guards: List[String]): ATr = {
    val g = if (finiteKnown.contains(bits)) guards else guards ++ List(s"Kaitai.Floats.Is_Finite ($bits)")
    if (width == 4) flt(s"${FA}From_F32 (Kaitai.Floats.To_F32 ($bits))", 0, g, F32Max)
    else flt(s"Kaitai.Floats.To_F64 ($bits)", 0, g, Double.MaxValue)
  }

  /** `to_i`: the integer part of a float, defined where it is in S64 */
  private def floatToInt(v: ATr): ATr = {
    if (v.isLiteral && v.flit.isDefined) {
      val n = BigDecimal(v.flit.get).toBigInt
      if (n >= S64Min && n <= S64Max) {
        if (n < 0) ops += "S64"
        return ATr(n.toString, if (n < 0) 1 else 0, Nil, VInt, n, n, isLiteral = true)
      }
      return ATr("0", 0, List("False"), VInt, 0, 0)
    }
    val known = v.mag < TwoTo63
    val m = if (known) BigDecimal(v.mag).toBigInt else S64Max
    val guard = if (known) Nil else List(s"${FA}Truncate_OK (${v.code})")
    val r = int(s"${FA}Truncate (${v.code})", 0, v.guards ++ guard, -m, m, v.usesBuffer)
    limitOps(r)
  }

  /** Rejects an expression with more operations on floats than the proof takes */
  private def limitOps(t: ATr): ATr = {
    val n = "Kaitai\\.Float_Arithmetic\\.(Add|Subtract|Multiply|Truncate) \\(".r.findAllIn(t.code).size
    if (n > FloatOpLimit)
      unsupported(s"an expression with more than $FloatOpLimit operations on floating-point numbers (`+`, `-`, `*`, `to_i`) in one place: " +
        "the proof of a longer chain is not robust, and its translation is too long")
    t
  }

  /** `+`, `-` and `*` where an operand is a float; the operation is asked about only where the magnitudes leave it open */
  private def floatBin(op: Ast.operator, l0: ATr, r0: ATr): ATr = {
    val (l, r) = (asFloat(l0), asFloat(r0))
    val g = l.guards ++ r.guards
    val ub = l.usesBuffer || r.usesBuffer
    op match {
      case Ast.operator.Add | Ast.operator.Sub =>
        val (fn, name) = if (op == Ast.operator.Add) ("Add", "Add_OK") else ("Subtract", "Subtract_OK")
        val ask = !(l.mag <= FloatAddLimit && r.mag <= FloatAddLimit)
        val sum = l.mag + r.mag
        val mag = if (ask) math.min(sum, math.max(math.max(l.mag, r.mag), 2 * FloatAddLimit)) else sum
        limitOps(flt(s"$FA$fn (${l.code}, ${r.code})", 0, g ++ (if (ask) List(s"$FA$name (${l.code}, ${r.code})") else Nil), mag, ub))
      case Ast.operator.Mult =>
        val ask = !(l.mag <= 1.0 || r.mag <= 1.0 || (l.mag <= FloatMulLimit && r.mag <= FloatMulLimit))
        val mag = if (ask) Double.MaxValue else l.mag * r.mag
        limitOps(flt(s"${FA}Multiply (${l.code}, ${r.code})", 0, g ++ (if (ask) List(s"${FA}Multiply_OK (${l.code}, ${r.code})") else Nil), mag, ub))
      case Ast.operator.Div =>
        unsupported("division of floating-point numbers (`/`) is not supported")
      case Ast.operator.Mod =>
        unsupported("`%` of floating-point numbers")
      case _ =>
        unsupported("shift or bit operation on floating-point numbers")
    }
  }

  def translate(e: Ast.expr): ATr = e match {
    case _ if env.outsideRef(provider.nowClass, e).isDefined =>
      env.outsideRef(provider.nowClass, e).get match {
        case Left((comp, dt)) => fromValue(dt, s"$thisName.$comp", Nil)
        case Right(own) => translate(own)
      }
    case Ast.expr.IntNum(n) =>
      if (n < S64Min || n > S64Max)
        unsupported(literalTooBig(n))
      ATr(n.toString, if (n < 0) 1 else 0, Nil, VInt, n, n, isLiteral = true)
    case Ast.expr.Bool(b) =>
      ATr(if (b) "True" else "False", 0, Nil, VBool, isLiteral = true)
    case Ast.expr.Str(s) =>
      ATr(s, 0, Nil, VStrLit(s), isLiteral = true)
    case Ast.expr.FloatNum(n) => floatLiteral(n)
    case Ast.expr.InterpolatedStr(parts) =>
      // an f-string of which every part is a string or an integer that is known when the code is generated is a
      // string of that kind; the others are made from fields
      val ts = parts.map(translate)
      val known = ts.forall { t =>
        t.vt match {
          case VStrLit(_) => true
          case VInt => t.isLiteral && t.guards.isEmpty
          case _ => false
        }
      }
      if (known) {
        val text = ts.map { t =>
          t.vt match {
            case VStrLit(s) => s
            case _ => t.lo.toString
          }
        }.mkString
        guarded(ATr(text, 0, Nil, VStrLit(text), isLiteral = true), ts: _*)
      } else {
        val pe = ts.map { t =>
          t.vt match {
            case VInt if t.isLiteral && t.guards.isEmpty => (List(MLit(t.lo.toString.map(_.toInt).toList, t.lo.toString.length)), "ASCII")
            case VInt => (List(MInt(t.code, t.lo, t.hi)), "ASCII")
            case VStr(_) | VStrLit(_) => strParts(t)
            case VMade(m) if m.isStr => strParts(t)
            case other => unsupported(s"string interpolation of a value that is not a string or an integer ($other)")
          }
        }
        val enc = joinEnc(pe.map(_._2), "an f-string that joins")
        mkMade(pe.flatMap(_._1), true, enc, ts.flatMap(_.guards))
      }
    case Ast.expr.List(elts) =>
      val bytes = elts.map {
        case Ast.expr.IntNum(n) if n >= 0 && n <= 255 => n.toInt
        case _ => unsupported("array literal that is not a list of bytes")
      }
      ATr(aggregate(bytes), 0, Nil, VBytesLit(bytes), isLiteral = true)
    case Ast.expr.EnumByLabel(enumName, label, inType) =>
      val spec = provider.resolveEnum(inType, enumName.name)
      val value = spec.map.collectFirst { case (id, v) if v.name == label.name => id }.getOrElse(
        unsupported(s"unknown enum member ${enumName.name}::${label.name}")
      )
      if (value < S64Min || value > S64Max)
        unsupported(s"enum value $value does not fit into 64 bits")
      ATr(value.toString, if (value < 0) 1 else 0, Nil, VEnum(spec), value, value, isLiteral = true)
    case Ast.expr.EnumById(enumName, id, inType) =>
      val spec = provider.resolveEnum(inType, enumName.name)
      val t = translate(id)
      t.vt match {
        case VInt | VEnum(_) => t.copy(vt = VEnum(spec))
        case _ => unsupported("enum value computed from something that is not an integer")
      }
    case Ast.expr.Name(id) => translateName(id.name)
    case Ast.expr.InternalName(id) => unsupported(s"internal name ${id.humanReadable}")
    case Ast.expr.UnaryOp(Ast.unaryop.Invert, v) => truncated(e, translateUnary(Ast.unaryop.Invert, translate(v)))
    case Ast.expr.UnaryOp(op, v) => translateUnary(op, translate(v))
    case Ast.expr.BinOp(l, Ast.operator.LShift, r) =>
      truncated(e, translateBin(Ast.operator.LShift, translate(l), translate(r)))
    case Ast.expr.BinOp(l, op, r) => translateBin(op, translate(l), translate(r))
    case Ast.expr.Compare(l, op, r) => translateCompare(op, operand(l), operand(r))
    case Ast.expr.BoolOp(op, values) => translateBoolOp(op, values.map(translate))
    case Ast.expr.IfExp(c, a, b) => translateIfExp(translate(c), a, b)
    case Ast.expr.Attribute(value, attr) => translateAttribute(value, attr.name)
    case Ast.expr.Call(func, args) => translateCall(func, args)
    case Ast.expr.Subscript(a, b) => translateSubscript(a, b)
    case Ast.expr.CastToType(v, ty) => translateCast(v, ty)
    case Ast.expr.ByteSizeOfType(t) => sizeOf(t, 8)
    case Ast.expr.BitSizeOfType(t) => sizeOf(t, 1)
  }


  /**
    * An operand of a comparison. Only here an integer, or the value of a label of an enumeration, can be above the
    * largest S64: it is compared with an unsigned 64-bit field in U64. Everywhere else such a value is an error.
    */
  def translateOperand(e: Ast.expr): ATr = operand(e)

  private def operand(e: Ast.expr): ATr = {
    def big(n: BigInt): ATr = ATr(n.toString, 0, Nil, VU64Lit(n), n, n, isLiteral = true)
    e match {
      case Ast.expr.IntNum(n) if n > S64Max && n <= U64Max => big(n)
      case Ast.expr.EnumByLabel(enumName, label, inType) =>
        val spec = provider.resolveEnum(inType, enumName.name)
        spec.map.collectFirst { case (id, v) if v.name == label.name && id > S64Max && id <= U64Max => id } match {
          case Some(v) => big(v)
          case None => translate(e)
        }
      case _ => translate(e)
    }
  }

  /** `a[b]`: a byte of bytes, or an element of a repetition of integers of a fixed size */
  private def translateSubscript(a: Ast.expr, b: Ast.expr): ATr = {
    val cs = provider.nowClass
    a match {
      case _ if repeatedMember(cs, a).isDefined =>
        val m = repeatedMember(cs, a).get
        val id = m.id
        val i = translate(b)
        requireInt(i)
        if (hasProcess(m.dataType)) unsupported(s"field `${id.humanReadable}` has `process`; its value exists only when it is asked for")
        m.cond.repeat match {
          case RepeatUntil(_) if AdaTranslator.fixedElement(m.dataType).isDefined => unsupported("subscript of a repetition until a condition")
          case _ =>
        }
        if (AdaTranslator.fixedElement(m.dataType).isEmpty) {
          // elements that are parsed one by one: the one with a constant number is kept by `Parse`
          b match {
            case Ast.expr.IntNum(n) if n >= 0 && n < (BigInt(1) << 20) => return keptElement(cs, m, n.toInt)
            case _ => unsupported(s"subscript of the repeated member `${id.humanReadable}` with an index that is not a constant: its elements are parsed one by one and not kept, and finding one would parse those before it again at every use")
          }
        }
        sliceElement(cs, m, i)
      case Ast.expr.Name(id) if processedBytes(cs, id.name).isDefined =>
        processedSubscript(cs, processedBytes(cs, id.name).get, b)
      case _ =>
        val v = translate(a)
        val i = translate(b)
        requireInt(i)
        subscriptOf(v, i)
    }
  }

  /** `v[i]` of bytes */
  private def subscriptOf(v: ATr, i: ATr): ATr = {
    v.vt match {
      case VMade(m) if !m.isStr => onBranches(v, m)(b => subscriptOf(b, i)).foreach { r =>
        return r.copy(guards = dedupe(i.guards ++ r.guards), usesBuffer = r.usesBuffer || i.usesBuffer)
      }
      case _ =>
    }
    v.vt match {
      case VBytesLit(bytes) if i.isLiteral && i.lo >= 0 && i.lo < bytes.size =>
        val n = BigInt(bytes(i.lo.toInt))
        guarded(ATr(n.toString, 0, Nil, VInt, n, n, isLiteral = true), v, i)
      case VBytesLit(bytes) if v.constName.isDefined =>
        // a constant of the package, read at the place that the index gives
        val c = v.constName.get
        ops += "Length"
        ops += "S64"
        val guards = i.guards ++ (if (i.lo >= 0) Nil else List(s"${i.atom} >= 0")) ++
          (if (i.hi < bytes.size) Nil else List(s"${i.atom} < ${bytes.size}"))
        int(s"Kaitai.Types.S64 ($c ($c'First + Kaitai.Types.Length (${i.code})))", 0, v.guards ++ guards, BigInt(if (bytes.isEmpty) 0 else bytes.min), BigInt(if (bytes.isEmpty) 0 else bytes.max))
      case VBytesLit(_) => unsupported("subscript of an array literal that is not a literal inside it")
      case VMade(m) if !m.isStr =>
        val mc = madeCode(v, "subscript of")
        ops += "Length"
        val len = sizeCode(m.parts, false, m.leaves.map(_.code).iterator)
        val guards = v.guards ++ i.guards ++ (if (i.lo >= 0) Nil else List(s"${i.atom} >= 0")) ++ (if (i.hi < Made.minSize(m.parts)) Nil else List(s"${i.atom} < ($len)"))
        int(s"Kaitai.Types.S64 ($mc.Data (Kaitai.Types.Length (${i.code}) + 1))", 0, guards, 0, 255, ub = v.usesBuffer || i.usesBuffer)
      case VBytes =>
        val bf = useBuffer()
        ops += "Length"
        ops += "S64"
        val guards = v.guards ++ i.guards ++ (if (i.lo >= 0) Nil else List(s"${i.atom} >= 0")) ++
          List(s"${i.atom} < Kaitai.Types.S64 (Kaitai.Types.Size (${v.code}))")
        int(s"Kaitai.Types.S64 ($bf (${v.atom}.First + Kaitai.Types.Length (${i.code})))", 0, guards, 0, 255, ub = true)
      case _ => unsupported("subscript of something that is not bytes or a repetition of integers")
    }
  }

  /** The member of the current type that `e` names if it is a repeated field, directly or through a value instance that is just that name */
  private def repeatedMember(cs: ClassSpec, e: Ast.expr, depth: Int = 0): Option[AttrSpec] = e match {
    case Ast.expr.Name(id) if !id.name.startsWith("_") =>
      try provider.resolveMember(cs, id.name) match {
        case at: AttrSpec if at.cond.repeat != NoRepeat => Some(at)
        case v: ValueInstanceSpec if depth < 8 && v.ifExpr.isEmpty => repeatedMember(cs, v.value, depth + 1)
        case _ => None
      } catch { case _: Throwable => None }
    case _ => None
  }

  /** Element `i` of the repetition `m` of integers of a fixed size, decoded from the buffer where it lies in the record */
  private def sliceElement(cs: ClassSpec, m: AttrSpec, i: ATr): ATr = {
    val id = m.id
    val base = m.dataType match {
      case EnumType(_, _, bb) => bb
      case other => other
    }
    base match {
      case _: BitsType | _: BitsType1 => unsupported("element of a repetition of bit fields")
      case _ =>
    }
    val size = fixedElement(m.dataType).getOrElse(unsupported(s"element of the repeated member `${id.humanReadable}`"))
    ops += "S64"
    val comp = env.memberName(cs, m.id)
    val has = if (m.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(cs, m.id)}") else Nil
    ops += "Length"
    val count = s"Kaitai.Types.S64 (Kaitai.Types.Size ($thisName.$comp) / $size)"
    val guards = i.guards ++ has ++ (if (i.lo >= 0) Nil else List(s"${i.atom} >= 0")) ++ List(s"${i.atom} < $count")
    sliceUses += s"$thisName.$comp"
    val at = s"$thisName.$comp.First + Kaitai.Types.Length (${i.code}) * $size"
    val dec = "Kaitai.Decoding."
    val decoded = base match {
      case Int1Type(sg) =>
        val r = s"${dec}U8_At (${useBuffer()}, $at)"
        if (sg) s"${dec}To_S8 ($r)" else r
      case IntMultiType(sg, w, fe) =>
        val bits = w.width * 8
        val le = s"${dec}U${bits}_LE (${useBuffer()}, $at)"
        val be = s"${dec}U${bits}_BE (${useBuffer()}, $at)"
        val r = fe match {
          case Some(LittleEndian) => le
          case Some(BigEndian) => be
          case _ => ops += "Byte_Order"; s"(if $thisName.Order = Kaitai.Types.Little_Endian then $le else $be)"
        }
        if (sg) s"${dec}To_S$bits ($r)" else r
      // a float: its bits, which `fromValue` turns into the value if they are finite
      case FloatMultiType(w, fe) =>
        val bits = w.width * 8
        val le = s"${dec}U${bits}_LE (${useBuffer()}, $at)"
        val be = s"${dec}U${bits}_BE (${useBuffer()}, $at)"
        fe match {
          case Some(LittleEndian) => le
          case Some(BigEndian) => be
          case _ => ops += "Byte_Order"; s"(if $thisName.Order = Kaitai.Types.Little_Endian then $le else $be)"
        }
      case other => unsupported(s"subscript of a repetition of $other")
    }
    fromValue(m.dataType, decoded, guards).copy(usesBuffer = true)
  }

  /** `.first`, `.last`, `.min` or `.max` of the repeated field `m` */
  private def repeatedAttr(cs: ClassSpec, m: AttrSpec, attr: String): ATr = {
    val name = m.id.humanReadable
    if (hasProcess(m.dataType)) unsupported(s"field `$name` has `process`; its value exists only when it is asked for")
    if (AdaTranslator.fixedElement(m.dataType).isDefined) {
      m.cond.repeat match {
        case RepeatUntil(_) => unsupported(s"`.$attr` of a repetition until a condition")
        case _ =>
      }
      val comp = env.memberName(cs, m.id)
      val size = fixedElement(m.dataType).get
      attr match {
        case "first" => sliceElement(cs, m, ATr("0", 0, Nil, VInt, 0, 0, isLiteral = true))
        case "last" =>
          ops += "Length"
          val count = s"Kaitai.Types.S64 (Kaitai.Types.Size ($thisName.$comp) / $size)"
          sliceElement(cs, m, int(s"$count - 1", 1, Nil, -1, S64Max))
        case "min" | "max" =>
          // one pass over the elements, at every evaluation
          val (signed, order) = m.dataType match {
            case Int1Type(sg) => (sg, "Kaitai.Types.Little_Endian")
            case IntMultiType(sg, w, fe) =>
              if (w.width == 8 && !sg) unsupported(s"`.$attr` of the repeated member `$name`, whose elements are unsigned integers of 64 bits that may not fit a signed 64-bit integer")
              (sg, fe match {
                case Some(LittleEndian) => "Kaitai.Types.Little_Endian"
                case Some(BigEndian) => "Kaitai.Types.Big_Endian"
                case _ => s"$thisName.Order"
              })
            case FloatMultiType(w, fe) =>
              return floatMinMax(cs, m, attr, w.width, fe match {
                case Some(LittleEndian) => "Kaitai.Types.Little_Endian"
                case Some(BigEndian) => "Kaitai.Types.Big_Endian"
                case _ => ops += "Byte_Order"; s"$thisName.Order"
              })
            case _ => unsupported(s"`.$attr` of the repeated member `$name`, whose elements are not integers or floats")
          }
          val (_, lo, hi) = intInfo(m.dataType).getOrElse(unsupported(s"`.$attr` of the repeated member `$name`"))
          val has = if (m.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(cs, m.id)}") else Nil
          val b = useBuffer()
          val fn = if (attr == "min") "Min_Element" else "Max_Element"
          val sg = if (signed) "True" else "False"
          val items = s"$thisName.$comp"
          sliceUses += items
          int(s"Kaitai.Decoding.$fn ($b, $items, $size, $sg, $order)", 0,
            has ++ List(s"Kaitai.Decoding.Elements_OK ($b, $items, $size, $sg)"), lo, hi, ub = true)
        case _ => unsupported(s"`.$attr` of the repeated member `$name`")
      }
    } else attr match {
      case "first" => keptElement(cs, m, 0)
      case "last" => keptElement(cs, m, -1)
      // the least and the largest string are kept by `Parse`, which compares each element with them
      case "min" if m.dataType.isInstanceOf[StrFromBytesType] => keptElement(cs, m, -2)
      case "max" if m.dataType.isInstanceOf[StrFromBytesType] => keptElement(cs, m, -3)
      case _ => unsupported(s"`.$attr` of the repeated member `$name`, whose elements are not integers, floats or strings")
    }
  }

  /**
    * `.min` or `.max` of a repetition of floats: one pass over the elements at every evaluation, like the integers. It
    * is defined only if every element is finite (the other targets disagree about a not-a-number among the elements,
    * and an expression here has no infinity or not-a-number in it). The result is an F64 whatever the width: the
    * library does not say that the result for an f4 is at most F32Max, so no such bound is claimed.
    */
  private def floatMinMax(cs: ClassSpec, m: AttrSpec, attr: String, width: Int, order: String): ATr = {
    val comp = env.memberName(cs, m.id)
    val has = if (m.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(cs, m.id)}") else Nil
    val b = useBuffer()
    val items = s"$thisName.$comp"
    sliceUses += items
    val fn = if (attr == "min") "Min_Float" else "Max_Float"
    val ok = s"Kaitai.Decoding.Float_Elements_OK ($b, $items, $width)"
    flt(s"Kaitai.Decoding.$fn ($b, $items, $width, $order)", 0,
      has ++ List(ok, s"Kaitai.Decoding.Floats_Finite ($b, $items, $width, $order)"), Double.MaxValue).copy(usesBuffer = true)
  }

  /** An element that `Parse` keeps in the record: component, and that it is there if the field has at least that many elements */
  private def keptElement(cs: ClassSpec, m: AttrSpec, key: Int): ATr = {
    val name = m.id.humanReadable
    env.keptElement(cs, m, key).foreach(why => unsupported(s"element of the repeated member `$name`: $why"))
    val bs = env.memberBase(m.id)
    val comp = key match {
      case 0 => s"${bs}_First_Element"
      case -1 => s"${bs}_Last_Element"
      case -2 => s"${bs}_Min_Element"
      case -3 => s"${bs}_Max_Element"
      case k => s"${bs}_Element_$k"
    }
    val has = if (m.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(cs, m.id)}") else Nil
    val count = s"$thisName.${bs}_Count"
    val guards = has ++ List(s"$count > ${if (key < 0) 0 else key}")
    val r = fromValue(m.dataType, s"$thisName.$comp", guards, typed = true)
    r.vt match {
      case VBytes | VStr(_) => r.copy(usesBuffer = true)
      case _ => r
    }
  }

  /** A field of bytes with `process` that is neither repeated nor of a type that depends on a value */
  private def processedBytes(cs: ClassSpec, name: String): Option[AttrSpec] =
    try provider.resolveMember(cs, name) match {
      case a: AttrSpec if a.cond.repeat == NoRepeat =>
        a.dataType match {
          case bt: BytesType if bt.process.isDefined => Some(a)
          case _ => None
        }
      case _ => None
    } catch { case _: Throwable => None }

  /**
    * `x[i]` of bytes with `process`: the byte `i` of the bytes as they are in the input, processed on the spot. That
    * takes a constant number of instructions and no memory, for `xor` and `rol`/`ror`, which work byte by byte; `zlib`
    * and a custom process need the processed bytes in an array.
    */
  private def processedSubscript(cs: ClassSpec, a: AttrSpec, idx: Ast.expr): ATr = {
    val name = a.id.humanReadable
    val proc = a.dataType.asInstanceOf[BytesType].process.get
    proc match {
      case ProcessZlib => unsupported(s"subscript of field `$name` with `process: zlib`, which needs an array for the processed bytes")
      case _: ProcessCustom => unsupported(s"subscript of field `$name` with a custom `process`, which needs an array for the processed bytes")
      case _ =>
    }
    val i = translate(idx)
    requireInt(i)
    val bf = useBuffer()
    val comp = s"$thisName.${env.memberName(cs, a.id)}"
    val has = if (a.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(cs, a.id)}") else Nil
    ops += "Length"
    ops += "S64"
    val pos = s"Kaitai.Types.Length (${i.code})"
    val raw = s"$bf ($comp.First + $pos)"
    val inRange = i.guards ++ has ++ (if (i.lo >= 0) Nil else List(s"${i.atom} >= 0")) ++
      List(s"${i.atom} < Kaitai.Types.S64 (Kaitai.Types.Size ($comp))")
    val (code, keyGuards) = proc match {
      case ProcessXor(k) =>
        val t = translate(k)
        t.vt match {
          case VInt | VEnum(_) =>
            if (t.native.exists(_._2 == "U8")) (s"Kaitai.Processing.Xor_Byte ($raw, ${t.native.get._1})", t.guards)
            else if (t.lo >= 0 && t.hi <= 255) (s"Kaitai.Processing.Xor_Byte ($raw, Kaitai.Types.U8 (${t.code}))", t.guards)
            else (s"Kaitai.Processing.Xor_Byte ($raw, Kaitai.Types.U8 (${t.code}))", t.guards ++ List(s"${t.atom} in 0 .. 255"))
          case VBytes =>
            (s"Kaitai.Processing.Xor_Many_Byte ($raw, $bf (${t.atom}.First .. ${t.atom}.Last), $pos)",
              t.guards ++ List(s"not Kaitai.Types.Is_Empty (${t.code})"))
          case VBytesLit(bs0) =>
            if (bs0.isEmpty) unsupported("`xor` with an empty key")
            (s"Kaitai.Processing.Xor_Many_Byte ($raw, ${t.code}, $pos)", t.guards)
          case other => unsupported(s"`xor` with a key of $other")
        }
      case ProcessRotate(left, amount) =>
        val t = translate(amount)
        requireInt(t)
        val g = t.guards
        if (t.isLiteral) {
          val m = (((t.lo % 8) + 8) % 8).toInt
          (s"Kaitai.Processing.Rotate_Byte ($raw, ${if (left) m else (8 - m) % 8})", g)
        } else if (left) (s"Kaitai.Processing.Rotate_Byte ($raw, Integer (Kaitai.Arithmetic.Modulo (${t.code}, 8)))", g)
        else (s"Kaitai.Processing.Rotate_Byte ($raw, Integer (8 - Kaitai.Arithmetic.Modulo (${t.code}, 8)))", g)
      case _ => unsupported(s"subscript of field `$name` with this `process`")
    }
    int(s"Kaitai.Types.S64 ($code)", 0, inRange ++ keyGuards, 0, 255, ub = true)
  }

  private def sizeOf(t: Ast.typeId, factor: Int): ATr = {
    // the size in bits; the sizes of the compiler front end are in bits
    val bits: Option[BigInt] =
      if (!t.absolute && t.names.size == 1) {
        DataType.pureFromString(Some(t.names.head)) match {
          case Int1Type(_) => Some(8)
          case IntMultiType(_, w, _) => Some(w.width * 8)
          case FloatMultiType(w, _) => Some(w.width * 8)
          case _: UserType =>
            userSize(t)
          case _ => None
        }
      } else userSize(t)
    bits match {
      case Some(b) =>
        // a size in bytes counts a begun byte as a whole one
        val n = if (factor == 8) (b + 7) / 8 else b
        ATr(n.toString, 0, Nil, VInt, n, n, isLiteral = true)
      case None => unsupported(s"size of type ${t.nameAsStr}")
    }
  }

  private def userSize(t: Ast.typeId): Option[BigInt] =
    try {
      provider.resolveClassSpec(t).seqSize match {
        case FixedSized(n) => Some(n)
        case _ => None
      }
    } catch { case _: Throwable => None }

  // ---------------------------------------------------------------- names

  private def translateName(name: String): ATr = name match {
    case Identifier.ROOT => unsupported("`_root` (only `_root._io` is supported)")
    case Identifier.PARENT => unsupported("`_parent` (what a type needs from its parent has to be passed as a parameter)")
    case Identifier.IO =>
      ATr(io.getOrElse(if (valueIo) thisName + ".Io_End" else unsupported("`_io` in a value instance")), 0, Nil, VStream)
    case Identifier.ITERATOR =>
      iterator match {
        case Some((dt, code)) => fromValue(dt, code, Nil, typed = iteratorTyped)
        case None => unsupported("`_` outside of `repeat-until` and `valid`")
      }
    case Identifier.INDEX =>
      indexCode match {
        case Some(code) =>
          usedIndex = true
          ops += "S64"
          int(s"Kaitai.Types.S64 ($code)", 0, Nil, 0, S64Max)
        case None => unsupported("`_index` outside of the element of a repetition whose elements are parsed one by one")
      }
    case Identifier.SIZEOF =>
      // `_sizeof` alone is the size of the current type, known at compile time
      val n = BigInt(CommonSizeOf.getByteSizeOfClassSpec(provider.nowClass))
      ATr(n.toString, 0, Nil, VInt, n, n, isLiteral = true)
    case _ =>
      val cs = provider.nowClass
      val member = provider.resolveMember(cs, name)
      member match {
        case p: ParamDefSpec =>
          if (p.dataType.isInstanceOf[FloatType])
            unsupported(s"parameter `$name` of a float type used in an expression (a parameter is an integer, a boolean or an enumeration)")
          env.wholeParamClass(cs, p) match {
            case Some(c) => ATr(s"$thisName.${env.memberName(cs, p.id)}", 0, Nil, VUser(c))
            case None => fromValue(p.dataType, s"$thisName.${env.memberName(cs, p.id)}", Nil)
          }
        case a: AttrSpec =>
          if (!env.isStored(a))
            unsupported(s"field `$name` holds `contents`, which is checked but not stored")
          if (hasProcess(a.dataType))
            unsupported(s"field `$name` has `process`; its value exists only when it is asked for")
          val has = if (a.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(provider.nowClass, a.id)}") else Nil
          a.cond.repeat match {
            case NoRepeat =>
              val r = fromValue(a.dataType, s"$thisName.${env.memberName(cs, a.id)}", has)
              r.vt match {
                case VBytes | VStr(_) => r.copy(hi = sliceBound(a).map(BigInt(_)).getOrElse(r.hi), member = Some(a))
                case _ => r
              }
            case _ => unsupported(s"repeated field `$name` (only `.size` is supported)")
          }
        case v: ValueInstanceSpec =>
          inlineInstance(cs, v)
        case p: ParseInstanceSpec =>
          env.instanceNotKept(cs, p) match {
            case Some(why) => unsupported(s"parse instance `$name` used in an expression ($why)")
            case None => fromValue(p.dataType, s"$thisName.${env.memberName(cs, p.id)}", Nil)
          }
      }
  }

  /**
    * The result `r`, which was folded from the operands `srcs` where they are known when the code is generated, with the
    * guards of the operands: an operand that is a constant with `if` is only defined where its condition holds, and the
    * result is not a literal then.
    */
  private def guarded(r: ATr, srcs: ATr*): ATr = {
    val gs = srcs.toList.flatMap(_.guards)
    if (gs.isEmpty) r else r.copy(guards = dedupe(gs ++ r.guards), isLiteral = false, usesBuffer = r.usesBuffer || srcs.exists(_.usesBuffer))
  }

  /** The expression of a value instance of the current type, inlined. */
  private def inlineInstance(cs: ClassSpec, v: ValueInstanceSpec): ATr = {
    val key = cs.nameAsStr + "::" + v.id.name
    if (inlining.contains(key))
      unsupported(s"value instance `${v.id.name}` depends on itself")
    inlining = key :: inlining
    try {
      val t0 = translate(v.value)
      // bytes and strings that are known when the code is generated are constants of the package
      val t = t0.vt match {
        case VBytesLit(_) => env.constantName(cs, v).map(n => t0.copy(code = n, constName = Some(n))).getOrElse(t0)
        case VStrLit(_) => env.constantName(cs, v).map(n => t0.copy(constName = Some(n))).getOrElse(t0)
        case _ => t0
      }
      v.ifExpr match {
        case Some(c) =>
          // an instance with a condition is only defined where the condition holds
          val ct = translate(c)
          val cc = if (ct.prec >= 3) s"(${ct.code})" else ct.code
          // the condition is part of the guards: if it reads the buffer, so does whatever uses the instance
          t.copy(guards = dedupe(ct.guards ++ List(cc) ++ t.guards), usesBuffer = t.usesBuffer || ct.usesBuffer)
        case None => t
      }
    } finally {
      inlining = inlining.tail
    }
  }

  /**
    * The translation of a value of the given Kaitai type that is available
    * as Ada expression `code` of the type it was read as.
    */
  def fromValue(dt: DataType, code: String, guards: List[String], typed: Boolean = false): ATr = dt match {
    case _: IntType | _: EnumType =>
      val base = dt match {
        case EnumType(_, _, b) => b
        case other => other
      }
      val (adaType, lo, hi) = base match {
        case CalcIntType => ("S64", S64Min, S64Max)
        case _ => intInfo(base).getOrElse(unsupported(s"integer type $base"))
      }
      val vt: VT = dt match {
        case et: EnumType => VEnum(et.enumSpec.get)
        case _ => VInt
      }
      if (adaType == "U64") {
        // A bit field of N bits is below 2**N, and the guard says so where the field is used: an accessor runs after
        // Parse, and the record, a plain U64, is all that it knows of the field. The test is as long as Fits.
        val fits = base match {
          // `typed`: the code has the subtype of its bits (an element of a repetition), and a test that it is below
          // 2**N is always true, which GNAT warns about
          case BitsType(w, _) if w < 64 && !typed => ops += "U64"; s"$code <= ${(BigInt(1) << w) - 1}"
          case _ => s"Kaitai.Arithmetic.Fits ($code)"
        }
        ATr(s"Kaitai.Types.S64 ($code)", 0, dedupe(guards ++ List(fits)), vt, lo, hi.min(S64Max), Some((code, adaType)))
      } else if (adaType == "S64") {
        ATr(code, 0, dedupe(guards), vt, lo, hi, Some((code, adaType)))
      } else {
        ATr(s"Kaitai.Types.S64 ($code)", 0, dedupe(guards), vt, lo, hi, Some((code, adaType)))
      }
    case _: BooleanType =>
      ATr(code, 0, dedupe(guards), VBool, native = Some((code, "Boolean")))
    case FloatMultiType(w, _) => floatField(w.width, code, guards)
    case CalcFloatType => flt(code, 0, guards, Double.MaxValue)
    case _: BytesType =>
      ATr(code, 0, dedupe(guards), VBytes, native = Some((code, "Slice")))
    case StrFromBytesType(_, enc, _) =>
      ATr(code, 0, dedupe(guards), VStr(enc), native = Some((code, "Slice")))
    case _: StrType => unsupported("string computed by an expression")
    case ut: UserType =>
      ATr(code, 0, dedupe(guards), VUser(ut.classSpec.get))
    case _: SwitchType => unsupported("field whose type depends on a value, used in an expression")
    case _: ArrayType => unsupported("array in an expression (only `.size` is supported)")
    case other => unsupported(s"value of type $other")
  }

  // ------------------------------------------------------------ made values

  private def normEnc(e: String): String = e.toUpperCase match {
    case "US-ASCII" => "ASCII"
    case x => x
  }

  /** A string: a field, a literal or a made string */
  private def isStrish(t: ATr): Boolean = t.vt match {
    case VStr(_) | VStrLit(_) => true
    case VMade(m) => m.isStr
    case _ => false
  }

  /** A string that is not a slice of the input */
  private def isMadeOrLit(t: ATr): Boolean = t.vt match {
    case VStrLit(_) => true
    case VMade(m) => m.isStr
    case _ => false
  }

  /**
    * The encoding that parts of the given encodings have together. The parts are joined as bytes, so that is only
    * possible where one encoding has the others as ASCII text; a mixture that needs transcoding is an error.
    */
  private def joinEnc(encs: Seq[String], what: String): String = {
    val others = encs.filter(_ != "ASCII").distinct
    if (others.size > 1)
      unsupported(s"$what a string in ${others(0)} (or a literal with characters beyond ASCII) and a string in ${others(1)}: one would have to be converted to the encoding of the other, which the Ada backend does not do")
    val e = others.headOption.getOrElse("ASCII")
    if (!asciiCompatible(e) && encs.contains("ASCII"))
      unsupported(s"$what a string in $e and text that is ASCII (a literal, the digits of a number, a string in ASCII): $e does not have ASCII as a subset, so the text would have to be converted to it, which the Ada backend does not do")
    e
  }

  /** The most bytes that a field can have, if the description says it with a `size` that is at most TextLimit */
  def sliceBound(a: AttrSpec): Option[Int] = {
    val size = a.dataType match {
      case BytesLimitType(sz, None, false, None, _) => Some(sz)
      case StrFromBytesType(BytesLimitType(sz, None, false, None, None), _, _) => Some(sz)
      case _ => None
    }
    size.flatMap { sz =>
      try {
        val t = new AdaTranslator(provider, env).translate(sz)
        if ((t.vt == VInt || t.vt.isInstanceOf[VEnum]) && t.hi >= 0 && t.hi <= TextLimit) Some(t.hi.toInt) else None
      } catch { case _: AdaUnsupported => None }
    }
  }

  private def slicePart(t: ATr, enc: String): MSlice = {
    val bound = if (t.hi >= 0 && t.hi <= TextLimit) Some(t.hi.toInt) else None
    if (bound.isDefined) (t.member.toList ++ t.members).foreach(a => env.requireSizeBound(provider.nowClass, a))
    MSlice(t.code, enc, bound)
  }

  /** The parts of a string and its encoding */
  private def strParts(t: ATr): (List[MP], String) = t.vt match {
    case VStrLit(s) => (List(MLit(encodeLiteral(s, "UTF-8"), codePoints(s).size)), if (s.forall(_ < 128)) "ASCII" else "UTF-8")
    case VStr(enc) => val e = normEnc(enc); (List(slicePart(t, e)), e)
    case VMade(m) if m.isStr => (m.parts, m.enc)
    case _ => unsupported("something that is not a string where a string is made")
  }

  /** The made value of the parts, with its call if the description bounds its size */
  private def mkMade(parts: Seq[MP], isStr: Boolean, enc: String, guards: Seq[String]): ATr = {
    val m = Made(Made.simplify(parts.toList), isStr, enc)
    // a condition or an integer of the parts may read the buffer as well
    val needs = m.hasSlices || m.leaves.exists(l => l.code.contains("Buffer"))
    val buf = if (needs) useBuffer() else ""
    val code = if (m.bound.exists(_ <= TextLimit)) env.madeCall(m, buf) else ""
    ATr(code, 0, dedupe(guards.toList), VMade(m), usesBuffer = needs)
  }

  /** The call that makes `v`, which an expression needs as a value of its own */
  private def madeCode(v: ATr, what: String): String = {
    if (v.code.isEmpty)
      unsupported(s"$what a value that is made from fields (`+`, `.to_s`, `.reverse`, an f-string, computed bytes) and whose size the description does not bound (at most $TextLimit bytes): an expression can use it only as a value of a known size; its accessor, which writes it to an array of the caller, is generated where it is a value instance")
    v.code
  }

  /**
    * The number of characters of a string (the number of bytes of bytes) that the parts make, as an S64 expression, with
    * the codes of the leaves taken from `names`
    */
  def sizeCode(parts: List[MP], isStr: Boolean, names: Iterator[String]): String = {    def sum(ps: List[MP]): String = if (ps.isEmpty) "0" else ps.map(part).mkString(" + ")
    def part(p: MP): String = p match {
      case MLit(b, c) => (if (isStr) c else b.size).toString
      case MSlice(_, enc, _) =>
        val c = names.next()
        lazy val e = env.encodingName(enc, Nil)
        if (!isStr || e == "Kaitai.Strings.Single_Byte" || e == "Kaitai.Strings.US_ASCII") s"Kaitai.Types.S64 (Kaitai.Types.Size ($c))"
        else if (AdaTranslator.MultiByte.contains(enc)) unsupported(s"`.length` of a string in $enc, whose characters the library cannot count")
        else s"Kaitai.Types.S64 (Kaitai.Strings.Character_Count (${useBuffer()}, $c, $e))"
      case MProc(_, _, op, _, _) =>
        val c = names.next()
        if (op == "xor1" || op == "rol" || op == "ror") names.next()
        s"Kaitai.Types.S64 (Kaitai.Types.Size ($c))"
      case MInt(_, _, _) => s"Kaitai.Types.S64 (Kaitai.Composing.Decimal_Size (${names.next()}))"
      case MByte(_, _, _) => names.next(); "1"
      case MRev(ps, _) => s"(${sum(ps)})"
      case MSub(ps, _, _, e) =>
        // the characters of the parts (the bytes where the encoding has one byte per character) that `substring` keeps
        if (!isStr && e != "ASCII" && !singleByteAscii(e))
          unsupported(s"the number of bytes of `substring` of a string in $e, which depends on the characters that it holds")
        val n = sum(ps)
        val f = names.next()
        val t = names.next()
        s"Kaitai.Strings.Substring_Size ($n, $f, $t)"
      case MCond(_, a, b) =>
        val c = names.next()
        val x = sum(a)
        val y = sum(b)
        s"(if $c then $x else $y)"
    }
    val r = sum(parts)
    if (r.contains("S64")) ops += "S64"
    r
  }

  /** One branch of a conditional value as a value of its own: a slice, a literal, or made from its parts (which has no code) */
  private def condBranch(ps: List[MP], m: Made): ATr = ps match {
    case List(MSlice(code, enc, bound)) =>
      val hi = bound.map(BigInt(_)).getOrElse(S64Max)
      ATr(code, 0, Nil, if (m.isStr) VStr(enc) else VBytes, hi = hi, native = Some((code, "Slice")), usesBuffer = true)
    case List(MLit(b, _)) =>
      if (m.isStr) {
        val text = new String(b.map(_.toByte).toArray, java.nio.charset.StandardCharsets.UTF_8)
        ATr(text, 0, Nil, VStrLit(text), isLiteral = true)
      } else ATr(aggregate(b), 0, Nil, VBytesLit(b), isLiteral = true)
    case _ => mkMade(ps, m.isStr, m.enc, Nil)
  }

  /**
    * What `f` makes of each branch of a conditional value (`(c ? a : b).first`, `[i]`, a comparison), chosen by the
    * condition: the branches are used where they are, a slice of the input or a literal, so that nothing is copied
    * and the value needs no bound. None if the value is not a single condition or a branch cannot be used so.
    */
  private def onBranches(v: ATr, m: Made)(f: ATr => ATr): Option[ATr] = m.parts match {
    case List(MCond(cc, pa, pb)) if (pa.size == 1 && pa.head.isInstanceOf[MSlice] || pb.size == 1 && pb.head.isInstanceOf[MSlice]) =>
      try {
        val x = f(condBranch(pa, m))
        val y = f(condBranch(pb, m))
        val r = translateIf(ATr(cc, 4, Nil, VBool), x, y)
        Some(r.copy(guards = dedupe(v.guards ++ r.guards), usesBuffer = r.usesBuffer || v.usesBuffer))
      } catch { case _: AdaUnsupported => None }
    case _ => None
  }

  /** `.length`, `[i]`, `.first`, ... of a made value */
  private def madeAttribute(v: ATr, m: Made, attr: String): ATr = {
    def size: String = sizeCode(m.parts, m.isStr, m.leaves.map(_.code).iterator)
    def bytes: String = sizeCode(m.parts, false, m.leaves.map(_.code).iterator)
    val ub = v.usesBuffer
    if (Set("first", "last", "min", "max", "to_i").contains(attr))
      onBranches(v, m)(b => attrOfValue(b, attr)).foreach(r => return r)
    attr match {
      case "length" | "size" if !m.isStr || attr == "length" =>
        madeCode(v, s"`.$attr` of")
        int(s"($size)", 0, v.guards, 0, m.bound.get, ub = ub)
      case "first" | "last" | "min" | "max" if !m.isStr =>
        val mc = madeCode(v, s"`.$attr` of")
        val fn = attr match { case "first" => "First_Byte"; case "last" => "Last_Byte"; case "min" => "Min_Byte"; case _ => "Max_Byte" }
        int(s"Kaitai.Types.S64 (Kaitai.Texts.$fn ($mc))", 0, v.guards ++ (if (Made.minSize(m.parts) > 0) Nil else List(s"($bytes) > 0")), 0, 255, ub = ub)
      case "reverse" if m.isStr =>
        mkMade(List(MRev(m.parts, reverseBytewise(m.enc))), true, m.enc, v.guards)
      case "to_i" if m.isStr =>
        val mc = madeCode(v, "`.to_i` of")
        byteWise(m.enc, "`.to_i`")
        int(s"Kaitai.Texts.To_Integer ($mc, 10)", 0, v.guards ++ List(s"Kaitai.Texts.To_Integer_OK ($mc, 10)"), S64Min, S64Max, ub = ub)
      case _ => unsupported(s"`.$attr` of ${if (m.isStr) "a string" else "bytes"} that is made from fields")
    }
  }

  /** `.reverse` by characters for ASCII and UTF-8, by bytes for an encoding of one byte per character, else not */
  private def reverseBytewise(enc: String): Boolean = {
    val e = normEnc(enc)
    if (e == "ASCII" || e == "UTF-8") false
    else if (singleByteAscii(e)) true
    else unsupported(s"`.reverse` of a string in $enc: only strings in ASCII, UTF-8 and the encodings of one byte per character that include ASCII are reversed (by characters in UTF-8, by bytes in the others)")
  }

  /** The strings of the same encoding or of encodings that include each other as ASCII are compared as bytes */
  private def compatEnc(a: String, b: String): Unit = {
    val ok = a == b || (a == "ASCII" && asciiCompatible(b)) || (b == "ASCII" && asciiCompatible(a)) ||
      (AdaTranslator.AsciiOrUtf8.contains(a) && AdaTranslator.AsciiOrUtf8.contains(b))
    if (!ok) unsupported(s"comparison of a string in $a with a string in $b")
  }

  /** A comparison where one operand, or both, is a value that is made from fields */
  private def madeCompare(op: Ast.cmpop, l: ATr, r: ATr): ATr = {
    def flip(o: Ast.cmpop): Ast.cmpop = o match {
      case Ast.cmpop.Lt => Ast.cmpop.Gt
      case Ast.cmpop.LtE => Ast.cmpop.GtE
      case Ast.cmpop.Gt => Ast.cmpop.Lt
      case Ast.cmpop.GtE => Ast.cmpop.LtE
      case x => x
    }
    val (mt, other, o2) = if (l.vt.isInstanceOf[VMade]) (l, r, op) else (r, l, flip(op))
    val VMade(mm) = mt.vt
    // a choice between two values is compared branch by branch: each is compared where it is, and nothing is made
    onBranches(mt, mm) { b => if (l.vt.isInstanceOf[VMade]) translateCompare(op, b, r) else translateCompare(op, l, b) }
      .foreach { x => return x.copy(guards = dedupe(l.guards ++ r.guards ++ x.guards), usesBuffer = true) }
    val isEq = o2 == Ast.cmpop.Eq || o2 == Ast.cmpop.NotEq
    lazy val mc = madeCode(mt, "comparison of")
    val g = l.guards ++ r.guards
    val madeUb = mt.usesBuffer
    var ub = l.usesBuffer || r.usesBuffer || madeUb
    def qual(a: String): String = if (a.startsWith("(")) s"Kaitai.Types.Bytes'$a" else a
    def order: String = {
      ops += "Byte_Arrays.Order"
      o2 match {
        case Ast.cmpop.Lt => "= Kaitai.Byte_Arrays.Less"
        case Ast.cmpop.LtE => "/= Kaitai.Byte_Arrays.Greater"
        case Ast.cmpop.Gt => "= Kaitai.Byte_Arrays.Greater"
        case _ => "/= Kaitai.Byte_Arrays.Less"
      }
    }
    def result(eq: String, cmp: String): ATr =
      if (isEq) ATr(if (o2 == Ast.cmpop.NotEq) s"not $eq" else eq, 2, dedupe(g), VBool, usesBuffer = ub)
      else ATr(s"$cmp $order", 2, dedupe(g), VBool, usesBuffer = ub)
    def ordered(e: String): Unit = if (!isEq) orderable(e)
    // `a + b == c` of literals and slices is compared piece by piece, where the made value is not made: a quarter of the instructions
    // and half the code of making it in a Text and comparing that (docs/codegen.md, Made bytes and strings)
    def pieces: Option[ATr] = {
      val plain = mm.parts.forall { case _: MLit => true; case _: MSlice => true; case _ => false }
      if (!isEq || !plain || !(other.vt == VBytes || other.vt.isInstanceOf[VStr])) None
      else {
        other.vt match { case VStr(e2) => compatEnc(mm.enc, normEnc(e2)); case _ => }
        val b = useBuffer()
        ub = true
        ops += "Length"
        ops += "S64"
        val names = mm.leaves.map(_.code).iterator
        val total = sizeCode(mm.parts, false, mm.leaves.map(_.code).iterator)
        var cum = List[String]()
        val checks = mm.parts.flatMap { p =>
          val (piece, size) = p match {
            case MLit(bs, _) => (if (bs.isEmpty) None else Some(s"Kaitai.Types.Bytes'${aggregate(bs)}"), bs.size.toString)
            case MSlice(_, _, _) =>
              val c = names.next()
              (Some(s"$b ($c.First .. $c.Last)"), s"Kaitai.Types.S64 (Kaitai.Types.Size ($c))")
            case _ => (None, "0")
          }
          val off = if (cum.isEmpty) "0" else s"Kaitai.Types.Length (${cum.mkString(" + ")})"
          cum = cum ++ List(size)
          piece.map(x => s"Kaitai.Byte_Arrays.Equal_At ($b, ${other.atom}, $off, $x)")
        }
        val all = (s"Kaitai.Types.S64 (Kaitai.Types.Size (${other.atom})) = ($total)" :: checks).mkString(" and then ")
        Some(ATr(if (o2 == Ast.cmpop.NotEq) s"not ($all)" else s"($all)", 2, dedupe(g), VBool, usesBuffer = true))
      }
    }
    pieces.foreach(r => return r)
    if (mm.isStr) {
      other.vt match {
        case VStr(e2) =>
          val e = normEnc(e2)
          compatEnc(mm.enc, e)
          ordered(mm.enc); ordered(e)
          val b = useBuffer()
          ub = true
          result(s"Kaitai.Texts.Equal ($mc, $b, ${other.code})", s"Kaitai.Texts.Compare ($mc, $b, ${other.code})")
        case VStrLit(lit) =>
          ordered(mm.enc)
          val bytes = encodeLiteral(lit, if (mm.enc == "ASCII") "UTF-8" else mm.enc)
          val wide = mm.enc.startsWith("UTF-16") || mm.enc.startsWith("UTF-32")
          val eq =
            if (!wide && lit.forall(c => c >= 32 && c <= 126)) s"Kaitai.Texts.Equal_Literal ($mc, \"${lit.replace("\"", "\"\"")}\")"
            else s"Kaitai.Texts.Equal ($mc, ${qual(aggregate(bytes))})"
          result(eq, s"Kaitai.Texts.Compare ($mc, ${qual(aggregate(bytes))})")
        case VMade(m2) if m2.isStr =>
          compatEnc(mm.enc, m2.enc)
          ordered(mm.enc); ordered(m2.enc)
          val oc = madeCode(other, "comparison of")
          result(s"Kaitai.Texts.\"=\" ($mc, $oc)", s"Kaitai.Texts.Compare ($mc, $oc)")
        case _ => unsupported(s"comparison of a string with ${other.vt}")
      }
    } else {
      other.vt match {
        case VBytes =>
          val b = useBuffer()
          ub = true
          result(s"Kaitai.Texts.Equal ($mc, $b, ${other.code})", s"Kaitai.Texts.Compare ($mc, $b, ${other.code})")
        case VBytesLit(_) =>
          result(s"Kaitai.Texts.Equal ($mc, ${qual(other.code)})", s"Kaitai.Texts.Compare ($mc, ${qual(other.code)})")
        case VMade(m2) if !m2.isStr =>
          val oc = madeCode(other, "comparison of")
          result(s"Kaitai.Texts.\"=\" ($mc, $oc)", s"Kaitai.Texts.Compare ($mc, $oc)")
        case _ => unsupported(s"comparison of bytes with ${other.vt}")
      }
    }
  }

  // ------------------------------------------------------------ attributes

  private def isRootIo(e: Ast.expr): Boolean = e match {
    case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.ROOT)), Ast.identifier(Identifier.IO)) => true
    case _ => false
  }

  private def translateAttribute(value: Ast.expr, attr: String): ATr = {
    if (attr == Identifier.SIZEOF) {
      // `x._sizeof` is a constant of the compiler, like `sizeof<type>`
      val n = BigInt(CommonSizeOf.bitToByteSize(CommonSizeOf.getBitsSizeOfType(value.toString, typeDetector.detectType(value))))
      return ATr(n.toString, 0, Nil, VInt, n, n, isLiteral = true)
    }
    if (attr == "size") value match {
      // the size of a stream that is chosen by a condition is the size of the one that is chosen
      case Ast.expr.IfExp(c, a, b) =>
        return translate(Ast.expr.IfExp(c, Ast.expr.Attribute(a, Ast.identifier("size")), Ast.expr.Attribute(b, Ast.identifier("size"))))
      // the stream of a field: a substream has the size that the field was cut with, other values are in the stream of this type
      case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(n)), Ast.identifier(Identifier.IO)) if !n.startsWith("_") =>
        provider.nowClass.seq.find(a => a.id.humanReadable == n || a.id == NamedIdentifier(n)) match {
          case Some(a) if a.cond.repeat == NoRepeat && a.cond.ifExpr.isEmpty =>
            a.dataType match {
              case ut: UserTypeFromBytes if ut.process.isEmpty =>
                ut.bytes match {
                  case BytesLimitType(size, None, false, None, None) => return translate(size)
                  case _ => unsupported(s"`$n._io` of a field that is cut at a terminator or padding")
                }
              case _: UserTypeInstream => return translate(Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.IO)), Ast.identifier("size")))
              case _ => unsupported(s"`$n._io` of a field that is not a value of a user type")
            }
          case _ => unsupported(s"`$n._io`: only the stream of a field that is neither optional nor repeated is supported")
        }
      case _ =>
    }
    if (isRootIo(value)) {
      return attr match {
        case "size" => int(s"Kaitai.Types.S64 (${useBuffer()}'Length)", 0, Nil, 0, S64Max, ub = true)
        case _ => unsupported(s"`_root._io.$attr`")
      }
    }
    // a repetition of the current type: its size, its first and last element, and the least and largest of integers
    repeatedMember(provider.nowClass, value) match {
      case Some(m) =>
        return attr match {
          case "size" => arraySize(provider.nowClass, m.id.humanReadable, thisName, Nil)
          case "first" | "last" | "min" | "max" => repeatedAttr(provider.nowClass, m, attr)
          case _ => unsupported(s"`.$attr` of the repeated field `${m.id.humanReadable}`")
        }
      case None =>
    }
    val v = value match {
      case Ast.expr.Name(id) if isRepeatedParseInstance(provider.nowClass, id.name) =>
        // the size of one that `Parse` keeps (the check that it is kept is in arraySize)
        if (attr == "size") return arraySize(provider.nowClass, id.name, thisName, Nil)
        unsupported(s"parse instance `${id.name}` with `repeat` (only `.size` of one that the `seq` needs is supported)")
      case Ast.expr.Name(id) if isRepeatedMember(provider.nowClass, id.name) =>
        unsupported(s"repeated field `${id.name}` (only `.size` is supported)")
      case _ => translate(value)
    }
    attrOfValue(v, attr)
  }

  /** `.attr` of the value `v` */
  private def attrOfValue(v: ATr, attr: String): ATr = {
    v.vt match {
      case VStream =>
        val s = v.code
        attr match {
          case "size" => int(s"Kaitai.Types.S64 (Kaitai.Streams.Size ($s))", 0, Nil, 0, S64Max)
          case "pos" | "eof" if inParseInstance =>
            unsupported(s"`_io.$attr` in an expression of a parse instance: the Ada accessor evaluates it at the start of the type, the other targets when the instance is first used")
          case "pos" => int(s"Kaitai.Types.S64 (Kaitai.Streams.Pos ($s))", 0, Nil, 0, S64Max)
          case "eof" => ATr(s"Kaitai.Streams.Is_EOF ($s)", 0, Nil, VBool)
          case _ => unsupported(s"`_io.$attr`")
        }
      case VUser(cs) => memberOf(v, cs, attr)
      case VBytes | VBytesLit(_) =>
        val b = useBuffer()
        v.vt match {
          case VBytesLit(bytes) =>
            def lit(n: Int): ATr = ATr(n.toString, 0, Nil, VInt, n, n, isLiteral = true)
            // the first, the last, the least and the largest of no bytes are not defined, in any target
            def ofBytes(n: Option[Int]): ATr = n.map(lit).getOrElse(ATr("0", 0, List("False"), VInt, 0, 0))
            attr match {
              case "length" | "size" => guarded(lit(bytes.size), v)
              case "first" => guarded(ofBytes(bytes.headOption), v)
              case "last" => guarded(ofBytes(bytes.lastOption), v)
              case "min" => guarded(ofBytes(if (bytes.isEmpty) None else Some(bytes.min)), v)
              case "max" => guarded(ofBytes(if (bytes.isEmpty) None else Some(bytes.max)), v)
              case _ => unsupported(s"`.$attr` of an array literal")
            }
          case _ =>
            attr match {
              case "length" | "size" => int(s"Kaitai.Types.S64 (Kaitai.Types.Size (${v.code}))", 0, v.guards, 0, S64Max, ub = true)
              case "min" => int(s"Kaitai.Types.S64 (Kaitai.Byte_Arrays.Min ($b, ${v.code}))", 0, v.guards, 0, 255, ub = true)
              case "max" => int(s"Kaitai.Types.S64 (Kaitai.Byte_Arrays.Max ($b, ${v.code}))", 0, v.guards, 0, 255, ub = true)
              case "first" =>
                int(s"Kaitai.Types.S64 ($b (${v.atom}.First))", 0, v.guards ++ List(s"not Kaitai.Types.Is_Empty (${v.code})"), 0, 255, ub = true)
              case "last" =>
                int(s"Kaitai.Types.S64 ($b (${v.atom}.Last))", 0, v.guards ++ List(s"not Kaitai.Types.Is_Empty (${v.code})"), 0, 255, ub = true)
              case _ => unsupported(s"`.$attr` of bytes")
            }
        }
      case VMade(m) => madeAttribute(v, m, attr)
      case VStr(enc) =>
        val b = useBuffer()
        attr match {
          case "reverse" =>
            val e = normEnc(enc)
            val (ps, _) = strParts(v)
            mkMade(List(MRev(ps, reverseBytewise(e))), true, e, v.guards)
          case "length" =>
            if (AdaTranslator.MultiByte.contains(enc.toUpperCase))
              unsupported(s"`.length` of a string in $enc, whose characters the library cannot count")
            val e = env.encodingName(enc, Nil)
            if (e == "Single_Byte" || e == "US_ASCII")
              int(s"Kaitai.Types.S64 (Kaitai.Types.Size (${v.code}))", 0, v.guards, 0, S64Max, ub = true)
            else
              int(s"Kaitai.Types.S64 (Kaitai.Strings.Character_Count ($b, ${v.code}, $e))", 0, v.guards, 0, S64Max, ub = true)
          case "to_i" =>
            byteWise(enc, "`.to_i`")
            toInteger(v, ATr("10", 0, Nil, VInt, 10, 10, isLiteral = true))
          case _ => unsupported(s"`.$attr` of a string")
        }
      case VStrLit(s) =>
        attr match {
          case "to_i" => guarded(literalToInt(s, 10), v)
          case "length" =>
            val n = codePoints(s).size
            guarded(ATr(n.toString, 0, Nil, VInt, n, n, isLiteral = true), v)
          case "reverse" =>
            // by characters (code points), as the other targets do
            val r = new String(codePoints(s).reverse.flatMap(c => Character.toChars(c)).toArray)
            guarded(ATr(r, 0, Nil, VStrLit(r), isLiteral = true), v)
          case _ => unsupported(s"`.$attr` of a string literal")
        }
      case VInt | VEnum(_) =>
        attr match {
          // the number of an enumeration value is an integer: `x.to_i.to_s`
          case "to_i" => if (v.vt == VInt) v else v.copy(vt = VInt)
          case "to_s" if v.vt == VInt && v.isLiteral && v.guards.isEmpty =>
            val r = v.lo.toString
            ATr(r, 0, Nil, VStrLit(r), isLiteral = true)
          case "to_s" if v.vt == VInt =>
            mkMade(List(MInt(v.code, v.lo, v.hi)), true, "ASCII", v.guards)
          case "to_s" => unsupported("`.to_s` of a value of an enumeration, which is the name of its label; the number is `.to_i.to_s`")
          case _ => unsupported(s"`.$attr` of an integer")
        }
      case VFloat =>
        attr match {
          case "to_i" => floatToInt(v)
          case _ => unsupported(s"`.$attr` of a float")
        }
      case VBool =>
        attr match {
          case "to_i" => int(s"(if ${v.code} then 1 else 0)", 0, v.guards, 0, 1)
          case _ => unsupported(s"`.$attr` of a boolean")
        }
      case _: VProcUser => unsupported(s"`.$attr` of a field with `process`: its value exists only when it is asked for")
      case _: VCondUser => unsupported(s"`.$attr` of a choice between a field and a field with `process`: the value of the second exists only when it is asked for")
      case other => unsupported(s"`.$attr` of $other")
    }
  }

  /** The member is an instance that is read at a position and repeated, which is not generated at all */
  private def isRepeatedParseInstance(cs: ClassSpec, name: String): Boolean =
    try {
      provider.resolveMember(cs, name) match {
        case p: ParseInstanceSpec => p.cond.repeat != NoRepeat
        case _ => false
      }
    } catch { case _: Throwable => false }

  private def isRepeatedMember(cs: ClassSpec, name: String): Boolean =
    try {
      provider.resolveMember(cs, name) match {
        case a: AttrLikeSpec => a.cond.repeat != NoRepeat
        case _ => false
      }
    } catch { case _: Throwable => false }

  /** Number of elements of repeated member `name` of `cs`, whose record is `obj`. */
  private def arraySize(cs: ClassSpec, name: String, obj: String, g: List[String]): ATr = {
    val a = provider.resolveMember(cs, name).asInstanceOf[AttrLikeSpec]
    a match {
      case p: ParseInstanceSpec =>
        env.instanceNotKept(cs, p).foreach(why => unsupported(s"parse instance `$name` used in an expression ($why)"))
      case _ =>
    }
    val comp = env.memberName(cs, a.id)
    val bs = env.memberBase(a.id)
    val has = if (a.cond.ifExpr.isDefined) List(s"$obj.${env.presenceName(cs, a.id)}") else Nil
    val code = AdaTranslator.repeatKind(a.dataType) match {
      case "slice" =>
        ops += "Length"
        s"Kaitai.Types.S64 (Kaitai.Types.Size ($obj.$comp) / ${AdaTranslator.elementSize(a.dataType)})"
      case _ => s"Kaitai.Types.S64 ($obj.${bs}_Count)"
    }
    int(code, 0, g ++ has, 0, S64Max)
  }

  private def toInteger(v: ATr, base: ATr): ATr = {
    val b = useBuffer()
    int(
      s"Kaitai.Strings.To_Integer ($b, ${v.code}, ${base.code})",
      0,
      v.guards ++ base.guards ++ List(s"Kaitai.Strings.To_Integer_OK ($b, ${v.code}, ${base.code})"),
      S64Min, S64Max, ub = true
    )
  }

  /**
    * `"text".to_i(base)` of a literal is known to the compiler. A text that is a number gives the number. Any other text
    * is a conversion error in every target, so the expression has no value: it is not defined, like a division by zero,
    * and its guard is `False`. A text that the targets read differently (white space, an underscore between digits,
    * characters that are not ASCII, a prefix such as `0x` that only some of them take) is rejected.
    */
  private def literalToInt(text: String, base: Int): ATr = {
    def digit(c: Char): Int =
      if (c >= '0' && c <= '9') c - '0'
      else if (c >= 'a' && c <= 'z') c - 'a' + 10
      else if (c >= 'A' && c <= 'Z') c - 'A' + 10
      else -1
    val ambiguous = text.exists(c => c > 127 || c <= ' ' || c == 127) ||
      text.indices.exists(i => text(i) == '_' && i > 0 && i + 1 < text.length && digit(text(i - 1)) >= 0 && digit(text(i + 1)) >= 0)
    if (ambiguous)
      unsupported("`to_i` of a string literal with white space, non-ASCII characters or an underscore between digits, which the targets read differently")
    val sign = if (text.startsWith("-") || text.startsWith("+")) 1 else 0
    val body = text.drop(sign)
    if (body.length > 2 && body(0) == '0' && "xXoObB".contains(body(1)) && (digit(body(1)) < 0 || digit(body(1)) >= base))
      unsupported("`to_i` of a string literal with a prefix such as `0x`, which only some targets take")
    if (body.isEmpty || body.exists(c => digit(c) < 0 || digit(c) >= base)) {
      ATr("0", 0, List("False"), VInt, 0, 0, isLiteral = false)
    } else {
      val v0 = body.foldLeft(BigInt(0))((acc, c) => acc * base + digit(c))
      val v = if (text.startsWith("-")) -v0 else v0
      if (v < S64Min || v > S64Max) unsupported(s"`to_i` of a string literal whose value $v does not fit into 64 bits")
      ATr(v.toString, if (v < 0) 1 else 0, Nil, VInt, v, v, isLiteral = true)
    }
  }

  /**
    * `s.substring (from, to)`: the characters of `s` from the position `from` up to, not including, `to`. The positions
    * are read as the Python target reads the bounds of a slice `s[from:to]` (Kaitai.Strings.Clamp_Offset): a negative
    * one counts from the end, one beyond the string is its end, and the result is empty if `to` is not after `from`.
    * The expression is defined wherever its operands are. A string that is a slice of the input gives a slice of it,
    * which is not copied; a literal with literal positions is folded; a made string (or a literal with positions that
    * are not literals) gives a made string with one more part.
    */
  private def substring(v: ATr, from: ATr, to: ATr): ATr = {
    val gs = dedupe(v.guards ++ from.guards ++ to.guards)
    def libEnc(enc: String): String = {
      val e = enc.toUpperCase
      if (e.startsWith("UTF-16") || e.startsWith("UTF-32") || AdaTranslator.MultiByte.contains(e))
        unsupported(s"`substring` of a string in $enc: the library walks over the characters of ASCII, UTF-8 and the encodings of one byte per character only")
      env.encodingName(enc, Nil)
    }
    v.vt match {
      case VStrLit(text) if from.isLiteral && to.isLiteral && from.guards.isEmpty && to.guards.isEmpty =>
        val cps = codePoints(text).toVector
        val n = BigInt(cps.size)
        def clamp(o: BigInt): Int = (if (o < 0) (o + n).max(0) else o.min(n)).toInt
        val (a, b) = (clamp(from.lo), clamp(to.lo))
        val r = new String((if (b > a) cps.slice(a, b) else Vector()).flatMap(c => Character.toChars(c)).toArray)
        guarded(ATr(r, 0, Nil, VStrLit(r), isLiteral = true), v)
      case VStr(enc) =>
        val e = libEnc(enc)
        val b = useBuffer()
        // the slice is part of the field, whose size a made value that uses it needs bounded
        val code = s"Kaitai.Strings.Substring ($b, ${v.code}, ${from.code}, ${to.code}, $e)"
        ATr(code, 0, gs, VStr(enc), hi = v.hi, native = Some((code, "Slice")), usesBuffer = true, members = v.member.toList ++ v.members)
      case VStrLit(_) | VMade(_) if isStrish(v) =>
        val (ps, enc) = strParts(v)
        libEnc(enc)
        mkMade(List(MSub(ps, from.code, to.code, enc)), true, enc, gs)
      case _ => unsupported("`substring` of something that is not a string")
    }
  }

  private def translateCall(func: Ast.expr, args: Seq[Ast.expr]): ATr = func match {
    case Ast.expr.Attribute(obj, Ast.identifier("to_i")) if args.size == 1 =>
      val v = translate(obj)
      v.vt match {
        case VStr(enc) =>
          byteWise(enc, "`.to_i`")
          toInteger(v, translate(args.head))
        case VMade(m) if m.isStr =>
          byteWise(m.enc, "`.to_i`")
          val b = translate(args.head)
          val mc = madeCode(v, "`.to_i` of")
          int(s"Kaitai.Texts.To_Integer ($mc, ${b.code})", 0, v.guards ++ b.guards ++ List(s"Kaitai.Texts.To_Integer_OK ($mc, ${b.code})"), S64Min, S64Max, ub = v.usesBuffer)
        case VStrLit(lit) =>
          val b = translate(args.head)
          if (!b.isLiteral || b.lo < 2 || b.lo > 36)
            unsupported("`to_i` of a string literal with a base that is not a literal between 2 and 36")
          guarded(literalToInt(lit, b.lo.toInt), v, b)
        case _ => unsupported("`to_i` with an argument on something but a string")
      }
    case Ast.expr.Attribute(obj, Ast.identifier("to_s")) if args.size == 1 && translate(obj).vt.isInstanceOf[VBytesLit] =>
      // the bytes are known, so the string is: decoded here
      val ov = translate(obj)
      val VBytesLit(bytes) = ov.vt
      val enc = translate(args.head).vt match {
        case VStrLit(e) => e
        case _ => unsupported("`to_s` with an encoding that is not a literal")
      }
      val text: String = enc.toUpperCase match {
        case "ASCII" | "US-ASCII" =>
          if (bytes.exists(_ > 127)) unsupported(s"`to_s` of constant bytes with a byte above 127 in the encoding $enc, in which they are no string")
          new String(bytes.map(_.toChar).toArray)
        case "UTF-8" =>
          val dec = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
          try dec.decode(java.nio.ByteBuffer.wrap(bytes.map(_.toByte).toArray)).toString
          catch { case _: java.nio.charset.CharacterCodingException => unsupported("`to_s` of constant bytes that are not valid UTF-8") }
        case "ISO-8859-1" | "ISO8859-1" | "LATIN1" | "ISO_8859-1" =>
          new String(bytes.map(_.toChar).toArray)
        case _ => unsupported(s"`to_s` of constant bytes in the encoding $enc (only ASCII, UTF-8 and ISO-8859-1 are decoded here)")
      }
      guarded(ATr(text, 0, Nil, VStrLit(text), isLiteral = true), ov)
    case Ast.expr.Attribute(obj, Ast.identifier("to_s")) if args.size == 1 && (translate(obj).vt match { case VMade(m) => !m.isStr; case _ => false }) =>
      // bytes that are made from integers, as a string: every byte must be a character of the encoding
      val ov = translate(obj)
      val VMade(m) = ov.vt
      val enc = translate(args.head).vt match {
        case VStrLit(e) => e
        case _ => unsupported("`to_s` with an encoding that is not a literal")
      }
      val e = normEnc(enc)
      val latin1 = Set("ISO-8859-1", "ISO8859-1", "LATIN1", "ISO_8859-1")
      if (e != "ASCII" && e != "UTF-8" && !latin1.contains(e))
        unsupported(s"`to_s` of bytes that are made from integers in the encoding $enc (only ASCII, UTF-8 and ISO-8859-1 are decoded here)")
      var guards = List[String]()
      m.parts.foreach {
        case MLit(b, _) => if (e != "ISO-8859-1" && b.exists(_ > 127)) unsupported(s"`to_s` of bytes with a byte above 127 in the encoding $enc, in which they are no string")
        case MByte(c, _, hi) => if (e != "ISO-8859-1" && hi > 127) guards = guards ++ List(s"$c <= 127")
        case _ => unsupported("`to_s` of bytes that are made from something but integers")
      }
      val res = mkMade(m.parts, true, if (e == "ISO-8859-1" || latin1.contains(e)) "ISO-8859-1" else "ASCII", ov.guards ++ guards)
      // a byte of ISO-8859-1 above 127 is not ASCII: the encoding of the result tells it
      res
    case Ast.expr.Attribute(obj, Ast.identifier("substring")) if args.size == 2 =>
      val v = translate(obj)
      val from = translate(args(0))
      val to = translate(args(1))
      requireInt(from)
      requireInt(to)
      substring(v, from, to)
    case Ast.expr.Attribute(_, Ast.identifier(m)) => unsupported(s"method `$m`")
    case _ => unsupported("call")
  }

  // ------------------------------------------------------------------ casts

  /**
    * `v.as<T>`. A cast changes the type that the compiler gives to the value and nothing else (the Python target
    * returns the value itself). A value of the type `T` is itself; an integer that lies within `T` is itself; the
    * field of a `switch-on`, where the case is `T`, is that case.
    */
  private def translateCast(v: Ast.expr, ty: Ast.typeId): ATr = {
    val shown = ty.names.mkString("::") + (if (ty.isArray) "[]" else "")
    if (ty.isArray)
      unsupported(s"cast to the array type `$shown` (an array that is made by an expression has no place in a record that keeps no memory of its own)")
    val target: DataType =
      try typeDetector.detectCastType(ty)
      catch { case e: Exception => unsupported(s"cast to `$shown`: ${e.getMessage}") }
    target match {
      case ut: UserType => castToUser(v, ut.classSpec.get, shown)
      case _: IntType =>
        val t = translate(v)
        t.vt match {
          case VInt | VEnum(_) =>
            val (lo, hi) = AdaTranslator.intInfo(target).map(i => (i._2, i._3)).getOrElse((S64Min, S64Max))
            if (t.lo < lo || t.hi > hi)
              unsupported(s"cast to `$shown` of an integer whose value can lie outside `$shown` (from ${t.lo} to ${t.hi}): the targets that convert " +
                "a cast of a number cut the value, the others (Python) keep it")
            t.copy(vt = VInt)
          case _ => unsupported(s"cast to `$shown` of something that is not an integer")
        }
      case _: BooleanType =>
        val t = translate(v)
        if (t.vt != VBool) unsupported(s"cast to `$shown` of something that is not a boolean")
        t
      case _: BytesType =>
        v match {
          case Ast.expr.List(elts) if elts.exists { case Ast.expr.IntNum(n) => n < 0 || n > 255; case _ => true } =>
            // bytes that the expression makes from integers
            val ts = elts.map(translate)
            val parts = ts.map { t =>
              t.vt match {
                case VInt | VEnum(_) =>
                  if (t.isLiteral && t.guards.isEmpty && t.lo >= 0 && t.lo <= 255) MLit(List(t.lo.toInt), 1)
                  else MByte(t.code, t.lo, t.hi)
                case _ => unsupported(s"cast to `$shown` of a list with an element that is not an integer")
              }
            }
            val range = ts.flatMap(t => if (t.isLiteral && t.lo >= 0 && t.lo <= 255 && t.guards.isEmpty) Nil
              else if (t.lo >= 0 && t.hi <= 255) Nil else List(s"${t.atom} in 0 .. 255"))
            return mkMade(parts, false, "", ts.flatMap(_.guards) ++ range)
          case _ =>
        }
        val t = translate(v)
        t.vt match {
          case VBytes | VBytesLit(_) => t
          case _ => unsupported(s"cast to `$shown` of something that is not bytes")
        }
      case _: StrType =>
        val t = translate(v)
        t.vt match {
          case VStr(_) | VStrLit(_) => t
          case _ => unsupported(s"cast to `$shown` of something that is not a string")
        }
      case _: FloatType => unsupported(s"cast to the float type `$shown`")
      case other => unsupported(s"cast to `$shown` ($other)")
    }
  }

  /**
    * The cast of `v` to the user type `target`. The field of a `switch-on` that has a case of that type is the value of
    * the case, and has no value where the field is another case (the other targets return the object of the other
    * type, or fail; here the accessor of the case is not defined, as for any value that is not there). A value that is
    * already of that type is itself. A value of another user type cannot become a `target`: a record of one type is
    * not a record of another.
    */
  private def castToUser(v: Ast.expr, target: ClassSpec, shown: String): ATr = {
    val cur = provider.nowClass
    // the field that is switched, and the value that has it
    val sw: Option[(ClassSpec, ATr, AttrSpec)] = v match {
      case Ast.expr.Name(id) if !id.name.startsWith("_") =>
        (try Some(provider.resolveMember(cur, id.name)) catch { case _: Throwable => None }) match {
          case Some(a: AttrSpec) if a.dataType.isInstanceOf[SwitchType] && a.cond.repeat == NoRepeat =>
            Some((cur, ATr(thisName, 0, Nil, VUser(cur)), a))
          case _ => None
        }
      case Ast.expr.Attribute(obj, id) if !id.name.startsWith("_") =>
        val o = translate(obj)
        o.vt match {
          case VUser(cs) =>
            (try Some(provider.resolveMember(cs, id.name)) catch { case _: Throwable => None }) match {
              case Some(a: AttrSpec) if a.dataType.isInstanceOf[SwitchType] && a.cond.repeat == NoRepeat => Some((cs, o, a))
              case _ => None
            }
          case _ => None
        }
      case _ => None
    }
    sw match {
      case Some((cs, obj, a)) =>
        if (!env.isStored(a)) unsupported(s"field `${a.id.humanReadable}` holds `contents`, which is checked but not stored")
        val st = a.dataType.asInstanceOf[SwitchType]
        val bs = env.memberBase(a.id)
        val pkg = env.packageOf(cs)
        val n = env.switchVariant(st, target) match {
          case Right(n) => n
          case Left(why) => unsupported(s"cast of the field `${a.id.humanReadable}` to `$shown`: $why")
        }
        val validGuard = if (knownValid.contains(obj.code)) Nil else List(s"$pkg.Valid (${obj.code})")
        val has = if (a.cond.ifExpr.isDefined) List(s"$pkg.${env.presenceName(cs, a.id)} (${obj.code})") else Nil
        // a membership test: it needs no `use type` for the enumeration of the other package
        val isCase = s"$pkg.${bs}_Case (${obj.code}) in $pkg.${bs}_Is_$n"
        ATr(s"$pkg.${bs}_As_$n (${obj.code})", 0, dedupe(obj.guards ++ validGuard ++ has ++ List(isCase)), VUser(target))
      case None =>
        val t = translate(v)
        t.vt match {
          case VUser(c) if c eq target => t
          case VUser(c) =>
            unsupported(s"cast of a value of the type `${c.nameAsStr}` to the type `$shown`: a record of one type cannot be read as another")
          case _ => unsupported(s"cast to the type `$shown` of something that is not a value of a type")
        }
    }
  }

  /** Attribute `attr` of the value `obj`, a user type `cs`. */
  private def memberOf(obj: ATr, cs: ClassSpec, attr: String): ATr = {
    if (attr == Identifier.PARENT || attr == Identifier.ROOT)
      unsupported(s"`$attr`")
    if (attr == Identifier.IO)
      unsupported("`_io` of a nested value")
    val member = provider.resolveMember(cs, attr)
    if (builderPaths && obj.code.startsWith(thisName + ".")) member match {
      case a: AttrSpec if a.cond.ifExpr.isEmpty && a.cond.repeat == NoRepeat && env.isStored(a) && !hasProcess(a.dataType) =>
        return fromValue(a.dataType, s"${obj.code}_${env.memberName(cs, a.id)}", Nil)
      case _ => unsupported(s"`$attr` of a nested value, which a builder does not keep")
    }
    val pkg = env.packageOf(cs)
    val validGuard = if (knownValid.contains(obj.code)) Nil else List(s"$pkg.Valid (${obj.code})")
    val g0 = obj.guards ++ validGuard
    val nm = env.memberName(cs, member.id)
    val bs = env.memberBase(member.id)
    member match {
      case p: ParamDefSpec =>
        fromAccessor(p.dataType, pkg, nm, bs, obj.code, g0)
      case a: AttrSpec =>
        if (!env.isStored(a))
          unsupported(s"field `$attr` holds `contents`, which is checked but not stored")
        if (hasProcess(a.dataType))
          unsupported(s"field `$attr` has `process`; its value exists only when it is asked for")
        val has = if (a.cond.ifExpr.isDefined) List(s"$pkg.${env.presenceName(cs, member.id)} (${obj.code})") else Nil
        a.cond.repeat match {
          case NoRepeat => fromAccessor(a.dataType, pkg, nm, bs, obj.code, g0 ++ has)
          case _ => unsupported(s"repeated field `$attr` of a nested value")
        }
      case v: ValueInstanceSpec =>
        if (env.valueInstanceIsU64(cs, v))
          unsupported(s"instance `$attr` of a nested value, which is an integer beyond 63 bits")
        if (env.valueInstanceUsesBuffer(cs, v))
          unsupported(s"instance `$attr` of a nested value needs the buffer")
        val has = if (env.valueInstanceHasGuard(cs, v)) List(s"$pkg.${env.presenceName(cs, member.id)} (${obj.code})") else Nil
        val g = g0 ++ has
        v.dataType match {
          case _: IntType =>
            int(s"$pkg.$nm (${obj.code})", 0, g, S64Min, S64Max)
          case _: BooleanType =>
            ATr(s"$pkg.$nm (${obj.code})", 0, dedupe(g), VBool)
          case et: EnumType =>
            ATr(s"$pkg.${bs}_Value (${obj.code})", 0, dedupe(g), VEnum(et.enumSpec.get))
          case _ => unsupported(s"instance `$attr` of a nested value that is not an integer, a boolean or an enumeration")
        }
      case _: ParseInstanceSpec =>
        unsupported(s"parse instance `$attr` of a nested value")
    }
  }

  private def fromAccessor(dt: DataType, pkg: String, nm: String, bs: String, obj: String, g: List[String]): ATr = dt match {
    case _: SwitchType => unsupported(s"field `$nm` whose type depends on a value")
    case _: EnumType => fromValue(dt, s"$pkg.${bs}_Value ($obj)", g)
    case FloatMultiType(w, _) => floatField(w.width, s"$pkg.${bs}_Bits ($obj)", g)
    case _ => fromValue(dt, s"$pkg.$nm ($obj)", g)
  }

  // ------------------------------------------------------------- operators

  private def translateUnary(op: Ast.unaryop, v: ATr): ATr = op match {
    case Ast.unaryop.Not =>
      if (v.vt != VBool) unsupported("`not` of a value that is not a boolean")
      // `not true` is known when the code is generated, so that a conditional expression on it chooses its branch
      if (v.isLiteral && v.guards.isEmpty && (v.code == "True" || v.code == "False"))
        ATr(if (v.code == "True") "False" else "True", 0, Nil, VBool, isLiteral = true)
      else ATr(s"not ${v.atom}", 2, v.guards, VBool)
    case Ast.unaryop.Minus if v.vt == VFloat =>
      flt(s"-${v.atom}", 1, v.guards, v.mag, v.usesBuffer, v.flit.map(-_))
    case Ast.unaryop.Minus =>
      requireInt(v)
      ops += "S64"
      val guard = if (v.lo > S64Min) Nil else List(s"Kaitai.Arithmetic.Negate_OK (${v.code})")
      int(s"-${v.atom}", 1, v.guards ++ guard, -v.hi, -v.lo, v.usesBuffer)
    case Ast.unaryop.Invert =>
      requireInt(v)
      // the unary minus of the literal needs the operators of S64
      ops += "S64"
      int(s"Kaitai.Arithmetic.Bit_Xor (${v.code}, -1)", 0, v.guards, -v.hi - 1, -v.lo - 1, v.usesBuffer)
  }

  /**
    * The value of `~` or `<<`, computed in S64, cut to the width of the result type of `e` where that type is `u4`:
    * both can set bits above the width of their operands (Kaitai Struct 2.0, integer types in expressions). A `u8`
    * result is left as it is: its values above 2**63-1 have no representation in S64.
    */
  private def truncated(e: Ast.expr, t: ATr): ATr = typeDetector.detectType(e) match {
    case IntMultiType(false, Width4, _) if t.lo < 0 || t.hi > U32Max =>
      int(s"Kaitai.Arithmetic.Bit_And (${t.code}, 16#FFFF_FFFF#)", 0, t.guards, 0, U32Max, t.usesBuffer)
    case _ => t
  }

  private def requireInt(v: ATr): Unit = v.vt match {
    case VInt | VEnum(_) =>
    case VU64Lit(n) => unsupported(literalTooBig(n))
    case VFloat => unsupported("a floating-point number in an operation on integers (`~`, `%`, a shift or a bit operation)")
    case _ => unsupported("arithmetic on something that is not an integer")
  }

  private def translateBin(op: Ast.operator, l: ATr, r: ATr): ATr = {
    (l.vt, r.vt) match {
      case (VStrLit(a), VStrLit(b)) if op == Ast.operator.Add =>
        return guarded(ATr(a + b, 0, Nil, VStrLit(a + b), isLiteral = true), l, r)
      case _ if op == Ast.operator.Add && isStrish(l) && isStrish(r) =>
        val (pl, el) = strParts(l)
        val (pr, er) = strParts(r)
        return mkMade(pl ++ pr, true, joinEnc(List(el, er), "`+` of"), l.guards ++ r.guards)
      case (VStr(_) | VStrLit(_) | VMade(_), _) | (_, VStr(_) | VStrLit(_) | VMade(_)) =>
        unsupported("string concatenation with something that is not a string, or an operator on a string that is not `+`")
      case _ =>
    }
    if (l.vt == VFloat || r.vt == VFloat) return floatBin(op, l, r)
    requireInt(l)
    requireInt(r)
    val g = l.guards ++ r.guards
    val ub = l.usesBuffer || r.usesBuffer
    if (l.isLiteral && r.isLiteral) {
      val folded: Option[BigInt] = op match {
        case Ast.operator.Add => Some(l.lo + r.lo)
        case Ast.operator.Sub => Some(l.lo - r.lo)
        case Ast.operator.Mult => Some(l.lo * r.lo)
        case _ => None
      }
      folded.filter(v => v >= S64Min && v <= S64Max).foreach { v =>
        return ATr(v.toString, if (v < 0) 1 else 0, Nil, VInt, v, v, isLiteral = true)
      }
    }
    op match {
      case Ast.operator.Add =>
        ops += "S64"
        val (lo, hi) = (l.lo + r.lo, l.hi + r.hi)
        if (inS64(lo, hi))
          int(s"${wrapOp(l, 1)} + ${wrapOp(r, 0)}", 1, g, lo, hi, ub)
        else
          int(s"${wrapOp(l, 1)} + ${wrapOp(r, 0)}", 1, g ++ List(s"Kaitai.Arithmetic.Add_OK (${l.code}, ${r.code})"), lo, hi, ub)
      case Ast.operator.Sub =>
        ops += "S64"
        val (lo, hi) = (l.lo - r.hi, l.hi - r.lo)
        if (inS64(lo, hi))
          int(s"${wrapOp(l, 1)} - ${wrapOp(r, 0)}", 1, g, lo, hi, ub)
        else
          int(s"${wrapOp(l, 1)} - ${wrapOp(r, 0)}", 1, g ++ List(s"Kaitai.Arithmetic.Subtract_OK (${l.code}, ${r.code})"), lo, hi, ub)
      case Ast.operator.Mult =>
        val corners = List(l.lo * r.lo, l.lo * r.hi, l.hi * r.lo, l.hi * r.hi)
        val guard = if (inHalf(l) && inHalf(r)) Nil else List(s"Kaitai.Arithmetic.Multiply_OK (${l.code}, ${r.code})")
        int(s"Kaitai.Arithmetic.Multiply (${l.code}, ${r.code})", 0, g ++ guard, corners.min, corners.max, ub)
      case Ast.operator.Div =>
        val excludesZero = r.lo > 0 || r.hi < 0
        val safe = excludesZero && (r.lo > -1 || r.hi < -1 || l.lo > S64Min)
        val guard = if (safe) Nil else List(s"Kaitai.Arithmetic.Divide_OK (${l.code}, ${r.code})")
        val (lo, hi) =
          if (r.lo > 0) {
            val cs = List(l.lo / r.lo, l.lo / r.hi, l.hi / r.lo, l.hi / r.hi)
            (cs.min, cs.max)
          } else (S64Min, S64Max)
        int(s"Kaitai.Arithmetic.Divide (${l.code}, ${r.code})", 0, g ++ guard, lo, hi, ub)
      case Ast.operator.Mod =>
        val guard = if (r.lo > 0) Nil else List(s"Kaitai.Arithmetic.Modulo_OK (${r.code})")
        val hi = if (r.lo > 0) r.hi - 1 else S64Max
        int(s"Kaitai.Arithmetic.Modulo (${l.code}, ${r.code})", 0, g ++ guard, 0, hi, ub)
      case Ast.operator.LShift if r.lo == r.hi && r.lo >= 0 && r.lo <= 62 && inS64(l.lo << r.lo.toInt, l.hi << r.lo.toInt) =>
        // No bit is lost, so the shift is the product with a power of two, which the provers know and which needs no
        // bound of Bit_Shift_Left
        val factor = BigInt(1) << r.lo.toInt
        int(s"Kaitai.Arithmetic.Multiply (${l.code}, $factor)", 0, g, l.lo << r.lo.toInt, l.hi << r.lo.toInt, ub)
      case Ast.operator.LShift =>
        val guard = if (r.lo >= 0 && r.hi <= 63) Nil else List(s"Kaitai.Arithmetic.Shift_OK (${r.code})")
        val (lo, hi) =
          if (l.lo >= 0 && r.lo >= 0 && r.hi <= 63 && l.hi << r.hi.toInt <= S64Max) (BigInt(0), l.hi << r.hi.toInt)
          else (S64Min, S64Max)
        int(s"Kaitai.Arithmetic.Bit_Shift_Left (${l.code}, ${r.code})", 0, g ++ guard, lo, hi, ub)
      case Ast.operator.RShift if l.lo >= 0 && r.lo == r.hi && r.lo >= 0 && r.lo <= 62 =>
        // The quotient by a power of two, which the provers know and which gives the range of the result
        val factor = BigInt(1) << r.lo.toInt
        int(s"Kaitai.Arithmetic.Divide (${l.code}, $factor)", 0, g, l.lo >> r.lo.toInt, l.hi >> r.lo.toInt, ub)
      case Ast.operator.RShift =>
        val guard = if (r.lo >= 0 && r.hi <= 63) Nil else List(s"Kaitai.Arithmetic.Shift_OK (${r.code})")
        val (lo, hi) =
          if (l.lo >= 0 && r.lo >= 0 && r.hi <= 63) (l.lo >> r.hi.toInt, l.hi >> r.lo.toInt)
          else if (l.lo >= 0) (BigInt(0), l.hi)
          else (S64Min, S64Max)
        int(s"Kaitai.Arithmetic.Bit_Shift_Right (${l.code}, ${r.code})", 0, g ++ guard, lo, hi, ub)
      case Ast.operator.BitAnd =>
        val (lo, hi) =
          if (l.lo >= 0 && r.lo >= 0) (BigInt(0), l.hi.min(r.hi))
          else if (r.lo >= 0) (BigInt(0), r.hi)
          else if (l.lo >= 0) (BigInt(0), l.hi)
          else (S64Min, S64Max)
        int(s"Kaitai.Arithmetic.Bit_And (${l.code}, ${r.code})", 0, g, lo, hi, ub)
      case Ast.operator.BitOr | Ast.operator.BitXor =>
        val name = if (op == Ast.operator.BitOr) "Kaitai.Arithmetic.Bit_Or" else "Kaitai.Arithmetic.Bit_Xor"
        val (lo, hi) =
          if (l.lo >= 0 && r.lo >= 0) {
            val bits = l.hi.max(r.hi).bitLength
            (BigInt(0), (BigInt(1) << bits) - 1)
          } else (S64Min, S64Max)
        int(s"$name (${l.code}, ${r.code})", 0, g, lo, hi, ub)
    }
  }

  private def bytesCode(t: ATr): String = t.vt match {
    case VBytesLit(_) => t.code
    case _ =>
      val b = useBuffer()
      s"$b (${t.atom}.First .. ${t.atom}.Last)"
  }

  /** The result of the comparison if the ranges of the operands decide it for every value, and neither can fail */
  private def decided(op: Ast.cmpop, l: ATr, r: ATr): Option[Boolean] = {
    val (alwaysTrue, alwaysFalse) = op match {
      case Ast.cmpop.Lt => (l.hi < r.lo, l.lo >= r.hi)
      case Ast.cmpop.LtE => (l.hi <= r.lo, l.lo > r.hi)
      case Ast.cmpop.Gt => (l.lo > r.hi, l.hi <= r.lo)
      case Ast.cmpop.GtE => (l.lo >= r.hi, l.hi < r.lo)
      case Ast.cmpop.Eq => (false, l.hi < r.lo || l.lo > r.hi)
      case Ast.cmpop.NotEq => (l.hi < r.lo || l.lo > r.hi, false)
    }
    if (alwaysTrue) Some(true) else if (alwaysFalse) Some(false) else None
  }

  private def translateCompare(op: Ast.cmpop, l: ATr, r: ATr): ATr = {
    val g = l.guards ++ r.guards
    val ub = l.usesBuffer || r.usesBuffer
    val opStr = op match {
      case Ast.cmpop.Eq => "="
      case Ast.cmpop.NotEq => "/="
      case Ast.cmpop.Lt => "<"
      case Ast.cmpop.LtE => "<="
      case Ast.cmpop.Gt => ">"
      case Ast.cmpop.GtE => ">="
    }
    def isEq = op == Ast.cmpop.Eq || op == Ast.cmpop.NotEq
    def negate(code: String) = if (op == Ast.cmpop.NotEq) s"not $code" else code
    // an unsigned integer as a value of U64, as stored; the condition that it fits S64 does not apply
    def u64(t: ATr): Option[(String, List[String])] = t.vt match {
      case VU64Lit(n) => Some((s"Kaitai.Types.U64 ($n)", Nil))
      case VInt | VEnum(_) =>
        if (t.isLiteral && t.lo >= 0) Some((s"Kaitai.Types.U64 (${t.code})", Nil))
        else t.native match {
          case Some((code, ty)) if t.code == s"Kaitai.Types.S64 ($code)" =>
            ty match {
              case "U64" => Some((code, List(s"Kaitai.Arithmetic.Fits ($code)")))
              case "U8" | "U16" | "U32" => Some((s"Kaitai.Types.U64 ($code)", Nil))
              case _ => None
            }
          case _ => None
        }
      case _ => None
    }
    def isBig(t: ATr) = t.vt.isInstanceOf[VU64Lit]
    (l.vt, r.vt) match {
      case _ if (l.vt == VFloat || r.vt == VFloat) && isNumber(l.vt) && isNumber(r.vt) =>
        val (a, b) = (asFloat(l), asFloat(r))
        (a.flit, b.flit) match {
          case (Some(x), Some(y)) =>
            val res = op match {
              case Ast.cmpop.Eq => x == y
              case Ast.cmpop.NotEq => x != y
              case Ast.cmpop.Lt => x < y
              case Ast.cmpop.LtE => x <= y
              case Ast.cmpop.Gt => x > y
              case Ast.cmpop.GtE => x >= y
            }
            ATr(if (res) "True" else "False", 0, Nil, VBool, isLiteral = true)
          case _ => ATr(s"${wrapOp(a, 1)} $opStr ${wrapOp(b, 1)}", 2, dedupe(a.guards ++ b.guards), VBool, usesBuffer = ub)
        }
      case (VU64Lit(a), VU64Lit(b)) =>
        val c = a.compare(b)
        val res = op match {
          case Ast.cmpop.Eq => c == 0
          case Ast.cmpop.NotEq => c != 0
          case Ast.cmpop.Lt => c < 0
          case Ast.cmpop.LtE => c <= 0
          case Ast.cmpop.Gt => c > 0
          case Ast.cmpop.GtE => c >= 0
        }
        ATr(if (res) "True" else "False", 0, Nil, VBool, isLiteral = true)
      case _ if isBig(l) || isBig(r) =>
        (u64(l), u64(r)) match {
          case (Some((lc, lg)), Some((rc, rg))) =>
            ops += "U64"
            val gs = g.filterNot(x => lg.contains(x) || rg.contains(x))
            ATr(s"$lc $opStr $rc", 2, dedupe(gs), VBool, usesBuffer = ub)
          case _ =>
            unsupported("comparison of an integer literal beyond 63 bits with something that is not an unsigned integer field or a literal (integers are computed in 64 bits with a sign)")
        }
      case ((VInt | VEnum(_)), (VInt | VEnum(_))) if l.isLiteral && r.isLiteral =>
        val c = l.lo.compare(r.lo)
        val res = op match {
          case Ast.cmpop.Eq => c == 0
          case Ast.cmpop.NotEq => c != 0
          case Ast.cmpop.Lt => c < 0
          case Ast.cmpop.LtE => c <= 0
          case Ast.cmpop.Gt => c > 0
          case Ast.cmpop.GtE => c >= 0
        }
        ATr(if (res) "True" else "False", 0, Nil, VBool, isLiteral = true)
      case ((VInt | VEnum(_)), (VInt | VEnum(_))) if g.isEmpty && decided(op, l, r).isDefined =>
        ATr(if (decided(op, l, r).get) "True" else "False", 0, Nil, VBool, isLiteral = true)
      case ((VInt | VEnum(_)), (VInt | VEnum(_))) =>
        ops += "S64"
        ATr(s"${wrapOp(l, 1)} $opStr ${wrapOp(r, 1)}", 2, dedupe(g), VBool, usesBuffer = ub)
      case (VBool, VBool) if l.isLiteral && r.isLiteral && g.isEmpty && isEq &&
          Set("True", "False")(l.code) && Set("True", "False")(r.code) =>
        // two literals: decided here, as for integers (the compiler of Ada warns of a condition that is always False)
        ATr(if ((l.code == r.code) == (op == Ast.cmpop.Eq)) "True" else "False", 0, Nil, VBool, isLiteral = true)
      case (VBool, VBool) =>
        ATr(s"${wrapOp(l, 1)} $opStr ${wrapOp(r, 1)}", 2, dedupe(g), VBool, usesBuffer = ub)
      case (VMade(_), _) | (_, VMade(_)) => madeCompare(op, l, r)
      case (VStr(enc), VStrLit(s)) if isEq =>
        ATr(negate(strLiteral(l, s, enc)), 2, dedupe(g), VBool, usesBuffer = true)
      case (VStrLit(s), VStr(enc)) if isEq =>
        ATr(negate(strLiteral(r, s, enc)), 2, dedupe(g), VBool, usesBuffer = true)
      case (VStr(e1), VStr(e2)) if isEq =>
        // equal strings in the same encoding are equal bytes, since the parser has checked that they are valid
        if (e1.toUpperCase != e2.toUpperCase && !(AdaTranslator.AsciiOrUtf8.contains(e1.toUpperCase) && AdaTranslator.AsciiOrUtf8.contains(e2.toUpperCase)))
          unsupported(s"comparison of a string in $e1 with a string in $e2")
        val b = useBuffer()
        ATr(negate(s"Kaitai.Byte_Arrays.Equal ($b, ${l.code}, ${bytesCode(r)})"), 2, dedupe(g), VBool, usesBuffer = true)
      case (VStrLit(a), VStrLit(b)) if isEq =>
        guarded(ATr(if ((a == b) == (op == Ast.cmpop.Eq)) "True" else "False", 0, Nil, VBool, isLiteral = true), l, r)
      case (VBytesLit(a), VBytesLit(b)) =>
        // both are known: the bytes compare one by one as unsigned numbers, and a shorter array that is the start of
        // the other is the less
        val c = a.zipAll(b, -1, -1).map { case (x, y) => x.compare(y) }.find(_ != 0).getOrElse(0)
        val res = op match {
          case Ast.cmpop.Eq => c == 0
          case Ast.cmpop.NotEq => c != 0
          case Ast.cmpop.Lt => c < 0
          case Ast.cmpop.LtE => c <= 0
          case Ast.cmpop.Gt => c > 0
          case _ => c >= 0
        }
        guarded(ATr(if (res) "True" else "False", 0, Nil, VBool, isLiteral = true), l, r)
      case ((VBytes | VBytesLit(_)), (VBytes | VBytesLit(_))) =>
        val b = useBuffer()
        if (isEq) {
          (l.vt, r.vt) match {
            case (VBytesLit(_), _) =>
              ATr(negate(s"Kaitai.Byte_Arrays.Equal ($b, ${r.code}, ${l.code})"), 2, dedupe(g), VBool, usesBuffer = true)
            case _ =>
              ATr(negate(s"Kaitai.Byte_Arrays.Equal ($b, ${l.code}, ${bytesCode(r)})"), 2, dedupe(g), VBool, usesBuffer = true)
          }
        } else {
          ops += "Byte_Arrays.Order"
          val order = op match {
            case Ast.cmpop.Lt => "= Kaitai.Byte_Arrays.Less"
            case Ast.cmpop.LtE => "/= Kaitai.Byte_Arrays.Greater"
            case Ast.cmpop.Gt => "= Kaitai.Byte_Arrays.Greater"
            case _ => "/= Kaitai.Byte_Arrays.Less"
          }
          ATr(s"Kaitai.Byte_Arrays.Compare (${bytesCode(l)}, ${bytesCode(r)}) $order", 2, dedupe(g), VBool, usesBuffer = true)
        }
      case (VStr(enc), VStrLit(lit)) =>
        orderable(enc)
        ATr(orderCode(op, bytesCode(l), aggregate(encodeLiteral(lit, enc))), 2, dedupe(g), VBool, usesBuffer = true)
      case (VStrLit(lit), VStr(enc)) =>
        orderable(enc)
        ATr(orderCode(op, aggregate(encodeLiteral(lit, enc)), bytesCode(r)), 2, dedupe(g), VBool, usesBuffer = true)
      case (VStr(e1), VStr(e2)) =>
        orderable(e1)
        orderable(e2)
        if (e1.toUpperCase != e2.toUpperCase && !(AdaTranslator.AsciiOrUtf8.contains(e1.toUpperCase) && AdaTranslator.AsciiOrUtf8.contains(e2.toUpperCase)))
          unsupported(s"comparison of a string in $e1 with a string in $e2")
        useBuffer()
        ATr(orderCode(op, bytesCode(l), bytesCode(r)), 2, dedupe(g), VBool, usesBuffer = true)
      case (VStrLit(a), VStrLit(b)) =>
        val ca = codePoints(a)
        val cb = codePoints(b)
        val c = ca.zipAll(cb, -1, -1).map { case (x, y) => x.compare(y) }.find(_ != 0).getOrElse(0)
        val res = op match {
          case Ast.cmpop.Lt => c < 0
          case Ast.cmpop.LtE => c <= 0
          case Ast.cmpop.Gt => c > 0
          case _ => c >= 0
        }
        guarded(ATr(if (res) "True" else "False", 0, Nil, VBool, isLiteral = true), l, r)
      case (a, bb) => unsupported(s"comparison of $a with $bb")
    }
  }

  /**
    * Strings in these encodings are ordered like their bytes, because the byte order of UTF-8 is the order of the code
    * points and every byte of ISO-8859-1 is a code point. For other encodings it is not.
    */
  private def orderable(enc: String): Unit =
    if (!AdaTranslator.byteOrderIsCharOrder(enc))
      unsupported(s"ordering of a string in $enc, whose byte order is not the order of its characters")

  private def orderCode(op: Ast.cmpop, left: String, right: String): String = {
    ops += "Byte_Arrays.Order"
    val order = op match {
      case Ast.cmpop.Lt => "= Kaitai.Byte_Arrays.Less"
      case Ast.cmpop.LtE => "/= Kaitai.Byte_Arrays.Greater"
      case Ast.cmpop.Gt => "= Kaitai.Byte_Arrays.Greater"
      case _ => "/= Kaitai.Byte_Arrays.Less"
    }
    s"Kaitai.Byte_Arrays.Compare ($left, $right) $order"
  }

  /**
    * Strings are compared, and their digits are read, byte by byte. That is the comparison of the characters only
    * where a character of the literal is one byte, which it is not in UTF-16 and UTF-32.
    */
  private def byteWise(enc: String, what: String): Unit =
    if (enc.toUpperCase.startsWith("UTF-16") || enc.toUpperCase.startsWith("UTF-32")) unsupported(s"$what of a string in $enc")

  /**
    * The comparison of the string `s` in encoding `enc` with the literal `lit`. A literal of printable ASCII in an
    * encoding of one byte per character is compared with `Equal_Literal`. Any other is encoded here into the bytes
    * of the encoding of the string and compared as bytes, which is the comparison of the characters because the
    * parser has checked that the string is valid, and each string has only one encoding.
    */
  private def strLiteral(s: ATr, lit: String, enc: String): String = {
    val b = useBuffer()
    val e = enc.toUpperCase
    val wide = e == "UTF-16LE" || e == "UTF-16BE" || e == "UTF-32LE" || e == "UTF-32BE"
    if (!wide && lit.forall(c => c >= 32 && c <= 126))
      s"Kaitai.Strings.Equal_Literal ($b, ${s.code}, \"${lit.replace("\"", "\"\"")}\")"
    else
      s"Kaitai.Byte_Arrays.Equal ($b, ${s.code}, ${aggregate(encodeLiteral(lit, enc))})"
  }

  /** The characters of a string as Unicode code points; a surrogate that is not half of a pair is no text. */
  private def codePoints(lit: String): List[Int] = {
    val out = scala.collection.mutable.ListBuffer[Int]()
    var i = 0
    while (i < lit.length) {
      val c = lit.charAt(i)
      if (Character.isHighSurrogate(c) && i + 1 < lit.length && Character.isLowSurrogate(lit.charAt(i + 1))) {
        out += 0x10000 + ((c - 0xD800) << 10) + (lit.charAt(i + 1) - 0xDC00)
        i += 2
      } else if (Character.isSurrogate(c)) {
        unsupported("string literal that is not valid Unicode text (a lone surrogate)")
      } else {
        out += c.toInt
        i += 1
      }
    }
    out.toList
  }

  /**
    * The bytes of `lit` in the encoding `enc`, for the encodings that can be encoded here without a table: ASCII,
    * UTF-8, ISO-8859-1, UTF-16LE, UTF-16BE, UTF-32LE and UTF-32BE. A character that the encoding cannot represent is an error: the
    * string would be different from any string in that encoding. In any other encoding only ASCII characters are
    * encoded, as the one byte they are in every encoding that is based on ASCII.
    */
  def encodeLiteral(lit: String, enc: String): List[Int] = {
    val cps = codePoints(lit)
    def cannot(): Nothing = unsupported(s"string literal with a character that a string in $enc cannot hold or that the Ada backend cannot encode in it (it encodes ASCII, UTF-8, ISO-8859-1, UTF-16LE, UTF-16BE, UTF-32LE, UTF-32BE, Shift_JIS and IBM437, and for other encodings only ASCII characters)")
    enc.toUpperCase match {
      case "ASCII" | "US-ASCII" =>
        cps.map(c => if (c < 128) c else cannot())
      case "ISO-8859-1" | "ISO8859-1" | "LATIN1" | "ISO_8859-1" =>
        cps.map(c => if (c < 256) c else cannot())
      case "UTF-8" =>
        cps.flatMap { c =>
          if (c < 0x80) List(c)
          else if (c < 0x800) List(0xC0 | (c >> 6), 0x80 | (c & 0x3F))
          else if (c < 0x10000) List(0xE0 | (c >> 12), 0x80 | ((c >> 6) & 0x3F), 0x80 | (c & 0x3F))
          else List(0xF0 | (c >> 18), 0x80 | ((c >> 12) & 0x3F), 0x80 | ((c >> 6) & 0x3F), 0x80 | (c & 0x3F))
        }
      case u @ ("UTF-16LE" | "UTF-16BE") =>
        val units = cps.flatMap { c =>
          if (c < 0x10000) List(c)
          else { val v = c - 0x10000; List(0xD800 + (v >> 10), 0xDC00 + (v & 0x3FF)) }
        }
        units.flatMap(w => if (u == "UTF-16LE") List(w & 0xFF, w >> 8) else List(w >> 8, w & 0xFF))
      case u @ ("UTF-32LE" | "UTF-32BE") =>
        cps.flatMap { c =>
          val b = List(c & 0xFF, (c >> 8) & 0xFF, (c >> 16) & 0xFF, 0)
          if (u == "UTF-32LE") b else b.reverse
        }
      case "SHIFT_JIS" => jvmEncode(enc, "Shift_JIS", cps, Set(0x2014), cannot)
      case "IBM437" => jvmEncode(enc, "IBM437", cps, Set(), cannot)
      case _ =>
        cps.map(c => if (c < 128) c else cannot())
    }
  }

  /**
    * The bytes of `cps` in a character set that the JVM has, for an encoding whose strings are equal exactly when
    * their bytes are: the decoding of the other targets (the codecs `shift_jis` and `cp437` of Python) gives each
    * character from one sequence of bytes only, and the JVM maps every character to that sequence (compared for every
    * one- and two-byte sequence and every code point, see docs/codegen.md). A character is refused if it is not in
    * the set, if the JVM does not decode its bytes to it again (U+00A5 and U+203E become 0x5C and 0x7E in Shift_JIS,
    * which are other characters), and if it is in `differs`, the characters that the two tables map differently
    * (U+2014: the JVM puts it at 0x815C, Python has U+2015 there).
    */
  private def jvmEncode(enc: String, javaName: String, cps: List[Int], differs: Set[Int], cannot: () => Nothing): List[Int] = {
    val cs = try java.nio.charset.Charset.forName(javaName) catch {
      case _: Exception => unsupported(s"string literal in $enc: this Java has no character set $javaName to encode it with")
    }
    cps.flatMap { c =>
      if (differs.contains(c)) cannot()
      val s = new String(Character.toChars(c))
      val encoder = cs.newEncoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
      val bytes = try {
        val bb = encoder.encode(java.nio.CharBuffer.wrap(s))
        val a = new Array[Byte](bb.remaining())
        bb.get(a)
        a
      } catch { case _: java.nio.charset.CharacterCodingException => cannot() }
      val decoder = cs.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
      val back = try decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString
        catch { case _: java.nio.charset.CharacterCodingException => cannot() }
      if (back != s) cannot()
      bytes.toList.map(_ & 0xFF)
    }
  }

  private def translateBoolOp(op: Ast.boolop, values: Seq[ATr]): ATr = {
    values.foreach(v => if (v.vt != VBool) unsupported("`and`/`or` of something that is not a boolean"))
    val (kw, name) = op match {
      case Ast.boolop.And => ("and then", "and")
      case Ast.boolop.Or => ("or else", "or")
    }
    // the guards of later operands apply only if the earlier ones did not decide
    var guards = List[String]()
    var seen = List[ATr]()
    values.foreach { v =>
      if (seen.isEmpty) {
        guards = guards ++ v.guards
      } else if (v.guards.nonEmpty) {
        val prefix = seen.map(_.code)
        val cond0 = if (prefix.size == 1) wrapOp(seen.head, 2) else prefix.map(c => s"($c)").mkString(s" $kw ")
        val cond = if (op == Ast.boolop.And) cond0 else s"not (${cond0})"
        guards = guards ++ List(s"(if $cond then ${conj(v.guards)})")
      }
      seen = seen :+ v
    }
    val code = values.map(v => if (v.prec >= 3) s"(${v.code})" else v.code).mkString(s" $kw ")
    ATr(code, 3, dedupe(guards), VBool, usesBuffer = values.exists(_.usesBuffer))
  }

  /** Bytes (of the input, a literal or made) */
  private def isBytesish(t: ATr): Boolean = t.vt match {
    case VBytes | VBytesLit(_) | VProc(_) => true
    case VMade(m) => !m.isStr
    case _ => false
  }

  /** The parts of bytes */
  private def bytesParts(t: ATr): List[MP] = t.vt match {
    case VBytesLit(b) => List(MLit(b.toList, b.size))
    case VBytes => List(slicePart(t, ""))
    case VMade(m) if !m.isStr => m.parts
    case VProc(p) => List(p)
    case _ => unsupported("something that is not bytes where bytes are made")
  }

  /**
    * `c ? a : b` where the branches are not integers, booleans or floats. A condition that is known when the code is
    * generated chooses the branch, and the other branch is not translated where it cannot be (Python does not evaluate
    * it either); the others are the choice between two slices, a made value, or two values of a type.
    */
  private def translateIfExp(c: ATr, ae: Ast.expr, be: Ast.expr): ATr = {
    val known = c.vt == VBool && c.isLiteral && c.guards.isEmpty && (c.code == "True" || c.code == "False")
    if (!known) return translateIf(c, translateBranch(ae), translateBranch(be))
    val pick = c.code == "True"
    def attempt(e: Ast.expr, chosen: Boolean): Either[AdaUnsupported, ATr] =
      try Right(translateBranch(e)) catch { case u: AdaUnsupported if !chosen => Left(u) }
    val ta = attempt(ae, pick)
    val tb = attempt(be, !pick)
    (ta, tb) match {
      case (Right(a), Right(b)) =>
        // the processed field that is not chosen is of another type (an opaque type, which has a class of its own for each field)
        val (chosen, other) = if (pick) (a, b) else (b, a)
        if (other.vt.isInstanceOf[VProcUser] && chosen.vt.isInstanceOf[VUser] && !userClass(chosen.vt).exists(x => userClass(other.vt).exists(_ eq x))) chosen
        else translateIf(c, a, b)
      case (Right(a), Left(u)) => if (pick && !isNumberOrBool(a)) a else throw u
      case (Left(u), Right(b)) => if (!pick && !isNumberOrBool(b)) b else throw u
      case (Left(u), Left(_)) => throw u
    }
  }

  /** A branch of a conditional expression; the bytes of a field with `process` are one only here, as a part of a made value */
  private def translateBranch(e: Ast.expr): ATr = e match {
    case Ast.expr.Name(id) if processedBytes(provider.nowClass, id.name).isDefined =>
      processedPart(provider.nowClass, processedBytes(provider.nowClass, id.name).get)
    case Ast.expr.Name(id) if processedUser(provider.nowClass, id.name).isDefined =>
      val cs = provider.nowClass
      val a = processedUser(cs, id.name).get
      env.processedUserNotSupported(cs, a).foreach(why => unsupported(why))
      val has = if (a.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(cs, a.id)}") else Nil
      ATr(env.memberName(cs, a.id), 0, has, VProcUser(a.dataType.asInstanceOf[UserTypeFromBytes].classSpec.get, env.memberName(cs, a.id)), usesBuffer = true)
    case _ => translate(e)
  }

  /** A field of a user type with `process` that is neither repeated nor of a type that depends on a value */
  private def processedUser(cs: ClassSpec, name: String): Option[AttrSpec] =
    try provider.resolveMember(cs, name) match {
      case a: AttrSpec if a.cond.repeat == NoRepeat =>
        a.dataType match {
          case ut: UserTypeFromBytes if ut.process.isDefined && ut.classSpec.isDefined => Some(a)
          case _ => None
        }
      case _ => None
    } catch { case _: Throwable => None }

  /**
    * The bytes of the field `a` with `process`, which a conditional expression chooses: the raw bytes with the processing
    * of the field done where the value is made. Only the processing that keeps the size and needs no array of its own
    * is generated: `xor` with an integer or with bytes that the description gives, `rol` and `ror`.
    */
  private def processedPart(cs: ClassSpec, a: AttrSpec): ATr = {
    val bt = a.dataType.asInstanceOf[BytesType]
    if (!env.isStored(a)) unsupported(s"field `${a.id.humanReadable}` holds `contents`, which is checked but not stored")
    val has = if (a.cond.ifExpr.isDefined) List(s"$thisName.${env.presenceName(cs, a.id)}") else Nil
    val raw = s"$thisName.${env.memberName(cs, a.id)}"
    val bound = bt match {
      case BytesLimitType(sz, None, false, None, _) =>
        try {
          val t = translate(sz)
          if ((t.vt == VInt || t.vt.isInstanceOf[VEnum]) && t.hi >= 0 && t.hi <= TextLimit) Some(t.hi.toInt) else None
        } catch { case _: AdaUnsupported => None }
      case _ => None
    }
    if (bound.isDefined) env.requireSizeBound(cs, a)
    val name = a.id.humanReadable
    val (op, key, lit, guards) = bt.process.get match {
      case ProcessXor(k) =>
        val t = translate(k)
        t.vt match {
          case VInt | VEnum(_) if t.isLiteral && t.lo >= 0 && t.lo <= 255 => ("xor1c", "", List(t.lo.toInt), t.guards)
          case VInt | VEnum(_) if t.isLiteral => unsupported(s"`process: xor` of the field `$name` with the key ${t.lo}, which is not usable as a key (0 .. 255)")
          case VInt | VEnum(_) =>
            ("xor1", t.code, Nil, t.guards ++ (if (t.lo >= 0 && t.hi <= 255) Nil else List(s"${t.atom} in 0 .. 255")))
          case VBytesLit(bs) if bs.nonEmpty => ("xorn", "", bs.toList, t.guards)
          case _ => unsupported(s"`process: xor` of the field `$name` with a key that is a field of bytes or an empty array, in a conditional expression")
        }
      case ProcessRotate(left, amount) =>
        val t = translate(amount)
        t.vt match {
          case VInt | VEnum(_) if t.isLiteral =>
            val n = (((t.lo % 8) + 8) % 8).toInt
            ("rotc", "", List(if (left) n else (8 - n) % 8), t.guards)
          case VInt | VEnum(_) => (if (left) "rol" else "ror", t.code, Nil, t.guards)
          case _ => unsupported(s"`rol`/`ror` of the field `$name` with an amount that is not an integer")
        }
      case ProcessZlib => unsupported(s"`process: zlib` of the field `$name` in a conditional expression: the size of the processed bytes is not that of the field")
      case _ => unsupported(s"a custom `process` of the field `$name` in a conditional expression: the size of the processed bytes is not that of the field")
    }
    ops += "Length"
    useBuffer()
    ATr(raw, 0, dedupe(has ++ guards), VProc(MProc(raw, bound, op, key, lit)), usesBuffer = true)
  }

  private def isNumberOrBool(t: ATr): Boolean = t.vt match {
    case VInt | VEnum(_) | VBool | VFloat | VU64Lit(_) => true
    case _ => false
  }

  /** The class of a value of a user type, or of the field with `process` that is one */
  private def userClass(t: VT): Option[ClassSpec] = t match {
    case VUser(x) => Some(x)
    case VProcUser(x, _) => Some(x)
    case _ => None
  }

  private def translateIf(c: ATr, a: ATr, b: ATr): ATr = {
    if (c.vt != VBool) unsupported("conditional on something that is not a boolean")
    // a condition that is a literal chooses the branch
    val simple = (a.vt, b.vt) match {
      case ((VInt | VEnum(_) | VBool), (VInt | VEnum(_) | VBool)) => true
      case (VUser(x), VUser(y)) => x eq y
      case _ => (isMadeOrLit(a) && isMadeOrLit(b)) || (isBytesish(a) && isBytesish(b)) || (isStrish(a) && isStrish(b))
    }
    if (c.isLiteral && simple)
      return (if (c.code == "True") a else b)
    if ((a.vt == VFloat) != (b.vt == VFloat) && isNumber(a.vt) && isNumber(b.vt)) {
      if (c.isLiteral) return asFloat(if (c.code == "True") a else b)
      return translateIf(c, asFloat(a), asFloat(b))
    }
    val ga = conj(a.guards)
    val gb = conj(b.guards)
    val cond = c.code
    val cg = (a.guards.isEmpty, b.guards.isEmpty) match {
      case (true, true) => Nil
      case (false, true) => List(s"(if $cond then $ga)")
      case (true, false) => List(s"(if not ${c.atom} then $gb)")
      case (false, false) => List(s"(if $cond then $ga else $gb)")
    }
    val guards = dedupe(c.guards ++ cg)
    val ub = c.usesBuffer || a.usesBuffer || b.usesBuffer
    (a.vt, b.vt) match {
      case ((VInt | VEnum(_)), (VInt | VEnum(_))) =>
        val vt = (a.vt, b.vt) match {
          case (VEnum(s), VEnum(_)) => VEnum(s)
          case _ => VInt
        }
        ATr(s"(if $cond then ${a.code} else ${b.code})", 0, guards, vt, a.lo.min(b.lo), a.hi.max(b.hi), usesBuffer = ub)
      case (VBool, VBool) =>
        ATr(s"(if $cond then ${a.code} else ${b.code})", 0, guards, VBool, usesBuffer = ub)
      case (VFloat, VFloat) =>
        flt(s"(if $cond then ${a.code} else ${b.code})", 0, guards, math.max(a.mag, b.mag), ub)
      case (VBytes, VBytes) =>
        // both are slices of the buffer: the slice of the one that the condition chooses, which is not copied
        useBuffer()
        ATr(s"Kaitai.Types.Slice'(if $cond then ${a.code} else ${b.code})", 0, guards, VBytes, lo = S64Min, hi = a.hi.max(b.hi), usesBuffer = true,
          member = None, members = a.member.toList ++ a.members ++ b.member.toList ++ b.members)
      case (VStr(ea), VStr(eb)) if normEnc(ea) == normEnc(eb) =>
        useBuffer()
        ATr(s"Kaitai.Types.Slice'(if $cond then ${a.code} else ${b.code})", 0, guards, VStr(ea), lo = S64Min, hi = a.hi.max(b.hi), usesBuffer = true,
          member = None, members = a.member.toList ++ a.members ++ b.member.toList ++ b.members)
      case (VUser(x), VUser(y)) if x eq y =>
        ATr(s"(if $cond then ${a.code} else ${b.code})", 0, guards, VUser(x), usesBuffer = ub)
      case _ if userClass(a.vt).exists(x => userClass(b.vt).exists(_ eq x)) && (a.vt.isInstanceOf[VProcUser] || b.vt.isInstanceOf[VProcUser]) =>
        // a value that its accessor makes from the processed bytes, in an array of the caller: only an accessor can have it
        ATr("", 0, guards, VCondUser(userClass(a.vt).get, cond, a, b), usesBuffer = true)
      case (VUser(x), VUser(y)) =>
        unsupported(s"conditional expression between values of the types ${x.nameAsStr} and ${y.nameAsStr}")
      case _ if isMadeOrLit(a) && isMadeOrLit(b) || (isStrish(a) && isStrish(b)) =>
        // a string of the parts of one or of the other, chosen when it is made
        val (pa, ea) = strParts(a)
        val (pb, eb) = strParts(b)
        mkMade(List(MCond(c.code, pa, pb)), true, joinEnc(List(ea, eb), "a conditional expression between"), guards)
      case _ if isBytesish(a) && isBytesish(b) =>
        mkMade(List(MCond(c.code, bytesParts(a), bytesParts(b))), false, "", guards)
      case _ =>
        val bytesish = (x: ATr) => x.vt match { case VBytes | VStr(_) | VBytesLit(_) | VStrLit(_) | VMade(_) => true; case _ => false }
        if (bytesish(a) && bytesish(b))
          unsupported("conditional expression between a string and bytes, or between strings in different encodings")
        unsupported("conditional expression that is not an integer or a boolean")
    }
  }
}
