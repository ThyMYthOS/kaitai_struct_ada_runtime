package io.kaitai.struct

import io.kaitai.struct.datatype.DataType._
import io.kaitai.struct.datatype._
import io.kaitai.struct.exprlang.Ast
import io.kaitai.struct.format._
import io.kaitai.struct.languages.components.{LanguageCompiler, LanguageCompilerStatic}
import io.kaitai.struct.problems.KSYParseError
import io.kaitai.struct.translators._

import scala.collection.mutable
import scala.collection.mutable.ListBuffer

/**
  * Generates an Ada/SPARK parser, as two files `<id>.ads` and `<id>.adb`,
  * following the rules of docs/codegen.md of the Kaitai Struct Ada runtime.
  * It walks the class tree itself instead of using the callbacks of
  * [[LanguageCompiler]].
  */
class AdaClassCompiler(classSpecs: ClassSpecs, topClass: ClassSpec, config: RuntimeConfig) extends AbstractCompiler with AdaTranslatorEnv {
  import AdaClassCompiler._

  val provider = new ClassTypeProvider(classSpecs, topClass)
  val tr = new AdaTranslator(provider, this)

  // ------------------------------------------------------------------ errors

  private def fail(path: List[String], msg: String): Nothing =
    throw KSYParseError.withText(s"not supported by the Ada backend: $msg", path)

  private def guard[A](path: List[String])(f: => A): A =
    try f catch {
      case u: AdaUnsupported => fail(path, u.getMessage)
    }

  // ------------------------------------------------------------------- names

  def base(raw: String): String = {
    val parts = raw.split("_+").filter(_.nonEmpty).map(w => w.head.toUpper + w.tail)
    val n = parts.mkString("_")
    if (n.isEmpty) "X" else if (n.head.isDigit) "N" + n else n
  }

  /** The names of the packages of other descriptions, which a name of the description must not take */
  private lazy val importedNames: Set[String] =
    classSpecs.keys.map(k => base(k).toLowerCase).toSet ++ foreignRoots.map(_.toLowerCase)

  private def isReserved(n: String): Boolean =
    Reserved.contains(n.toLowerCase) || n.toLowerCase == topAdaName.toLowerCase || importedNames.contains(n.toLowerCase)

  private def plain(raw: String): String = plainIn(provider.nowClass, raw)

  private def plainIn(cs: ClassSpec, raw: String): String =
    if (takesOtherName(cs, raw)) otherNames(cs).getOrElse(raw, base(raw) + "_Field") else base(raw)

  /** The name of the description cannot be the Ada name as it is: it is reserved, derived, or not one identifier of its own */
  private def takesOtherName(cs: ClassSpec, raw: String): Boolean = {
    val b = base(raw)
    isReserved(b) || raw.endsWith("_") || raw.contains("__") || derivedNames(cs).contains(b.toLowerCase) || b.toLowerCase.startsWith("eval_")
  }

  private val otherNamesMemo = mutable.Map[String, Map[String, String]]()

  /**
    * The Ada names of the members of the type that cannot have their own: `X_Field`, or `X_Field_2` and so on where
    * that is the name of another member (a field `x_raw_field` beside `x_raw`, which gives way to the bytes of `x`) or a
    * derived name. The members are gone over in the order of the description, so the names do not depend on the use.
    */
  private def otherNames(cs: ClassSpec): Map[String, String] = otherNamesMemo.getOrElseUpdate(cs.nameAsStr, {
    val raws = (cs.params.map(p => idRaw(p.id)) ++ cs.seq.map(a => idRaw(a.id)) ++ cs.instances.keys.map(idRaw)).distinct
    val (other, own) = raws.partition(takesOtherName(cs, _))
    val taken = mutable.Set[String]() ++ own.map(base(_).toLowerCase)
    other.map { raw =>
      val b = base(raw)
      def free(c: String): Boolean = !taken.contains(c.toLowerCase) && !derivedNames(cs).contains(c.toLowerCase) && !isReserved(c)
      val name = (Iterator(s"${b}_Field") ++ Iterator.from(2).map(i => s"${b}_Field_$i")).find(free).get
      taken += name.toLowerCase
      raw -> name
    }.toMap
  })

  private val derivedMemo = mutable.Map[String, Set[String]]()

  /** Names that the generated code derives in the declarative region of a type; an identifier of the description must not equal one. */
  private def derivedNames(cs: ClassSpec): Set[String] = derivedMemo.getOrElseUpdate(cs.nameAsStr, {
    val out = mutable.Set[String]()
    def memberNames(id: Identifier, dt: DataType, isInstance: Boolean): Unit = {
      val b = base(idRaw(id))
      List("Has_", "Get_", "Parse_").foreach(pre => out += (pre + b).toLowerCase)
      List("_count", "_first", "_cursor", "_value", "_bits", "_case", "_kind", "_variant", "_expected", "_io", "_is_none", "_raw", "_window")
        .foreach(suf => out += (b + suf).toLowerCase)
      if (config.readWrite) { out += s"${b}_span".toLowerCase; out += s"${b}_elements".toLowerCase; out += s"set_$b".toLowerCase; out += s"set_${b}_value".toLowerCase; out += s"set_${b}_bits".toLowerCase }
      out += s"parse_${b}_element".toLowerCase
      out += s"${b}_first_element".toLowerCase
      out += s"${b}_last_element".toLowerCase
      out += s"${b}_min_element".toLowerCase
      out += s"${b}_max_element".toLowerCase
      keptElems(cs).getOrElse(b, Nil).filter(_ > 0).foreach(k => out += s"${b}_element_$k".toLowerCase)
      dt match {
        case st: SwitchType =>
          st.cases.values.foreach {
            case ut: UserType =>
              val y = variantBase(ut.classSpec.get)
              out += s"${b}_as_$y".toLowerCase
              out += s"${b}_is_$y".toLowerCase
            case _ =>
              List("bytes", "str").foreach { y => out += s"${b}_as_$y".toLowerCase; out += s"${b}_is_$y".toLowerCase }
          }
        case _ =>
      }
    }
    cs.params.foreach(p => memberNames(p.id, p.dataType, false))
    cs.seq.foreach(a => memberNames(a.id, a.dataType, false))
    cs.instances.foreach { case (id, i) => memberNames(id, i.dataType, true) }
    // the position at which `Parse` read a parse instance that the `seq` needs, for `Write`
    if (config.readWrite)
      cs.instances.foreach {
        case (id, p: ParseInstanceSpec) =>
          if (try keptAt(cs, p) catch { case _: AdaUnsupported => false }) out += (base(idRaw(id)) + "_at").toLowerCase
        case _ =>
      }
    cs.types.keys.foreach(t => out += (base(t) + "_type").toLowerCase)
    if (config.readWrite) { out += "check"; out += "builder"; out += "current"; out += "write_root_instances" }
    refsOf(cs).foreach(r => out += r.adaName.toLowerCase)
    if (isRecursive(cs)) out += "depth"
    cs.seq.foreach(a => if (isLate(cs, a) || isConverted(cs, a)) out += (base(idRaw(a.id)) + "_start").toLowerCase)
    cs.enums.foreach { case (n, e) =>
      val en = base(n) + "_Enum"
      out += en.toLowerCase; out += s"is_$en".toLowerCase; out += s"to_$en".toLowerCase; out += "to_integer"
      e.map.values.foreach(v => out += s"${base(n)}_${base(v.name)}".toLowerCase)
    }
    out.toSet
  })

  private def paramName(raw: String): String = {
    val b = plain(raw)
    if (ParamReserved.contains(b.toLowerCase)) b + "_Field" else b
  }

  private def idRaw(id: Identifier): String = id match {
    case NamedIdentifier(n) => n
    case InstanceIdentifier(n) => n
    case NumberedIdentifier(i) => s"unnamed_$i"
    case SpecialIdentifier(n) => n.stripPrefix("_")
    case other => other.humanReadable.stripPrefix("_")
  }

  override def memberName(cs: ClassSpec, id: Identifier): String = plainIn(cs, idRaw(id))
  override def memberBase(id: Identifier): String = base(idRaw(id))

  /** Name of the function (and component) that tells whether a member exists: `Has_X`, unless a member has that name. */
  private def hasNmIn(cs: ClassSpec, bs: String): String = {
    s"Has_$bs"
  }
  private def hasNm(bs: String): String = hasNmIn(provider.nowClass, bs)
  override def presenceName(cs: ClassSpec, id: Identifier): String = hasNmIn(cs, base(idRaw(id)))

  private lazy val topAdaName: String = base(topClass.name.head)

  private def typePkg(name: String): String = base(name) + "_Type"

  /** The package of a type: nested in the package of the description, or a package of another description */
  override def packageOf(cs: ClassSpec): String =
    // the top-level type inside its own package is also named by the package: `Pkg.T`, `Pkg.Valid`
    if (cs eq topClass) topAdaName
    else if (cs.name.head == topClass.name.head) cs.name.tail.map(typePkg).mkString(".")
    else fullPackageOf(cs)

  /** The full name of the package of a type, also for the top-level type of the description being compiled */
  def fullPackageOf(cs: ClassSpec): String = (base(cs.name.head) :: cs.name.tail.map(typePkg)).mkString(".")

  private def enumLit(spec: EnumSpec, label: String): String = s"${base(spec.name.last)}_${base(label)}"
  private def enumTy(spec: EnumSpec): String = s"${base(spec.name.last)}_Enum"

  override def enumTypeName(spec: EnumSpec): String = {
    val owner = spec.name.dropRight(1)
    val prefix =
      if (owner.head != topClass.name.head) (base(owner.head) :: owner.tail.map(typePkg)).mkString(".") + "."
      else if (owner.size <= 1) ""
      else owner.tail.map(typePkg).mkString(".") + "."
    prefix + enumTy(spec)
  }

  override def encodingName(enc: String, path: List[String]): String = enc.toUpperCase match {
    case "ASCII" | "US-ASCII" => "Kaitai.Strings.US_ASCII"
    case "UTF-8" => "Kaitai.Strings.UTF_8"
    case "UTF-16LE" => "Kaitai.Strings.UTF_16LE"
    case "UTF-16BE" => "Kaitai.Strings.UTF_16BE"
    case "UTF-32LE" => "Kaitai.Strings.UTF_32LE"
    case "UTF-32BE" => "Kaitai.Strings.UTF_32BE"
    case e if e.startsWith("UTF-16") || e.startsWith("UTF-32") || e.startsWith("UCS") || e.startsWith("UTF-7") =>
      throw new AdaUnsupported(s"encoding $enc")
    case _ if !EncodingList.canonicalSet.contains(enc) =>
      // Without this a misspelt name would be taken for an encoding of one byte per character, which accepts everything.
      throw new AdaUnsupported(s"encoding `$enc`, which is not one that Kaitai Struct knows")
    case _ => "Kaitai.Strings.Single_Byte"
  }

  private def isContents(a: AttrLikeSpec): Boolean = a match {
    case at: AttrSpec =>
      at.cond.repeat == NoRepeat && (at.dataType match {
        case BytesLimitType(Ast.expr.IntNum(n), None, false, None, None) =>
          at.valid match {
            case Some(ValidationEq(Ast.expr.List(elts))) =>
              elts.size == n && elts.forall(_.isInstanceOf[Ast.expr.IntNum])
            case _ => false
          }
        case _ => false
      })
    case _ => false
  }

  override def isStored(attr: AttrLikeSpec): Boolean = !isContents(attr)

  // ------------------------------------------------------ value instance info

  private val instInfo = mutable.Map[(String, String), (Boolean, Boolean)]()

  /** A value instance that is an integer literal above the largest S64 (and below 2**64): it is a U64, and nothing else uses it */
  private def bigLiteral(v: ValueInstanceSpec): Option[BigInt] = v.value match {
    case Ast.expr.IntNum(n) if n > AdaTranslator.S64Max && n <= AdaTranslator.U64Max && v.ifExpr.isEmpty => Some(n)
    case _ => None
  }

  override def valueInstanceIsU64(cs: ClassSpec, inst: ValueInstanceSpec): Boolean = bigLiteral(inst).isDefined

  private def valueInfo(cs: ClassSpec, v: ValueInstanceSpec): (Boolean, Boolean) =
    if (bigLiteral(v).isDefined) (false, false)
    else if (withNow(cs)(aliasedParseInstance(cs, v.value, 0)).isDefined) (false, true)
    else instInfo.getOrElseUpdate((cs.nameAsStr, v.id.name), {
      val saved = provider.nowClass
      provider.nowClass = cs
      try {
        val t2 = new AdaTranslator(provider, this)
        t2.valueIo = true
        val t = guard(v.path)(t2.translate(v.value))
        var guards = t.guards
        var ub = t.usesBuffer
        v.ifExpr.foreach { c =>
          val ct = guard(v.path)(t2.translate(c))
          guards = ct.guards ++ guards
          ub = ub || ct.usesBuffer
        }
        val isSlice = v.dataType match {
          case _: BytesType | _: StrType => t.vt match { case VBytesLit(_) | VStrLit(_) | VMade(_) => false; case _ => true }
          case ut: UserType => ut.classSpec.exists(hasBelongs)
          case _ => false
        }
        (v.ifExpr.isDefined || guards.nonEmpty, ub || isSlice)
      } finally provider.nowClass = saved
    })

  /** The bytes of a value instance that are known when the code is generated, and the constant of the package that holds them */
  private case class ConstInfo(name: String, bytes: List[Int], own: Boolean)

  private val constMemo = mutable.Map[(String, String), Option[ConstInfo]]()

  /**
    * The constant that a value instance of bytes or a string is: the bytes (a string in UTF-8) that its expression
    * stands for, which are known when the code is generated, and the name of the constant of the package that holds
    * them. An instance that is another constant under another name has the constant of that one (`own` is false).
    */
  private def constantOf(cs: ClassSpec, v: ValueInstanceSpec): Option[ConstInfo] = {
    val key = (cs.nameAsStr, v.id.name)
    constMemo.get(key) match {
      case Some(r) => r
      case None =>
        val r: Option[ConstInfo] = v.dataType match {
          case _: BytesType | _: StrType =>
            withNow(cs) {
              val t2 = new AdaTranslator(provider, this)
              t2.valueIo = true
              val t = try Some(t2.translate(v.value)) catch { case _: AdaUnsupported => None }
              t.flatMap { t =>
                val bytes: Option[List[Int]] = t.vt match {
                  case VBytesLit(b) => Some(b.toList)
                  case VStrLit(s) => Some(tr.encodeLiteral(s, "UTF-8"))
                  case _ => None
                }
                bytes.map(b => t.constName match {
                  case Some(n) => ConstInfo(n, b, own = false)
                  case None => ConstInfo(s"${base(idRaw(v.id))}_Constant", b, own = true)
                })
              }
            }
          case _ => None
        }
        constMemo(key) = r
        r
    }
  }

  override def constantName(cs: ClassSpec, inst: ValueInstanceSpec): Option[String] = constantOf(cs, inst).map(_.name)

  // ------------------------------------------------------------ made values

  /** The most bytes of a made value whose size the description does not bound, for which the tests of the compiler give an array */
  private val MadeTestSize = 1024

  private val madeMemo = mutable.Map[(String, String), Option[Made]]()

  /** The made value that a value instance of bytes or a string is (see "Made bytes and strings" of docs/codegen.md), if it is one */
  private def madeOf(cs: ClassSpec, v: ValueInstanceSpec): Option[Made] = {
    val key = (cs.nameAsStr, v.id.name)
    madeMemo.getOrElseUpdate(key, v.dataType match {
      case _: BytesType | _: StrType =>
        withNow(cs) {
          val t2 = new AdaTranslator(provider, this)
          t2.valueIo = true
          val t = try Some(t2.translate(v.value)) catch { case _: AdaUnsupported => None }
          t.flatMap(x => x.vt match { case VMade(m) => Some(m); case _ => None })
        }
      case _ => None
    })
  }

  /** The most bytes of a made value (an array that holds it), as the tests of the compiler need it, if the instance is one */
  def valueInstanceMadeSize(cs: ClassSpec, inst: ValueInstanceSpec): Option[Int] = madeOf(cs, inst).map(_.bound.getOrElse(MadeTestSize))

  /** The encoding that a made string is in, as the tests of the compiler name it */
  def valueInstanceMadeEncoding(cs: ClassSpec, inst: ValueInstanceSpec): Option[String] =
    madeOf(cs, inst).filter(_.isStr).map(m => if (m.enc == "ASCII") "UTF-8" else m.enc)

  /** A function that makes a value from its leaves, which the packages that need it declare */
  private case class MadeFn(name: String, spec: List[String], body: List[String])

  private val madeFns = mutable.LinkedHashMap[String, MadeFn]()

  /** The fields of a type (by name) whose size `Valid` states, because a made value needs it */
  private val sizeBounded = mutable.Map[String, mutable.LinkedHashSet[String]]()

  override def requireSizeBound(cs: ClassSpec, a: AttrSpec): Unit =
    sizeBounded.getOrElseUpdate(cs.nameAsStr, mutable.LinkedHashSet[String]()) += a.id.humanReadable

  /** What a function that makes a value is given for a leaf: where it lies in a branch that is not taken, a value that the function accepts */
  private def madeArg(l: MLeaf): String = {
    val default = l.kind match {
      case 'S' => "(First => 1, Last => 0)"
      case 'I' => if (l.lo <= 0 && l.hi >= 0) "0" else if (l.lo > 0) l.lo.toString else s"(${l.hi})"
      case 'B' | 'A' => "0"
      case _ => "False"
    }
    if (l.path.isEmpty) l.code else s"(if ${l.path.map(c => s"($c)").mkString(" and then ")} then ${l.code} else $default)"
  }

  override def madeCall(m: Made, buffer: String): String = {
    val key = Made.shape(m.parts)
    val fn = madeFns.getOrElseUpdate(key, buildMadeFn(m, madeFns.size + 1))
    val args = (if (m.hasSlices) List(buffer) else Nil) ++ m.leaves.map(madeArg)
    if (args.isEmpty) fn.name else s"${fn.name} (${args.mkString(", ")})"
  }

  /** Statements that make the parts, one call of `Kaitai.Composing` after the other (the first failure is kept in `ok`) */
  private def appendLines(parts: List[MP], work: String, last: String, ok: String, names: Iterator[String], depth: Iterator[Int]): List[String] =
    parts.flatMap {
      case MLit(b, _) if b.isEmpty => Nil
      case MLit(b, _) =>
        if (b.forall(x => x >= 32 && x <= 126)) List(s"${KC}Append_Literal ($work, $last, \"${b.map(_.toChar).mkString.replace("\"", "\"\"")}\", $ok);")
        else if (b.size == 1) List(s"${KC}Append_Byte ($work, $last, ${b.head}, $ok);")
        else List(s"${KC}Append_Bytes ($work, $last, ${KT}Bytes'${AdaTranslator.aggregate(b)}, $ok);")
      case MSlice(_, _, _) => List(s"${KC}Append_Slice ($work, $last, Buffer, ${names.next()}, $ok);")
      case MProc(_, _, op, _, lit) =>
        val src = names.next()
        val call = op match {
          case "xor1" => s"${KC}Append_Xor_One ($work, $last, Buffer, $src, ${KT}Byte (${names.next()}), $ok);"
          case "xor1c" => s"${KC}Append_Xor_One ($work, $last, Buffer, $src, ${lit.head}, $ok);"
          case "xorn" => s"${KC}Append_Xor_Many ($work, $last, Buffer, $src, ${KT}Bytes'${AdaTranslator.aggregate(lit)}, $ok);"
          case "rotc" => s"${KC}Append_Rotated ($work, $last, Buffer, $src, ${lit.head}, $ok);"
          case "rol" => s"${KC}Append_Rotated ($work, $last, Buffer, $src, Integer (Kaitai.Arithmetic.Modulo (${names.next()}, 8)), $ok);"
          case _ => s"${KC}Append_Rotated ($work, $last, Buffer, $src, Integer (8 - Kaitai.Arithmetic.Modulo (${names.next()}, 8)), $ok);"
        }
        List(call)
      case MInt(_, _, _) => List(s"${KC}Append_Integer ($work, $last, ${names.next()}, $ok);")
      case MByte(_, _, _) => List(s"${KC}Append_Byte ($work, $last, ${KT}Byte (${names.next()}), $ok);")
      case MRev(ps, bw) =>
        opTypes += "Length"
        val st = s"Start_${depth.next()}"
        val inner = appendLines(ps, work, last, ok, names, depth)
        List("declare", s"   $st : constant ${KT}Length := $last;", "begin") ++ ind(inner) ++
          ind(List(s"if $ok then", s"   ${KC}${if (bw) "Reverse_Bytes" else "Reverse_Characters"} ($work, (First => $st + 1, Last => $last));", "end if;")) ++
          List("end;")
      case MSub(ps, _, _, enc) =>
        opTypes += "Length"
        val st = s"Start_${depth.next()}"
        val inner = appendLines(ps, work, last, ok, names, depth)
        val from = names.next()
        val to = names.next()
        List("declare", s"   $st : constant ${KT}Length := $last;", "begin") ++ ind(inner) ++
          ind(List(s"if $ok then", s"   ${KC}Keep_Substring ($work, $last, $st, $from, $to, ${encodingName(enc, Nil)});", "end if;")) ++
          List("end;")
      case MCond(_, a, b) =>
        val c = names.next()
        val x = ind(appendLines(a, work, last, ok, names, depth))
        val y = ind(appendLines(b, work, last, ok, names, depth))
        List(s"if $c then") ++ (if (x.isEmpty) List("   null;") else x) ++ (if (y.isEmpty) Nil else "else" :: y) ++ List("end if;")
    }

  /** The function that makes a value: a `Kaitai.Texts.Text` of the capacity that the description bounds, from the leaves as parameters */
  private def buildMadeFn(m: Made, n: Int): MadeFn = {
    val name = s"Make_$n"
    val ty = s"${name}_Text"
    val cap = m.bound.get
    val leaves = m.leaves
    val names = leaves.indices.map(i => s"P${i + 1}").toList
    val params = (if (m.hasSlices) List(s"Buffer : ${KT}Bytes") else Nil) ++ leaves.zip(names).map { case (l, pn) =>
      s"$pn : " + (l.kind match { case 'S' => s"${KT}Slice"; case 'C' => "Boolean"; case _ => s"${KT}S64" })
    }
    val pre = leaves.zip(names).flatMap { case (l, pn) =>
      l.kind match {
        case 'S' => List(s"${KT}Within ($pn, Buffer) and then ${KT}Size ($pn) <= ${l.bound}")
        case 'I' => if (l.lo <= BigInt(Long.MinValue) && l.hi >= BigInt(Long.MaxValue)) Nil else List(s"$pn in ${l.lo} .. ${l.hi}")
        case 'B' => List(s"$pn in 0 .. 255")
        case _ => Nil
      }
    }
    opTypes += "Length"
    // the number of bytes of a substring of UTF-8 follows from the characters that it holds, not from the sizes of the leaves
    // (the bound in S64, so that the `use type` of S64, which the size of the leaves put in the operators, is used)
    val post = try s"$name'Result.Size = ${KT}Length (${tr.sizeCode(m.parts, false, names.iterator)})"
    catch { case _: AdaUnsupported => tr.ops += "S64"; s"${KT}S64 ($name'Result.Size) <= $cap" }
    val head = s"function $name (${params.mkString("; ")}) return $ty"
    val spec = List(s"subtype $ty is ${KX}Text ($cap);", "", head) ++
      (if (pre.isEmpty) List(s"with Post => $post;") else List("with", s"  Pre  => ${pre.mkString("\n and then ")},", s"  Post => $post;")) ++ List("")
    val lines = appendLines(m.parts, "Result.Data", "Last", "OK", names.iterator, Iterator.from(1))
    val body = List(s"$head is", s"   Result : $ty;", s"   Last   : ${KT}Length := 0;", "   OK     : Boolean := True;", "begin") ++ ind(lines) ++
      List("   pragma Assert (OK);", "   Result.Size := Last;", "   return Result;", s"end $name;", "")
    MadeFn(name, spec, body)
  }

  /** The number of bytes of a value instance of bytes or a string that is a constant (its accessors write it to an array of the caller), if it is one */
  def valueInstanceConstantSize(cs: ClassSpec, inst: ValueInstanceSpec): Option[Int] =
    constantOf(cs, inst).map(_.bytes.size).orElse(valueInstanceMadeSize(cs, inst))

  private def withNow[A](cs: ClassSpec)(f: => A): A = {
    val saved = provider.nowClass
    provider.nowClass = cs
    try f finally provider.nowClass = saved
  }

  /** True if the value instance is a parse instance that `Parse` does not keep, so that it is a procedure */
  def valueInstanceIsProcedure(cs: ClassSpec, inst: ValueInstanceSpec): Boolean =
    withNow(cs)(aliasedParseInstance(cs, inst.value, 0)).isDefined

  /** True if the value instance is the choice between a field of a user type and the same field with `process`: a procedure with a `Result` and an array of the caller */
  def valueInstanceIsCondUser(cs: ClassSpec, inst: ValueInstanceSpec): Boolean =
    withNow(cs) {
      try {
        val t2 = new AdaTranslator(provider, this)
        t2.valueIo = true
        t2.translate(inst.value).vt.isInstanceOf[VCondUser]
      } catch { case _: Throwable => false }
    }

  override def valueInstanceHasGuard(cs: ClassSpec, inst: ValueInstanceSpec): Boolean = valueInfo(cs, inst)._1
  override def valueInstanceUsesBuffer(cs: ClassSpec, inst: ValueInstanceSpec): Boolean = valueInfo(cs, inst)._2

  // ------------------------------------------------------------ class analysis

  private def userTypesOf(cs: ClassSpec): List[ClassSpec] = {
    def ofType(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserType => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(ofType)
      case _ => Nil
    }
    cs.seq.flatMap(a => ofType(a.dataType)) ++ cs.params.flatMap(p => ofType(wholeTypeOf(cs, p))) ++
      cs.instances.values.toList.flatMap {
        case p: ParseInstanceSpec => ofType(p.dataType)
        case _ => Nil
      }
  }

  /** All classes of the compilation: the nested types, the types that they use, also those of imported descriptions. */
  private lazy val allClasses: List[ClassSpec] = {
    val seen = ListBuffer[ClassSpec]()
    def visit(c: ClassSpec): Unit =
      if (!seen.exists(_ eq c)) {
        seen += c
        c.types.values.foreach(visit)
        userTypesOf(c).foreach(visit)
      }
    visit(topClass)
    seen.toList
  }

  // ------------------------------------------------------------ foreign code

  /** The processes of a field, whatever its type: a field of bytes, a string, a type or a case of a switch */
  private def processesOf(dt: DataType): List[ProcessExpr] = dt match {
    case b: BytesType => b.process.toList
    case StrFromBytesType(b, _, _) => b.process.toList
    case ut: UserTypeFromBytes => ut.process.toList
    case st: SwitchType => st.cases.values.toList.flatMap(processesOf)
    case _ => Nil
  }

  private def attrsOf(cs: ClassSpec): List[AttrLikeSpec] =
    cs.seq ++ cs.instances.values.toList.collect { case p: ParseInstanceSpec => p }

  /** The packages that hand-written code provides: the opaque types and the custom processes, by their full names */
  private lazy val foreignPackages: List[String] = foreignPackagesOf(allClasses)

  /** The foreign packages that the given classes call: those of their opaque types and custom processes */
  private def foreignPackagesOf(classes: List[ClassSpec]): List[String] = {
    val procs = classes.filter(c => !c.meta.isOpaque).flatMap(c => attrsOf(c).flatMap(a => processesOf(a.dataType))).collect {
      case ProcessCustom(name, _) => name.map(base).mkString(".")
    }
    val types = classes.filter(c => !c.meta.isOpaque).flatMap(c => attrsOf(c).flatMap(a => opaqueOf(a.dataType))).map(fullPackageOf)
    (types ++ procs).distinct.sorted
  }

  private def opaqueOf(dt: DataType): List[ClassSpec] = dt match {
    case ut: UserType => ut.classSpec.filter(_.meta.isOpaque).toList
    case st: SwitchType => st.cases.values.toList.flatMap(opaqueOf)
    case _ => Nil
  }

  /** The first names of those packages, which no name of the generated code may take */
  private lazy val foreignRoots: Set[String] = foreignPackages.map(_.takeWhile(_ != '.')).toSet

  /**
    * The name of the package of an opaque type or a custom process, written from the names of the description. A
    * name that Ada cannot use for a package, or that the generated code uses itself, is an error: the description
    * would have to be changed.
    */
  private def foreignName(names: List[String], what: String): String = {
    val parts = names.map(base)
    parts.zip(names).foreach { case (b, raw) =>
      val l = b.toLowerCase
      if (Reserved.contains(l) || LibPackages.exists(_.toLowerCase == l) || l == topAdaName.toLowerCase || classSpecs.keys.exists(k => base(k).toLowerCase == l) ||
          raw.contains("__") || raw.endsWith("_"))
        unsupported(s"$what `${names.mkString(".")}`: its name `$raw` is not usable as the name of a package (a reserved word of Ada, a name that the generated code uses, or the name of a description)")
    }
    parts.mkString(".")
  }

  private def processPackage(name: List[String]): String = foreignName(name, "custom `process:`")

  /** The opaque types and custom processes of the compilation are ones that the backend can generate calls for. */
  private def checkForeign(): Unit =
    allClasses.filterNot(_.meta.isOpaque).foreach { c =>
      attrsOf(c).foreach { a =>
        guard(a.path) {
          opaqueOf(a.dataType).foreach { o =>
            if (o.name.size != 1) unsupported(s"opaque type `${o.nameAsStr}`: only a name without `::` is supported")
            foreignName(o.name, "opaque type")
          }
          processesOf(a.dataType).foreach { case ProcessCustom(name, _) => processPackage(name); case _ => }
        }
      }
    }

  /** The expression names the stream of the top-level value, `_root._io` */
  private def mentionsRootIo(e: Ast.expr): Boolean = isRootIoExpr(e) || exprKids(e).exists(mentionsRootIo)

  /** The type has `_root._io` in an expression or as the `io` of a parse instance */
  private def usesRootIo(c: ClassSpec): Boolean =
    outsideExprs(c).exists(mentionsRootIo) ||
      c.instances.values.exists { case p: ParseInstanceSpec => p.io.exists(mentionsRootIo); case _ => false }

  /**
    * `_root._io` is generated as the stream over the whole of `Buffer`. That is the stream of the top-level value only
    * where the type is read from the buffer of that value: not in a type that is read from the processed bytes of a
    * field, whose buffer is the storage of the processed bytes, and not in a type of another description, whose
    * top-level value is the field that has the type and whose stream is the one of that field.
    */
  private def checkRootIo(): Unit = {
    val file = classFile(topClass)
    def ofType(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserType => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(ofType)
      case _ => Nil
    }
    def withRootIo(from: ClassSpec): Option[ClassSpec] =
      (from :: allClasses.filter(c => reaches(from, c))).find(c => !c.meta.isOpaque && classFile(c) == classFile(from) && usesRootIo(c))
    allClasses.filter(c => classFile(c) == file && !c.meta.isOpaque).foreach { c =>
      attrsOf(c).foreach { a =>
        guard(a.path) {
          ofType(a.dataType).foreach { u =>
            if (classFile(u) != file)
              withRootIo(u).foreach { x =>
                unsupported(s"`_root._io` in the type `${x.nameAsStr}` of the imported description `${classFile(u)}`: the top-level value of that description is this field, and its stream is the one that the field is read from, not the whole input")
              }
            else if (processesOf(a.dataType).nonEmpty)
              withRootIo(u).foreach { x =>
                unsupported(s"`_root._io` in the type `${x.nameAsStr}`, which is read from the processed bytes of this field: the buffer of the type is not the input")
              }
          }
        }
      }
    }
  }

  private def reaches(from: ClassSpec, target: ClassSpec): Boolean = {
    val seen = ListBuffer[ClassSpec]()
    def go(c: ClassSpec): Boolean =
      userTypesOf(c).exists { u =>
        (u eq target) || (!seen.exists(_ eq u) && { seen += u; go(u) })
      }
    go(from)
  }

  /**
    * The type `target` is reached from `from` through the types of fields and of parse instances: a parameter of a
    * type holds a value that the caller gives, which no `Write` of `from` writes, so it is not a way.
    */
  private def reachesByContent(from: ClassSpec, target: ClassSpec): Boolean = {
    val seen = ListBuffer[ClassSpec]()
    def ofType(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserType => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(ofType)
      case _ => Nil
    }
    def kids(c: ClassSpec): List[ClassSpec] =
      c.seq.flatMap(a => ofType(a.dataType)) ++ c.instances.values.toList.flatMap {
        case p: ParseInstanceSpec => ofType(p.dataType)
        case _ => Nil
      }
    def go(c: ClassSpec): Boolean =
      kids(c).exists { u =>
        (u eq target) || (!seen.exists(_ eq u) && { seen += u; go(u) })
      }
    go(from)
  }

  /**
    * `Parse` of the type calls itself or the `Parse` of a type of its group, and needs a variant. A type that contains
    * itself only in an instance that `Parse` does not read (`cast_to_top`) has the recursion in the procedure of the
    * instance, which `Parse` does not call.
    */
  private def parseRecurses(cs: ClassSpec): Boolean =
    isRecursive(cs) && (cycles.sccOf.contains(cs.nameAsStr) || {
      def ofType(dt: DataType): List[ClassSpec] = dt match {
        case ut: UserType => ut.classSpec.toList
        case st: SwitchType => st.cases.values.toList.flatMap(ofType)
        case _ => Nil
      }
      (cs.seq.flatMap(a => ofType(a.dataType)) ++ cs.params.flatMap(p => ofType(p.dataType)) ++
        keptOf(cs).flatMap(k => ofType(k.dataType))).exists(_ eq cs)
    })

  /**
    * `Parse` of the type calls itself, directly or through the `Parse` of other types. A field of a user type with `process`
    * is not parsed by `Parse` (it keeps the bytes, and an accessor parses the value), so a loop that goes through one is
    * no loop of calls.
    */
  private def parseLoops(cs: ClassSpec): Boolean = parseRecurses(cs) && {
    def ofType(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserType => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(ofType)
      case _ => Nil
    }
    def kept(c: ClassSpec, a: AttrLikeSpec): Boolean = !(a.dataType match {
      case ut: UserType => AdaTranslator.hasProcess(ut)
      case _ => false
    })
    def nexts(c: ClassSpec): List[ClassSpec] =
      c.seq.filter(a => kept(c, a)).flatMap(a => ofType(a.dataType)) ++ c.params.flatMap(p => ofType(p.dataType)) ++
        keptOf(c).flatMap(k => ofType(k.dataType))
    val seen = ListBuffer[ClassSpec]()
    def visit(c: ClassSpec): Boolean = !seen.exists(_ eq c) && { seen += c; nexts(c).exists(n => (n eq cs) || visit(n)) }
    visit(cs)
  }

  /** The type contains itself (in a field, a repetition, or an instance), or is one of a group of types that contain each other. */
  private def isRecursive(cs: ClassSpec): Boolean = userTypesOf(cs).exists(_ eq cs) || cycles.sccOf.contains(cs.nameAsStr)

  /**
    * The key `parent` gives one use of a type another parent, or none. The values of `_parent` that the type needs are
    * computed by the type that has the field from the expression of the key (see `liftExpr`); a byte order that is
    * calculated from `_parent` is not, so the key is rejected where the type of the field, or a type that it uses,
    * needs it.
    */
  private def checkParentKey(): Unit = {
    def usesParent(c: ClassSpec, seen: ListBuffer[ClassSpec]): Boolean =
      !seen.exists(_ eq c) && {
        seen += c
        (c.meta.endian match { case Some(ce: CalcEndian) => containsParent(ce.on); case _ => false }) ||
        userTypesOf(c).exists(u => usesParent(u, seen))
      }
    def forced(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserType if ut.forcedParent.isDefined => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(forced)
      case _ => Nil
    }
    allClasses.foreach { c =>
      val attrs: List[AttrLikeSpec] = c.seq ++ c.instances.values.toList.collect { case p: ParseInstanceSpec => p }
      attrs.foreach { a =>
        forced(a.dataType).foreach { u =>
          if (usesParent(u, ListBuffer()))
            fail(c.path, s"the key `parent` on a field of type ${u.nameAsStr}, which uses `_parent`")
        }
      }
    }
  }

  /** The first field of the type is a bit field. */
  private def startsWithBits(c: ClassSpec): Boolean = c.seq.headOption.exists { a =>
    a.cond.repeat == NoRepeat && (a.dataType match {
      case _: BitsType | _: BitsType1 => true
      case EnumType(_, _, _: BitsType) => true
      case _ => false
    })
  }

  /** The types that a field reads from the stream it is in; not those read through a substream. */
  private def inStreamTypes(dt: DataType): List[ClassSpec] = dt match {
    case ut: UserTypeInstream => ut.classSpec.toList
    case st: SwitchType => st.cases.values.toList.flatMap(inStreamTypes)
    case _ => Nil
  }

  /** The field is read as whole bytes, so that the stream is at a byte boundary after it. */
  private def readsWholeBytes(a: AttrSpec): Boolean =
    a.cond.repeat == NoRepeat && a.cond.ifExpr.isEmpty && (a.dataType match {
      case _: BitsType | _: BitsType1 | EnumType(_, _, _: BitsType) => false
      case _: UserTypeInstream | _: SwitchType => false
      case _ => true
    })

  /** The classes of the descriptions that are compiled, with all that is nested in them. */
  private lazy val bitWorld: List[ClassSpec] = {
    val seen = ListBuffer[ClassSpec]()
    def visit(c: ClassSpec): Unit =
      if (!seen.exists(_ eq c)) {
        seen += c
        c.types.values.foreach(visit)
        userTypesOf(c).foreach(visit)
        c.upClass.foreach(visit)
      }
    allClasses.foreach(visit)
    seen.toList
  }

  /**
    * The types that are certainly entered at a byte boundary: the greatest set in which every use of a type in the
    * stream of another type of its own description is a field that is not repeated and either directly follows a field
    * that is read as whole bytes, or is the first field of a type of the set. The top-level type of a description counts
    * as entered at a byte boundary through its public `Parse`. A use through a substream or at a position does not
    * count, since it opens or seeks to a byte boundary.
    */
  private lazy val alignedTypes: java.util.Set[ClassSpec] = {
    val set = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap[ClassSpec, java.lang.Boolean])
    bitWorld.foreach(set.add)
    val uses = for {
      c <- bitWorld
      (a, i) <- c.seq.zipWithIndex
      u <- inStreamTypes(a.dataType)
      if classFile(u) == classFile(c)
    } yield (c, a, i, u)
    var changed = true
    while (changed) {
      changed = false
      uses.foreach { case (c, a, i, u) =>
        if (set.contains(u) && !useAligned(c, a, i, u, set.contains(c))) { set.remove(u); changed = true }
      }
    }
    set
  }

  /**
    * The use of the type `u` in field `a`, the `i`th of `c`, is at a byte boundary where `c` is, or is not, entered at
    * one. A field of the own type is parsed again from the stream that was kept for it, of which nothing is known, so it
    * is not such a use, and neither is a field of another type that is parsed late.
    */
  private def useAligned(c: ClassSpec, a: AttrSpec, i: Int, u: ClassSpec, entered: Boolean): Boolean =
    !(u eq c) && a.cond.repeat == NoRepeat && !isConverted(c, a) && (if (i == 0) entered else readsWholeBytes(c.seq(i - 1)))

  /**
    * `Parse` of the type begins with `Align_To_Byte` and has the precondition that no bits are left: the type is
    * entered at a byte boundary, and starts with a bit field or with a field of a type that has the precondition.
    * Where it is not entered at one, the bit fields go on in the byte that the bit fields before it left open, as in
    * the other targets, and `Parse` has neither.
    */
  private def needsAlign(c: ClassSpec, seen: List[ClassSpec] = Nil): Boolean =
    alignedTypes.contains(c) && !seen.exists(_ eq c) && (startsWithBits(c) || c.seq.headOption.exists { a =>
      a.cond.repeat == NoRepeat && inStreamTypes(a.dataType).exists(u => needsAlign(u, c :: seen))
    })

  /**
    * A use of a type of another description that has the precondition must be where the stream is certainly at a byte
    * boundary, since such a type is generated the same wherever it is used.
    */
  private def checkBitStart(): Unit =
    allClasses.filter(c => classFile(c) == classFile(topClass)).foreach { c =>
      c.seq.zipWithIndex.foreach { case (a, i) =>
        inStreamTypes(a.dataType).filter(u => classFile(u) != classFile(c) && needsAlign(u)).foreach { u =>
          if (!useAligned(c, a, i, u, alignedTypes.contains(c)))
            fail(c.path, s"type ${u.nameAsStr} of another description starts with a bit field and is used where the stream may be inside a byte")
        }
      }
    }

  // ------------------------------------------------------ bit order

  /*
   * The state of a stream between two reads, as far as the bit order matters: a set of the numbers 0 (at a byte
   * boundary), 1 to 7 (that many bits of a byte are left by a big-endian bit field) and 9 to 15 (8 and that many bits
   * are left by a little-endian one), kept as a mask of 16 bits.
   */
  private val BitsOfBe = 0x00FE
  private val BitsOfLe = 0xFE00
  private val BitsAny = BitsOfBe | BitsOfLe | 1

  private def bitStates(set: Int): List[Int] = (0 until 16).filter(s => (set & (1 << s)) != 0).toList

  /** The states after a bit field of `n` bits of the given order, from the states of `set`: `n` bits less are left. */
  private def bitStep(set: Int, le: Boolean, n: Int): Int =
    bitStates(set).foldLeft(0) { (acc, s) =>
      val left = (((s & 7) - n) % 8 + 8) % 8
      acc | (1 << (if (left == 0) 0 else if (le) 8 + left else left))
    }

  /** Some state of `set` has bits left by a read of the other order than `le`. */
  private def bitConflict(set: Int, le: Boolean): Boolean = (set & (if (le) BitsOfBe else BitsOfLe)) != 0

  /**
    * The states after the fields of `c`, which is entered in the states of `entry`, and the instances of `c` (each
    * of which is read from a stream of its own, at a byte boundary). `exitOf` gives the states after a type that a field
    * reads from the stream, from the states before it; `entered` is told each use of a type with the states before it;
    * `bad` is told each bit field that is read where the other bit order may have left bits.
    */
  private def bitWalk(
    c: ClassSpec,
    entry: Int,
    exitOf: (ClassSpec, Int) => Int,
    entered: (ClassSpec, Int) => Unit,
    bad: (AttrLikeSpec, Boolean) => Unit
  ): Int = {
    def bits(a: AttrLikeSpec, x: Int, le: Boolean, n: Int): Int = {
      if (bitConflict(x, le)) bad(a, le)
      bitStep(x, le, n)
    }
    def once(a: AttrLikeSpec, dt: DataType, x: Int): Int = dt match {
      case BitsType1(be) => bits(a, x, be != BigBitEndian, 1)
      case BitsType(w, be) => bits(a, x, be != BigBitEndian, w)
      case EnumType(_, _, b) => once(a, b, x)
      case ut: UserTypeInstream =>
        ut.classSpec match {
          case Some(u) if u.meta.isOpaque => 1
          case Some(u) => entered(u, x); exitOf(u, x)
          case None => x
        }
      case ut: UserTypeFromBytes =>
        ut.classSpec.foreach(u => entered(u, 1))
        1
      case st: SwitchType =>
        st.cases.values.foldLeft(if (st.hasElseCase) 0 else x)((acc, d) => acc | once(a, d, x))
      case _ => 1
    }
    def field(a: AttrLikeSpec, x: Int): Int = {
      val body = (y: Int) => once(a, a.dataType, y)
      val rep = a.cond.repeat match {
        case NoRepeat => body(x)
        case RepeatExpr(Ast.expr.IntNum(n)) if n <= 64 => (0 until n.toInt).foldLeft(x)((y, _) => body(y))
        case r =>
          // the states before each round, until there is none new; a count that is not known may also be 0
          var pre = x
          var seen = 0
          var out = if (r.isInstanceOf[RepeatUntil]) 0 else x
          while ((pre & ~seen) != 0) {
            seen |= pre
            pre = body(pre)
            out |= pre
          }
          out
      }
      if (a.cond.ifExpr.isDefined) x | rep else rep
    }
    c.instances.values.foreach {
      case p: ParseInstanceSpec => field(p, 1)
      case _ =>
    }
    c.seq.foldLeft(entry)((x, a) => field(a, x))
  }

  /**
    * A bit field of one bit order must not be read where the stream may hold bits that a bit field of the other order
    * left: the runtimes of the other targets keep the value of the bits that are left and take the next bits from them,
    * but the order of the bits within a byte is that of the read that took the first of them, and Kaitai Struct does
    * not define what the bits are then. The bit order may change only at a byte boundary. The states of the stream are
    * followed through the fields (`bitWalk`), with the number of bits left counted modulo 8, so that `b6` and `b10` of
    * the same order make two whole bytes. Where a field is not certainly read, or a type is read in several states, the
    * states are joined. A type is entered at a byte boundary where it is the top-level type of a description (through
    * its public `Parse`), or is not used, or is read through a substream, or by an instance, and in the states of every
    * other use. A type of foreign code (an opaque type) is taken to read whole bytes: the description does not say what
    * its parser does, and a hand-written one has to keep the contract of `Kaitai.Streams`.
    */
  private def checkBitOrder(): Unit = {
    val index = new java.util.IdentityHashMap[ClassSpec, Int]
    bitWorld.zipWithIndex.foreach { case (c, i) => index.put(c, i) }
    val exits = mutable.Map[(Int, Int), Int]()
    def exitOf(u: ClassSpec, x: Int): Int =
      bitStates(x).foldLeft(0)((acc, s) => acc | exits.getOrElse((index.get(u), s), 0))
    val nothing = (_: ClassSpec, _: Int) => ()
    val ignore = (_: AttrLikeSpec, _: Boolean) => ()
    var changed = true
    while (changed) {
      changed = false
      for (c <- bitWorld; s <- bitStates(BitsAny)) {
        val out = bitWalk(c, 1 << s, exitOf, nothing, ignore)
        if (out != exits.getOrElse((index.get(c), s), 0)) { exits((index.get(c), s)) = out; changed = true }
      }
    }
    val reached = mutable.Set[(Int, Int)]()
    val todo = mutable.Queue[(ClassSpec, Int)]()
    def enter(u: ClassSpec, x: Int): Unit =
      bitStates(x).foreach(s => if (reached.add((index.get(u), s))) todo.enqueue((u, s)))
    bitWorld.foreach(c => enter(c, 1))
    var first: Option[(Int, AttrLikeSpec, Boolean)] = None
    while (todo.nonEmpty) {
      val (c, s) = todo.dequeue()
      bitWalk(c, 1 << s, exitOf, enter, { (a, le) =>
        val i = bitWorld.indexWhere(_ eq c)
        if (first.forall(f => i < f._1)) first = Some((i, a, le))
      })
    }
    first.foreach { case (_, a, le) =>
      val (mine, other) = if (le) ("little", "big") else ("big", "little")
      fail(a.path, s"bit field `${idRaw(a.id)}` of $mine-endian bit order where bits of a $other-endian read may be left " +
        "(the bit order can change only at a byte boundary)")
    }
  }

  // ----------------------------------------------------- types that contain each other

  private sealed trait EdgeKind
  private case object EHeld extends EdgeKind
  private case object ERep extends EdgeKind
  private case object EInst extends EdgeKind
  private case object EParam extends EdgeKind
  private case object ESwitch extends EdgeKind

  /**
    * The use of a type in another type: a field (`EHeld`), a repeated field (`ERep`), a field whose type depends on a
    * value (`ESwitch`), a parse instance (`EInst`) or a parameter of the type (`EParam`). `rank` orders the uses
    * within a type: parameters, fields, instances.
    */
  private case class TEdge(from: ClassSpec, to: ClassSpec, kind: EdgeKind, id: String, rank: Int, attr: Option[AttrLikeSpec], path: List[String]) {
    def key: String = from.nameAsStr + "#" + id
    def sortKey: (String, Int) = (from.nameAsStr, rank)
  }

  /** The uses of other types in the type, not those of the type in itself and not those of opaque types */
  private def typeEdges(c: ClassSpec): List[TEdge] = {
    val out = ListBuffer[TEdge]()
    def classesOf(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserType => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(classesOf)
      case _ => Nil
    }
    def add(dt: DataType, kind: EdgeKind, id: String, rank: Int, attr: Option[AttrLikeSpec], path: List[String]): Unit = {
      val k = dt match { case _: SwitchType if kind != EInst => ESwitch; case _ => kind }
      classesOf(dt).filterNot(u => u.meta.isOpaque || (u eq c)).foreach(u => out += TEdge(c, u, k, id, rank, attr, path))
    }
    // A parameter of a user type is not a type of the Ada package: the callee gets the integers, booleans and enumerations
    // that it reads from the value (`Parent_X`, see `refsOf`), which the caller computes. It does not make the callee
    // depend on the type of the parameter, so it is no edge: `enum_to_i_class_border_2` of `enum_to_i_class_border_1`.
    // A parameter that the type keeps as a whole value is one: the package declares `X : Pkg.T`.
    wholeParams(c).foreach { case (p, _) => add(p.dataType match { case _: StructType => wholeTypeOf(c, p); case dt => dt }, EParam, idRaw(p.id), 0, None, p.path) }
    c.seq.zipWithIndex.foreach { case (a, i) =>
      add(a.dataType, if (a.cond.repeat != NoRepeat) ERep else EHeld, idRaw(a.id), 1000 + i, Some(a), a.path)
    }
    c.instances.values.toList.zipWithIndex.foreach {
      case (p: ParseInstanceSpec, i) => add(p.dataType, EInst, idRaw(p.id), 100000 + i, Some(p), p.path)
      case _ =>
    }
    out.toList
  }

  /** The strongly connected components of a graph, ordered by the smallest name in each */
  private def components(nodes: List[String], next: String => List[String]): List[List[String]] = {
    val index = mutable.Map[String, Int]()
    val low = mutable.Map[String, Int]()
    val onStack = mutable.Set[String]()
    val stack = mutable.Stack[String]()
    val out = ListBuffer[List[String]]()
    var counter = 0
    def visit(v: String): Unit = {
      index(v) = counter; low(v) = counter; counter += 1
      stack.push(v); onStack += v
      next(v).foreach { w =>
        if (!index.contains(w)) { visit(w); low(v) = math.min(low(v), low(w)) }
        else if (onStack.contains(w)) low(v) = math.min(low(v), index(w))
      }
      if (low(v) == index(v)) {
        val comp = ListBuffer[String]()
        var w = ""
        do { w = stack.pop(); onStack -= w; comp += w } while (w != v)
        out += comp.toList.sorted
      }
    }
    nodes.sorted.foreach(v => if (!index.contains(v)) visit(v))
    out.toList.sortBy(_.head)
  }

  /** Whether an expression names the member `name`: as a member of something, or, with `plainToo`, as a plain name */
  private def mentionsMember(e: Ast.expr, name: String, plainToo: Boolean): Boolean = e match {
    case Ast.expr.Name(Ast.identifier(n)) if plainToo && n == name => true
    case Ast.expr.Attribute(_, Ast.identifier(n)) if n == name => true
    case _ => exprKids(e).exists(mentionsMember(_, name, plainToo))
  }

  /** Something that a caller would have to give the parser of the type: a parameter, a byte order, `_parent` or `_root` */
  private def needsFromOutside(c: ClassSpec): Boolean = {
    val seen = ListBuffer[ClassSpec]()
    def go(x: ClassSpec): Boolean =
      !seen.exists(_ eq x) && {
        seen += x
        x.params.nonEmpty || hasOrderParam(x) || outsideExprs(x).exists(e => containsParent(e) || containsRoot(e)) ||
          typeEdges(x).exists(e => go(e.to))
      }
    go(c)
  }

  /** Whether an expression reads no value: a literal or an expression of literals */
  private def constExpr(e: Ast.expr): Boolean = e match {
    case Ast.expr.Name(_) | Ast.expr.Attribute(_, _) | Ast.expr.Subscript(_, _) => false
    case _ => exprKids(e).forall(constExpr)
  }

  /** None if the use can be made when the value is asked for, instead of being kept; otherwise why it cannot */
  private def deferReason(e: TEdge): Option[String] = e.kind match {
    case ERep => None
    case EInst =>
      e.attr.get match {
        case p: ParseInstanceSpec =>
          if (p.cond.repeat != NoRepeat) Some("it is a parse instance with `repeat`: the cursor over its elements is declared with the type")
          else if (p.pos.isEmpty) Some("it is a parse instance without `pos`")
          else if (AdaTranslator.hasProcess(p.dataType)) Some("it is a parse instance with `process`")
          else if (p.valid.isDefined) Some("it is a parse instance with `valid`: the check reads the fields of the type that has it")
          else if (ioOf(p).isDefined) Some("it is a parse instance with `io`: the stream of another field or of the root is not the one that the operation of `Deferred` is given")
          else if (!p.dataType.isInstanceOf[UserType] || p.dataType.isInstanceOf[SwitchType]) Some("it is a parse instance that is not of a user type, or whose type depends on a value")
          else if (cycleWorld.exists(c => outsideExprs(c).exists(x => mentionsMember(x, e.id, c eq e.from))))
            Some("it is a parse instance that an expression reads (or a member of it): `Parse` parses it once and keeps it")
          else if (p.dataType.asInstanceOf[UserType].args.nonEmpty || needsFromOutside(e.to))
            Some(s"it is a parse instance whose type ${e.to.nameAsStr} needs arguments or values from `_parent` or `_root`")
          else None
        case _ => Some("it is a parse instance")
      }
    case EParam => Some("it is a parameter of a user type, which is not supported")
    case ESwitch => Some("its type depends on a value (`switch-on`)")
    case EHeld =>
      val a = e.attr.get
      a.dataType match {
        case ut: UserType if !AdaTranslator.hasProcess(ut) || ut.isInstanceOf[UserTypeFromBytes] && procExprs(ut.asInstanceOf[UserTypeFromBytes].process).forall(constExpr) =>
          if (a.cond.ifExpr.isEmpty) Some("it has no `if`")
          else if (a match { case at: AttrSpec => at.valid.isDefined; case _ => false }) Some("it has `valid`")
          else if (cycleWorld.exists(c => outsideExprs(c).exists(x => mentionsMember(x, e.id, c eq e.from))))
            Some("an expression reads it (or a member of it)")
          else if (a.dataType.asInstanceOf[UserType].args.nonEmpty || needsFromOutside(e.to))
            Some(s"its type ${e.to.nameAsStr} needs arguments or values from `_parent` or `_root`")
          else None
        case _ => Some("it has `process` with an argument that reads a value: the operation of `Deferred` cannot see the fields of the type that has it")
      }
  }

  /**
    * The classes of all descriptions of the compilation, with all that is nested in them. The types that contain each
    * other are searched among them, not only among those that the description being compiled reaches, so that each
    * description of a cycle sees all of it and decides the same.
    */
  private lazy val cycleWorld: List[ClassSpec] = {
    val seen = ListBuffer[ClassSpec]()
    def visit(c: ClassSpec): Unit =
      if (!seen.exists(_ eq c)) {
        seen += c
        c.types.values.foreach(visit)
      }
    (classSpecs.keys.toList.sorted.flatMap(classSpecs.get) ++ allClasses).foreach(visit)
    seen.toList
  }

  /** What is decided about the types that contain each other */
  private case class Cycles(
    late: Set[String],                         // the repeated fields that are parsed late
    converted: Set[String],                    // the fields that are not kept but parsed late
    why: Map[String, String],                  // for each of them: why
    levels: Set[String],                       // the types whose nested types are ordered by their names
    levelEdges: Map[String, List[(String, String)]],
    unitOrder: List[String],                   // the descriptions, each after those it uses
    homeChild: Set[String],                    // the descriptions whose late parts are in a child package
    sccOf: Map[String, Int]                    // the group of types that parse each other, for each type in one
  )

  private def edgeWhere(e: TEdge): String = s"${e.from.nameAsStr}.${e.id}"

  /**
    * The uses of types in each other make a graph. Each description is a library package, and the nested types are
    * packages in it, so a package that uses another needs it to be declared first. Where that cannot be, because the
    * types contain each other, one use is not made in the package of the type that has it: a repeated field, whose
    * elements are parsed when they are asked for anyway, or a field with `if`, which is then not kept but parsed when
    * it is asked for. The operations of such a use are declared in a package `Deferred`, after the packages of both
    * types. The graph is searched on the level of the descriptions and, for each type, on the level of its nested types.
    * Which use is chosen depends on the names and the order of the fields only, not on the order of the types in the file.
    */
  private lazy val cycles: Cycles = {
    val edges = cycleWorld.filterNot(_.meta.isOpaque).flatMap(typeEdges)
    val late = mutable.LinkedHashSet[String]()
    val converted = mutable.LinkedHashSet[String]()
    val why = mutable.Map[String, String]()
    val levels = mutable.Set[String]()
    val levelEdges = mutable.Map[String, List[(String, String)]]()

    /** Chooses the uses that are made late in a graph; returns the edges that stay */
    def resolve(unit: Boolean, nodes: List[String], all: List[(String, String, Option[TEdge])]): List[(String, String)] = {
      var g = all.filter(_._3.forall(_.kind != ERep))
      def nextOf(es: List[(String, String, Option[TEdge])]): String => List[String] = {
        val adj = es.groupBy(_._1).map(kv => kv._1 -> kv._2.map(_._2).distinct.sorted)
        n => adj.getOrElse(n, Nil)
      }
      def say(names0: List[String]): String = {
        val names = names0.map(_.stripSuffix("::<T>"))
        (if (unit) "descriptions " else "types ") + (if (names.size == 2) names.mkString(" and ") else names.init.mkString(", ") + " and " + names.last)
      }
      var again = true
      while (again) {
        val comps = components(nodes, nextOf(g)).filter(_.size > 1)
        if (comps.isEmpty) again = false
        else {
          val comp = comps.head
          val in = comp.toSet
          // a parse instance is chosen only where no field is
          val cyc = g.filter(x => in(x._1) && in(x._2)).flatMap(_._3).sortBy(e => (if (e.kind == EInst) 1 else 0, e.sortKey))
          cyc.find(deferReason(_).isEmpty) match {
            case Some(e) =>
              converted += e.key
              why(e.key) = s"The ${say(comp)} ${if (unit) "use" else "contain"} each other. This is the first " +
                (if (e.kind == EInst) "use in the cycle that can be made when it is asked for, a parse instance, which Parse does not read anyway"
                 else "field with an `if` in the cycle that no expression reads") + " (the types taken in the order of their names, the fields in the order of `seq`)"
              g = g.filterNot(_._3.exists(_.key == e.key))
            case None =>
              val reasons = cyc.map(e => s"`${edgeWhere(e)}`: ${deferReason(e).get}").distinct.mkString("; ")
              fail(cyc.headOption.map(_.path).getOrElse(Nil),
                s"${say(comp)} ${if (unit) "use" else "contain"} each other, and no field of the cycle can be parsed late, which is how a cycle is broken ($reasons)")
          }
        }
      }
      val adj = mutable.Map[String, Set[String]]()
      g.foreach(x => adj(x._1) = adj.getOrElse(x._1, Set()) + x._2)
      def reach(from: String, to: String): Boolean = {
        val seen = mutable.Set[String]()
        def go(n: String): Boolean = n == to || (seen.add(n) && adj.getOrElse(n, Set()).exists(go))
        go(from)
      }
      val soft = all.collect { case (f, t, Some(e)) if e.kind == ERep => (f, t, e) }.sortBy(_._3.sortKey)
      val full = components(nodes, nextOf(all))
      soft.foreach { case (f, t, e) =>
        if (reach(t, f)) {
          late += e.key
          val comp = full.find(_.contains(f)).getOrElse(List(f, t))
          why(e.key) = s"The ${say(comp)} ${if (unit) "use" else "contain"} each other, and the type of the repetition, ${e.to.nameAsStr}, has to be declared after ${e.from.nameAsStr}"
        } else adj(f) = adj.getOrElse(f, Set()) + t
      }
      adj.toList.flatMap { case (f, ts) => ts.toList.map(t => (f, t)) }
    }

    // the types that parse each other
    val parseEdges = edges.filter(e => e.kind == EHeld || e.kind == ERep || e.kind == ESwitch)
    val names = cycleWorld.filterNot(_.meta.isOpaque).map(_.nameAsStr)
    val adjP = parseEdges.groupBy(_.from.nameAsStr).map(kv => kv._1 -> kv._2.map(_.to.nameAsStr).distinct.sorted)
    val comps = components(names, n => adjP.getOrElse(n, Nil)).filter(_.size > 1)
    val sccOf = comps.zipWithIndex.flatMap { case (c, i) => c.map(_ -> i) }.toMap
    parseEdges.filter(_.kind == ESwitch).foreach { e =>
      if (sccOf.contains(e.from.nameAsStr) && sccOf.get(e.from.nameAsStr) == sccOf.get(e.to.nameAsStr))
        fail(e.path, s"`switch-on` in a cycle: the field `${e.id}` of ${e.from.nameAsStr} has a type that depends on a value, and ${e.to.nameAsStr} contains ${e.from.nameAsStr} again")
    }
    // `_root.x` is the outermost value, which a nested value of the top-level type does not know
    def usesRootMember(e: Ast.expr): Boolean =
      (chainOf(e) match {
        case Some((Identifier.ROOT, attrs)) => attrs.nonEmpty && attrs.head != Identifier.IO
        case _ => false
      }) || exprKids(e).exists(usesRootMember)
    cycleWorld.filterNot(_.meta.isOpaque).foreach { c =>
      val root = rootOf(c)
      if ((sccOf.contains(root.nameAsStr) || userTypesOf(root).exists(_ eq root)) && outsideExprs(c).exists(usesRootMember))
        fail(c.path, "`_root` in a description whose top-level type contains itself or is part of a cycle of types: for a nested value it would have to be the outermost one, which the nested value does not know")
    }
    // the descriptions
    val units = cycleWorld.map(classFile).distinct
    val unitEdges = edges.filter(e => classFile(e.from) != classFile(e.to)).map(e => (classFile(e.from), classFile(e.to), Option(e)))
    val unitStay = resolve(true, units, unitEdges)
    val unitAdj = unitStay.groupBy(_._1).map(kv => kv._1 -> kv._2.map(_._2).distinct.sorted)
    val unitOrder = ListBuffer[String]()
    val unitSeen = mutable.Set[String]()
    def visitUnit(u: String): Unit =
      if (unitSeen.add(u)) {
        // what a description uses comes first
        unitAdj.getOrElse(u, Nil).foreach(visitUnit)
        unitOrder += u
      }
    units.sorted.foreach(visitUnit)

    // the nested types of each type
    def chain(c: ClassSpec): List[ClassSpec] = {
      val l = ListBuffer[ClassSpec]()
      var x: Option[ClassSpec] = Some(c)
      while (x.isDefined) { l.prepend(x.get); x = x.get.upClass }
      l.toList
    }
    val byLevel = mutable.LinkedHashMap[String, ListBuffer[(String, String, Option[TEdge])]]()
    val levelClass = mutable.Map[String, ClassSpec]()
    edges.filter(e => classFile(e.from) == classFile(e.to)).foreach { e =>
      val cf = chain(e.from)
      val ct = chain(e.to)
      val common = cf.zip(ct).takeWhile(p => p._1 eq p._2).map(_._1)
      if (common.nonEmpty) {
        val q = common.last
        val nf = cf.drop(common.size).headOption
        val nt = ct.drop(common.size).headOption
        val tNode = q.nameAsStr + "::<T>"
        levelClass(q.nameAsStr) = q
        (nf, nt) match {
          case (Some(f), Some(t)) => byLevel.getOrElseUpdate(q.nameAsStr, ListBuffer()) += ((f.nameAsStr, t.nameAsStr, Option(e)))
          case (Some(f), None) => byLevel.getOrElseUpdate(q.nameAsStr, ListBuffer()) += ((f.nameAsStr, tNode, Option(e)))
          case _ =>
        }
      }
    }
    byLevel.foreach { case (qName, es) =>
      val q = levelClass(qName)
      val tNode = qName + "::<T>"
      val nodes = q.types.values.toList.map(_.nameAsStr) :+ tNode
      // the package of a type holds the packages of its nested types, so it comes after them
      val implicitEdges = q.types.values.toList.map(c => (tNode, c.nameAsStr, Option.empty[TEdge]))
      val before = late.size + converted.size
      val stay = resolve(false, nodes, implicitEdges ++ es.toList)
      levelEdges(qName) = stay.filter(x => x._1 != tNode && x._2 != tNode)
      if (late.size + converted.size != before) levels += qName
    }

    // the descriptions whose late parts are in a child package: a part whose type is in another description
    val keyed = edges.map(e => e.key -> e).toMap
    val home = (late ++ converted).flatMap(k => keyed.get(k)).filter(e => classFile(e.from) != classFile(e.to)).map(e => classFile(e.from)).toSet
    // a parse instance that is parsed late is not read by `Parse`, but a value that is walked through it nests as deep as
    // one that `Parse` reads, so the types are one group, and the nesting is bounded by `Depth`
    val groupEdges = parseEdges ++ edges.filter(e => e.kind == EInst && converted(e.key))
    val adjG = groupEdges.groupBy(_.from.nameAsStr).map(kv => kv._1 -> kv._2.map(_.to.nameAsStr).distinct.sorted)
    val groups = components(names, n => adjG.getOrElse(n, Nil)).filter(_.size > 1)
    val sccFinal = groups.zipWithIndex.flatMap { case (c, i) => c.map(_ -> i) }.toMap
    Cycles(late.toSet, converted.toSet, why.toMap, levels.toSet, levelEdges.toMap, unitOrder.toList, home, sccFinal)
  }

  /** The classes in the order in which their packages are declared: the descriptions each after those it uses, in each the nested types before the type */
  private lazy val declOrder: Map[String, Int] = {
    val out = ListBuffer[String]()
    def emit(c: ClassSpec): Unit = { orderedChildren(c).foreach(emit); out += c.nameAsStr }
    cycles.unitOrder.foreach(u => classSpecs.get(u).foreach(emit))
    out.zipWithIndex.toMap
  }

  /**
    * The place of the type in the group of types that parse each other, in the order of their declarations: 1 for the
    * first. `Parse` of a type holds the types that are declared before it, so the rank goes down from the holder to the
    * held type, and it is the second part of the variant that proves the recursion ends; the first is `Depth`.
    */
  private def rankOf(cs: ClassSpec): Int = cycles.sccOf.get(cs.nameAsStr) match {
    case None => 1
    case Some(i) =>
      val members = cycleWorld.filter(c => cycles.sccOf.get(c.nameAsStr).contains(i)).sortBy(c => declOrder.getOrElse(c.nameAsStr, Int.MaxValue))
      members.indexWhere(_ eq cs) + 1
  }

  private def isLate(cs: ClassSpec, a: AttrLikeSpec): Boolean = cycles.late.contains(cs.nameAsStr + "#" + idRaw(a.id))
  private def isConverted(cs: ClassSpec, a: AttrLikeSpec): Boolean = cycles.converted.contains(cs.nameAsStr + "#" + idRaw(a.id))
  private def lateWhy(cs: ClassSpec, a: AttrLikeSpec): String = cycles.why.getOrElse(cs.nameAsStr + "#" + idRaw(a.id), "")

  /** Both types parse each other, directly or through others, or are the same type that contains itself */
  private def sameCycle(a: ClassSpec, b: ClassSpec): Boolean =
    ((a eq b) && isRecursive(a)) || (cycles.sccOf.get(a.nameAsStr) match {
      case Some(i) => cycles.sccOf.get(b.nameAsStr).contains(i)
      case None => false
    })

  /** The checks of the use of types in each other: the search for the uses that are made late fails for a cycle that has none */
  private def checkRecursion(): Unit = cycles

  /** The class `target` seen from the level of the children of `parent`: the child that contains it. */
  private def childContaining(parent: ClassSpec, target: ClassSpec): Option[ClassSpec] = {
    var c: Option[ClassSpec] = Some(target)
    while (c.isDefined && !c.get.upClass.exists(_ eq parent)) c = c.get.upClass
    c
  }

  private def dependencies(child: ClassSpec): List[ClassSpec] = {
    val buf = ListBuffer[ClassSpec]()
    child.forEachRec(c => buf ++= userTypesOf(c))
    buf.toList
  }

  /**
    * The nested types of a class, each after those it uses. Where some use is made late (see `cycles`), the order does
    * not depend on the order of the types in the file: the types are taken in the order of their names.
    */
  private def orderedChildren(cs: ClassSpec): List[ClassSpec] = {
    val children = cs.types.values.toList
    if (cycles.levels.contains(cs.nameAsStr)) {
      val edges = cycles.levelEdges.getOrElse(cs.nameAsStr, Nil)
      val byName = children.map(c => c.nameAsStr -> c).toMap
      val out = ListBuffer[ClassSpec]()
      val seen = mutable.Set[String]()
      def go(c: ClassSpec): Unit =
        if (seen.add(c.nameAsStr)) {
          edges.filter(_._1 == c.nameAsStr).map(_._2).distinct.sorted.flatMap(byName.get).foreach(go)
          out += c
        }
      children.sortBy(_.nameAsStr).foreach(go)
      return out.toList
    }
    val done = ListBuffer[ClassSpec]()
    val visiting = mutable.Set[String]()
    def visit(c: ClassSpec): Unit = {
      if (done.exists(_ eq c)) return
      if (!visiting.add(c.nameAsStr)) fail(c.path, s"recursive type ${c.nameAsStr}")
      dependencies(c).flatMap(d => childContaining(cs, d)).filterNot(_ eq c).foreach(visit)
      done += c
    }
    children.foreach(visit)
    done.toList
  }

  private val belongsMemo = mutable.Map[String, Boolean]()
  private val belongsBusy = mutable.Set[String]()

  /**
    * Names of types that the compilation holds as descriptions but the generated code takes as foreign (set by a tool
    * that has read an opaque type as a description).
    */
  var foreignTypes: Set[String] = Set()

  /**
    * The value refers to the buffer. Types that contain each other are taken not to, while they are looked at: a
    * `false` that was found under that assumption is not kept, a `true` is, since nothing can make it wrong.
    */
  def hasBelongs(cs: ClassSpec): Boolean = belongsMemo.get(cs.nameAsStr) match {
    case Some(v) => v
    case None if belongsBusy.contains(cs.nameAsStr) => false
    case None =>
      belongsBusy += cs.nameAsStr
      val v = try {
        def dtHas(dt: DataType): Boolean = dt match {
          case _: BytesType | _: StrType => true
          case ut: UserTypeFromBytes if ut.process.isDefined => true
          // with `--read-write` the value keeps the span of the input that the opaque type was parsed from
          // without it the value of an opaque type refers to nothing, whatever its description says (the dump generator
          // of the comparison with Python has read it as one)
          case ut: UserType if ut.classSpec.get.meta.isOpaque || foreignTypes.contains(ut.classSpec.get.nameAsStr) => config.readWrite
          // with `--read-write` the value keeps the bytes that the type did not read, if the field is cut at a terminator or padding
          case ut: UserTypeFromBytes if config.readWrite && cutKept(ut.bytes) => true
          case ut: UserType => (ut.classSpec.get eq cs) || hasBelongs(ut.classSpec.get)
          case st: SwitchType => st.cases.values.exists(dtHas)
          case _ => false
        }
        cs.seq.exists(a => !isContents(a) && (a.cond.repeat != NoRepeat && dtHasRepeat(a) || (isConverted(cs, a) || dtHas(a.dataType)) && a.cond.repeat == NoRepeat)) ||
          hasIo(cs) || windowFields(cs).nonEmpty || wholeParams(cs).exists(w => hasBelongs(w._2)) || keptOf(cs).exists(k => dtHas(k.dataType))
      } finally belongsBusy -= cs.nameAsStr
      if (v || belongsBusy.isEmpty) belongsMemo(cs.nameAsStr) = v
      v
  }

  private def dtHasRepeat(a: AttrLikeSpec): Boolean = true

  private def hasIo(cs: ClassSpec): Boolean =
    cs.instances.values.exists {
      case p: ParseInstanceSpec => ioOf(p).isEmpty && !isKept(cs, p)
      case _ => false
    }

  private def containsParent(e: Ast.expr): Boolean = e match {
    case Ast.expr.Name(Ast.identifier(Identifier.PARENT)) => true
    case Ast.expr.Attribute(v, _) => containsParent(v)
    case Ast.expr.BinOp(l, _, r) => containsParent(l) || containsParent(r)
    case Ast.expr.Compare(l, _, r) => containsParent(l) || containsParent(r)
    case Ast.expr.BoolOp(_, vs) => vs.exists(containsParent)
    case Ast.expr.UnaryOp(_, v) => containsParent(v)
    case Ast.expr.IfExp(a, b, c) => containsParent(a) || containsParent(b) || containsParent(c)
    case Ast.expr.Call(f, args) => containsParent(f) || args.exists(containsParent)
    case Ast.expr.Subscript(a, b) => containsParent(a) || containsParent(b)
    case Ast.expr.List(es) => es.exists(containsParent)
    case Ast.expr.CastToType(v, _) => containsParent(v)
    case _ => false
  }

  private def rewriteParent(e: Ast.expr): Ast.expr = e match {
    case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.PARENT)), a) => Ast.expr.Name(a)
    case Ast.expr.Attribute(v, a) => Ast.expr.Attribute(rewriteParent(v), a)
    case Ast.expr.BinOp(l, o, r) => Ast.expr.BinOp(rewriteParent(l), o, rewriteParent(r))
    case Ast.expr.Compare(l, o, r) => Ast.expr.Compare(rewriteParent(l), o, rewriteParent(r))
    case Ast.expr.BoolOp(o, vs) => Ast.expr.BoolOp(o, vs.map(rewriteParent))
    case Ast.expr.UnaryOp(o, v) => Ast.expr.UnaryOp(o, rewriteParent(v))
    case Ast.expr.IfExp(a, b, c) => Ast.expr.IfExp(rewriteParent(a), rewriteParent(b), rewriteParent(c))
    case Ast.expr.Call(f, args) => Ast.expr.Call(rewriteParent(f), args.map(rewriteParent))
    case Ast.expr.Subscript(a, b) => Ast.expr.Subscript(rewriteParent(a), rewriteParent(b))
    case Ast.expr.List(es) => Ast.expr.List(es.map(rewriteParent))
    case other => other
  }

  /** The type has a parameter `Order` that its caller computes */
  private def hasOrderParam(cs: ClassSpec): Boolean = cs.meta.endian match {
    case Some(CalcEndian(on, _)) => containsParent(on)
    case Some(InheritedEndian) => true
    case _ => false
  }

  private def storesOrder(cs: ClassSpec): Boolean = cs.meta.endian match {
    case Some(_: CalcEndian) | Some(InheritedEndian) => true
    case _ => false
  }

  // ------------------------------------------------------- outside references

  private def unsupported(msg: String): Nothing = throw new AdaUnsupported(msg)

  /**
    * A value that the parser of a type gets from outside as a parameter: an expression of the type that depends only
    * on the parameters of the description that are not integers, booleans or enumerations, and on `_parent` and `_root`
    * (`_parent.x`, `_root.x.y`, `hdr.width`, `_parent.s1 == "foo"`). The caller computes it. `raw` is the name of the
    * parameter of `Parse` and of the component of `T`: `_parent.x` is `Parent_X`, `_root.x.y` is `Root_X_Y`.
    */
  case class Ref(expr: Ast.expr, raw: String) {
    def source: String = showExpr(expr)
    def adaName: String = base(raw)
  }

  private val refTypes = mutable.Map[(String, Ref), DataType]()

  private def classFile(cs: ClassSpec): String = cs.name.head

  /** The class that `_root` means in `cs`: the top-level type of the description of `cs`. */
  private def rootOf(cs: ClassSpec): ClassSpec = classSpecs.get(classFile(cs)).getOrElse(topClass)

  private lazy val usersMemo: Map[String, List[ClassSpec]] = {
    val m = mutable.LinkedHashMap[String, ListBuffer[ClassSpec]]()
    allClasses.foreach { c =>
      useSites(c).map(_.classSpec.get).foreach { u =>
        if (classFile(u) == classFile(c)) {
          val l = m.getOrElseUpdate(u.nameAsStr, ListBuffer())
          if (!l.exists(_ eq c)) l += c
        }
      }
    }
    m.map(kv => kv._1 -> kv._2.toList).toMap
  }

  /** The uses of a type as a field or a parse instance of `cs`, with the arguments. */
  private def useSites(cs: ClassSpec): List[UserType] = {
    def of(dt: DataType): List[UserType] = dt match {
      case ut: UserType if ut.classSpec.isDefined => List(ut)
      case st: SwitchType => st.cases.values.toList.flatMap(of)
      case _ => Nil
    }
    cs.seq.flatMap(a => of(a.dataType)) ++ cs.instances.values.toList.flatMap {
      case p: ParseInstanceSpec => of(p.dataType)
      case _ => Nil
    }
  }

  /** The types of the same description that have a field of the type. */
  private def usersOf(cs: ClassSpec): List[ClassSpec] = usersMemo.getOrElse(cs.nameAsStr, Nil)

  private def ancestors(cs: ClassSpec, hops: Int): List[ClassSpec] = {
    var cur = List(cs)
    for (_ <- 1 to hops) {
      val next = ListBuffer[ClassSpec]()
      cur.flatMap(usersOf).foreach(c => if (!next.exists(_ eq c)) next += c)
      cur = next.toList
    }
    cur
  }

  private def memberOpt(cs: ClassSpec, name: String): Option[MemberSpec] =
    try Some(provider.resolveMember(cs, name)) catch { case _: Throwable => None }

  private def chainOf(e: Ast.expr): Option[(String, List[String])] = e match {
    case Ast.expr.Name(Ast.identifier(n)) if n == Identifier.PARENT || n == Identifier.ROOT => Some((n, Nil))
    case Ast.expr.Attribute(v, Ast.identifier(a)) => chainOf(v).map(c => (c._1, c._2 :+ a))
    case _ => None
  }

  /** A name followed by members, whatever the name is. */
  private def isChain(e: Ast.expr): Boolean = e match {
    case _: Ast.expr.Name => true
    case Ast.expr.Attribute(v, _) => isChain(v)
    case Ast.expr.CastToType(v, _) => isChain(v)
    case _ => false
  }

  private def chainNames(e: Ast.expr): List[String] = e match {
    case Ast.expr.Name(Ast.identifier(n)) => List(n)
    case Ast.expr.Attribute(v, Ast.identifier(a)) => chainNames(v) :+ a
    case Ast.expr.CastToType(v, _) => chainNames(v)
    case _ => Nil
  }

  /** The expression as it is written in a description, for messages. */
  private def showExpr(e: Ast.expr): String = {
    import Ast.expr._
    def op(o: Ast.operator): String = o match {
      case Ast.operator.Add => "+"
      case Ast.operator.Sub => "-"
      case Ast.operator.Mult => "*"
      case Ast.operator.Div => "/"
      case Ast.operator.Mod => "%"
      case Ast.operator.LShift => "<<"
      case Ast.operator.RShift => ">>"
      case Ast.operator.BitOr => "|"
      case Ast.operator.BitXor => "^"
      case Ast.operator.BitAnd => "&"
    }
    def cmp(o: Ast.cmpop): String = o match {
      case Ast.cmpop.Eq => "=="
      case Ast.cmpop.NotEq => "!="
      case Ast.cmpop.Lt => "<"
      case Ast.cmpop.LtE => "<="
      case Ast.cmpop.Gt => ">"
      case Ast.cmpop.GtE => ">="
    }
    e match {
      case Name(Ast.identifier(n)) => n
      case Attribute(v, Ast.identifier(a)) => showExpr(v) + "." + a
      case IntNum(n) => n.toString
      case Bool(b) => b.toString
      case Str(s) => "\"" + s + "\""
      case BinOp(l, o, r) => s"(${showExpr(l)} ${op(o)} ${showExpr(r)})"
      case Compare(l, o, r) => s"${showExpr(l)} ${cmp(o)} ${showExpr(r)}"
      case BoolOp(o, vs) => vs.map(showExpr).mkString(if (o == Ast.boolop.And) " and " else " or ")
      case UnaryOp(o, v) => (if (o == Ast.unaryop.Not) "not " else if (o == Ast.unaryop.Minus) "-" else "~") + showExpr(v)
      case IfExp(c, a, b) => s"${showExpr(c)} ? ${showExpr(a)} : ${showExpr(b)}"
      case CastToType(v, ty) => s"${showExpr(v)}.as<${ty.names.mkString("::")}>"
      case Subscript(a, i) => s"${showExpr(a)}[${showExpr(i)}]"
      case Call(f, args) => s"${showExpr(f)}(${args.map(showExpr).mkString(", ")})"
      case List(es) => es.map(showExpr).mkString("[", ", ", "]")
      case EnumByLabel(en, l, _) => s"${en.name}::${l.name}"
      case _ => "..."
    }
  }

  private def isPrimDt(dt: DataType): Boolean = dt match {
    case _: IntType | _: EnumType | _: BooleanType => true
    case _ => false
  }

  /** What an expression of outside values stands for, before it is a value of a known type. */
  private sealed trait OV
  private case class OVal(dt: DataType) extends OV
  private case class OParent(hops: Int) extends OV
  private case object ORoot extends OV
  private case object OIo extends OV

  private def memberValue(c: ClassSpec, a: String): Option[OV] = memberOpt(c, a).flatMap {
    case p: ParamDefSpec => Some(OVal(p.dataType))
    case at: AttrSpec =>
      if (at.cond.repeat != NoRepeat) Some(OVal(ArrayTypeInStream(at.dataType))) else Some(OVal(at.dataType))
    case v: ValueInstanceSpec => Some(OVal(v.dataType))
    case _ => None
  }

  private def isIntLike(o: OV): Boolean = o match {
    case OVal(_: IntType | _: EnumType) => true
    case _ => false
  }

  private def isBoolLike(o: OV): Boolean = o match {
    case OVal(_: BooleanType) => true
    case _ => false
  }

  /**
    * The type of an expression of `cs` that depends only on outside values (and literals), and whether it depends on
    * at least one. `None` for an expression that uses a value of the type itself, or that this does not understand.
    */
  private def outTypeOf(cs: ClassSpec, e: Ast.expr): Option[(OV, Boolean)] = {
    import Ast.expr._
    def both(l: Ast.expr, r: Ast.expr)(f: (OV, OV) => Option[OV]): Option[(OV, Boolean)] =
      outTypeOf(cs, l).flatMap { case (a, x) =>
        outTypeOf(cs, r).flatMap { case (b, y) => f(a, b).map(v => (v, x || y)) }
      }
    e match {
      case IntNum(_) | EnumByLabel(_, _, _) => Some((OVal(CalcIntType), false))
      case Bool(_) => Some((OVal(CalcBooleanType), false))
      case Str(_) => Some((OVal(CalcStrType), false))
      case Name(Ast.identifier(n)) =>
        if (n == Identifier.PARENT) Some((OParent(1), true))
        else if (n == Identifier.ROOT) { if (rootOf(cs) eq cs) None else Some((ORoot, true)) }
        else cs.params.find(p => idRaw(p.id) == n) match {
          case Some(p) if !isPrimDt(p.dataType) => Some((OVal(p.dataType), true))
          case _ => None
        }
      case Attribute(v, Ast.identifier(a)) =>
        outTypeOf(cs, v).flatMap { case (ov, _) =>
          val m: Option[OV] = ov match {
            case OParent(h) =>
              if (a == Identifier.PARENT) Some(OParent(h + 1))
              else if (a == Identifier.IO) Some(OIo)
              else ancestors(cs, h).view.flatMap(c => memberValue(c, a)).headOption
            case ORoot => if (a == Identifier.IO) None else memberValue(rootOf(cs), a)
            case OVal(ut: UserType) =>
              if (a.startsWith("_")) { if (a == Identifier.IO) Some(OIo) else None }
              else ut.classSpec.flatMap(c => memberValue(c, a))
            case OVal(_: StrType | _: BytesType) =>
              if (a == "length" || a == "size") Some(OVal(CalcIntType)) else None
            case OVal(_: ArrayType) => if (a == "size") Some(OVal(CalcIntType)) else None
            case OIo => if (a == "size") Some(OVal(CalcIntType)) else None
            case OVal(KaitaiStreamType | OwnedKaitaiStreamType) => if (a == "size") Some(OVal(CalcIntType)) else None
            case _ => None
          }
          m.map(x => (x, true))
        }
      case CastToType(v, ty) =>
        // an outside value that is cast to a type is that value; the caller reads it as its own, whose type it knows
        outTypeOf(cs, v).flatMap {
          case (ov @ (OParent(_) | ORoot | OVal(_: StructType)), true) if !ty.isArray =>
            val c = try Some(provider.resolveClassSpec(ty)) catch { case _: Throwable => None }
            c.map { cl =>
              val u = UserTypeInstream(cl.name, None)
              u.classSpec = Some(cl)
              (OVal(u), true)
            }
          case _ => None
        }
      case Subscript(a, i) =>
        both(a, i) {
          case (OVal(at: ArrayType), ix) if isIntLike(ix) => Some(OVal(at.elType))
          case (OVal(_: BytesType), ix) if isIntLike(ix) => Some(OVal(CalcIntType))
          case _ => None
        }
      case BinOp(l, _, r) => both(l, r) { (a, b) => if (isIntLike(a) && isIntLike(b)) Some(OVal(CalcIntType)) else None }
      case Compare(l, _, r) => both(l, r)((_, _) => Some(OVal(CalcBooleanType)))
      // the part of an outside string: a string, which the caller computes where an expression with it needs it
      case Call(Attribute(v, Ast.identifier("substring")), Seq(from, to)) =>
        both(v, from) {
          case (OVal(_: StrType), f) if isIntLike(f) => Some(OVal(CalcStrType))
          case _ => None
        }.flatMap { case (sv, x) => outTypeOf(cs, to).filter(t => isIntLike(t._1)).map(t => (sv, x || t._2)) }
      case BoolOp(_, vs) =>
        val ts = vs.map(outTypeOf(cs, _))
        if (ts.forall(t => t.exists(x => isBoolLike(x._1)))) Some((OVal(CalcBooleanType), ts.exists(_.get._2))) else None
      case UnaryOp(o, v) =>
        outTypeOf(cs, v).flatMap { case (t, x) =>
          if (o == Ast.unaryop.Not) { if (isBoolLike(t)) Some((OVal(CalcBooleanType), x)) else None }
          else if (isIntLike(t)) Some((OVal(CalcIntType), x)) else None
        }
      case IfExp(c, a, b) =>
        for {
          cx <- outTypeOf(cs, c) if isBoolLike(cx._1)
          ax <- outTypeOf(cs, a)
          bx <- outTypeOf(cs, b)
          r <- if (isBoolLike(ax._1) && isBoolLike(bx._1)) Some(OVal(CalcBooleanType))
               else if (isIntLike(ax._1) && isIntLike(bx._1)) Some(OVal(CalcIntType)) else None
        } yield (r, cx._2 || ax._2 || bx._2)
      case _ => None
    }
  }

  /** The type of a value that is passed as it is; an integer that an expression computes is an S64. */
  private def refType(dt: DataType): DataType = dt match {
    case CalcIntType => IntMultiType(signed = true, Width8, Some(LittleEndian))
    // a value instance with `enum` has no integer type of its own: it is a label of the enumeration, read as an S64
    case et @ EnumType(_, _, CalcIntType) =>
      val e = EnumType(et.name, et.owner, IntMultiType(signed = true, Width8, Some(LittleEndian)))
      e.enumSpec = et.enumSpec
      e
    case other => other
  }

  /** An expression that has a value of a type that is not passed on its own (a string, a user type, ...) in it. */
  private def hasWholeValue(cs: ClassSpec, e: Ast.expr): Boolean = {
    import Ast.expr._
    if (isChain(e)) outTypeOf(cs, e) match {
      case Some((OVal(dt), true)) => !isPrimDt(dt)
      case Some((_, true)) => true
      case _ => false
    }
    else e match {
      case Attribute(v, _) => hasWholeValue(cs, v)
      case BinOp(l, _, r) => hasWholeValue(cs, l) || hasWholeValue(cs, r)
      case Compare(l, _, r) => hasWholeValue(cs, l) || hasWholeValue(cs, r)
      case BoolOp(_, vs) => vs.exists(hasWholeValue(cs, _))
      case UnaryOp(_, v) => hasWholeValue(cs, v)
      case IfExp(a, b, c) => hasWholeValue(cs, a) || hasWholeValue(cs, b) || hasWholeValue(cs, c)
      case Call(Attribute(v, Ast.identifier("substring")), args) => hasWholeValue(cs, v) || args.exists(hasWholeValue(cs, _))
      case Call(f, args) => hasWholeValue(cs, f) || args.exists(hasWholeValue(cs, _))
      case Subscript(a, b) => hasWholeValue(cs, a) || hasWholeValue(cs, b)
      case _ => false
    }
  }

  private def procExprs(p: Option[ProcessExpr]): List[Ast.expr] = p match {
    case Some(ProcessXor(k)) => List(k)
    case Some(ProcessRotate(_, k)) => List(k)
    case Some(ProcessCustom(_, args)) => args.toList
    case _ => Nil
  }

  /** The arguments of a use of a type that are passed: those for parameters that are integers, booleans or enumerations. */
  private def passedArgs(ut: UserType): List[Ast.expr] = ut.classSpec match {
    case Some(c) if c.params.size == ut.args.size =>
      ut.args.zip(c.params).collect { case (a, p) if isPrimDt(p.dataType) => a }.toList
    case _ => ut.args.toList
  }

  private def dtExprs(dt: DataType): List[Ast.expr] = dt match {
    case BytesLimitType(size, _, _, _, proc) => size :: procExprs(proc)
    case BytesEosType(_, _, _, proc) => procExprs(proc)
    case BytesTerminatedType(_, _, _, _, proc) => procExprs(proc)
    case StrFromBytesType(bt, _, _) => dtExprs(bt)
    case ut: UserTypeFromBytes => passedArgs(ut) ++ dtExprs(ut.bytes) ++ procExprs(ut.process)
    case ut: UserType => passedArgs(ut)
    case st: SwitchType => st.on :: st.cases.toList.flatMap { case (k, v) => k :: dtExprs(v) }
    case _ => Nil
  }

  private def validExprs(v: Option[ValidationSpec]): List[Ast.expr] = v match {
    case Some(ValidationEq(e)) => List(e)
    case Some(ValidationMin(e)) => List(e)
    case Some(ValidationMax(e)) => List(e)
    case Some(ValidationRange(lo, hi)) => List(lo, hi)
    case Some(ValidationAnyOf(vs)) => vs.toList
    // the check translates `l != r` as `l == r`, and an expression of values from outside is found as it is translated
    case Some(ValidationExpr(Ast.expr.Compare(l, Ast.cmpop.NotEq, r))) => List(Ast.expr.Compare(l, Ast.cmpop.Eq, r))
    case Some(ValidationExpr(e)) => List(e)
    case _ => Nil
  }

  private def attrExprs(a: AttrLikeSpec): List[Ast.expr] =
    a.cond.ifExpr.toList ++ (a.cond.repeat match {
      case RepeatExpr(e) => List(e)
      case RepeatUntil(e) => List(e)
      case _ => Nil
    }) ++ dtExprs(a.dataType) ++ (a match {
      case at: AttrSpec => validExprs(at.valid)
      case p: ParseInstanceSpec =>
        // the window that an `io` names is not an outside value: a procedure takes it as an argument
        validExprs(p.valid) ++ p.pos.toList ++ p.io.filterNot(isWindowIoShape).toList
      case _ => Nil
    })

  /** Every expression written in the type, except the calculation of a byte order that mentions `_parent` */
  private def outsideExprs(cs: ClassSpec): List[Ast.expr] =
    cs.seq.flatMap(attrExprs) ++ cs.instances.values.toList.flatMap {
      case v: ValueInstanceSpec => v.value :: v.ifExpr.toList
      case p: ParseInstanceSpec => attrExprs(p)
    } ++ (cs.meta.endian match {
      case Some(ce: CalcEndian) if !containsParent(ce.on) => ce.on :: ce.cases.keys.toList
      case _ => Nil
    })

  /**
    * The values from outside that the type needs for `expr`: the largest subexpressions that depend only on outside
    * values and are integers, booleans or enumerations, where such a subexpression has a string, a user type or the
    * like in it; otherwise the integer, boolean or enumeration that a chain `_parent.x`, `hdr.width` ends in.
    */
  private val ValueMethods = Set("to_s", "to_i", "reverse", "length", "size", "first", "last", "min", "max")

  private def scanRefs(cs: ClassSpec, expr: Ast.expr): List[(Ast.expr, DataType)] = {
    val out = ListBuffer[(Ast.expr, DataType)]()
    def isRootIoChain(e: Ast.expr): Boolean = chainOf(e) match {
      case Some((Identifier.ROOT, Identifier.IO :: _)) => true
      case _ => false
    }
    def children(e: Ast.expr): Unit = e match {
      case Ast.expr.Attribute(v, _) => walk(v)
      case Ast.expr.BinOp(l, _, r) => walk(l); walk(r)
      case Ast.expr.Compare(l, _, r) => walk(l); walk(r)
      case Ast.expr.BoolOp(_, vs) => vs.foreach(walk)
      case Ast.expr.UnaryOp(_, v) => walk(v)
      case Ast.expr.IfExp(a, b, c) => walk(a); walk(b); walk(c)
      case Ast.expr.Call(f, args) => walk(f); args.foreach(walk)
      case Ast.expr.Subscript(a, b) => walk(a); walk(b)
      case Ast.expr.List(es) => es.foreach(walk)
      case Ast.expr.CastToType(v, _) => walk(v)
      case Ast.expr.EnumById(_, v, _) => walk(v)
      case _ =>
    }
    def checkRoot(c: List[String]): Unit =
      if (c.head == Identifier.ROOT && !c.tail.headOption.contains(Identifier.IO) && c.tail.nonEmpty && isRecursive(rootOf(cs)))
        // The value that a nested top-level value would need is the one of the outermost value, not its own.
        unsupported("`_root` in a description whose top-level type contains itself")
    def walk(e: Ast.expr): Unit = {
      if (isChain(e)) checkRoot(chainNames(e))
      val typed = if (isRootIoChain(e)) None else outTypeOf(cs, e)
      typed match {
        // `_parent.x.to_s`: a method of the value of the chain, which is not a member of it
        case None => e match {
          // `_root._io` is the stream over the whole buffer in every type: nothing of it comes from outside
          case _ if isRootIoChain(e) => ()
          case Ast.expr.Attribute(v, Ast.identifier(m)) if isChain(v) && !isRootIoChain(v) && outTypeOf(cs, v).isDefined && ValueMethods.contains(m) => walk(v)
          case _ => walkOther(e, typed)
        }
        case _ => walkOther(e, typed)
      }
    }
    def walkOther(e: Ast.expr, typed: Option[(OV, Boolean)]): Unit = {
      typed match {
        // the whole value of a parameter that is kept as a whole is not passed on its own
        case _ if isWholeUse(cs, e) => ()
        case Some((OVal(dt), true)) if isPrimDt(dt) =>
          if (isChain(e) || hasWholeValue(cs, e)) { chainLeaves(e).foreach(checkRoot); out += ((e, refType(dt))) } else children(e)
        case Some((OParent(_), true)) => unsupported(s"`${showExpr(e)}` used as a value")
        case Some((ORoot, true)) => unsupported(s"`${showExpr(e)}` used as a value")
        case Some((OIo, true)) => unsupported(s"`${showExpr(e)}`: only `.size` of a stream from outside is supported")
        case Some((OVal(dt), true)) if isChain(e) =>
          unsupported(s"`${showExpr(e)}` has the type ${describeType(dt)}; $passedKinds")
        case None if isChain(e) && !isRootIoChain(e) && (chainNames(e).head == Identifier.PARENT || (chainNames(e).head == Identifier.ROOT && !(rootOf(cs) eq cs))) =>
          val hops = chainNames(e).takeWhile(_ == Identifier.PARENT).size
          if (chainNames(e).head == Identifier.PARENT && ancestors(cs, hops).isEmpty)
            unsupported(s"`${List.fill(hops)("_parent").mkString(".")}` in type ${cs.nameAsStr}, which no type of the description has as a field")
          else unsupported(s"`${showExpr(e)}`: no such member in the type that has the field, or not a value that can be passed")
        case _ => children(e)
      }
    }
    walk(expr)
    out.toList
  }

  private def describeType(dt: DataType): String = dt match {
    case _: StrType => "string"
    case _: BytesType => "bytes"
    case _: UserType => "a user type"
    case _: ArrayType => "array"
    case _: FloatType => "float"
    case other => other.toString
  }

  /** What a type can get from outside; the end of the message for a value of any other type. */
  private val passedKinds =
    "a value from outside is an integer, a boolean or an enumeration, or a parameter of a user type that is kept as a whole"

  private def refParamType(dt: DataType, source: String): String = dt match {
    case _: IntType | _: EnumType | _: BooleanType => intAda(dt)
    case other => unsupported(s"`$source` has the type ${describeType(other)}; $passedKinds")
  }

  /** The name of the parameter of `Parse` for an expression: `_parent.x` is `parent_x`; another expression is named after its first chain. */
  private def rawName(expr: Ast.expr, taken: Seq[Ref]): String = {
    def path(e: Ast.expr): Option[String] = e match {
      case Ast.expr.Name(Ast.identifier(n)) => Some(n.stripPrefix("_"))
      case Ast.expr.Attribute(v, Ast.identifier(a)) => path(v).map(_ + "_" + a.stripPrefix("_"))
      case Ast.expr.Subscript(v, Ast.expr.IntNum(i)) => path(v).map(_ + "_" + i)
      case Ast.expr.CastToType(v, _) => path(v)
      case _ => None
    }
    val raw =
      if (path(expr).isDefined) path(expr).get
      else chainLeaves(expr).headOption.map(_.map(_.stripPrefix("_")).mkString("_") + "_expr").getOrElse("outside_expr")
    if (!taken.exists(_.raw == raw)) raw
    else Iterator.from(2).map(i => s"${raw}_$i").find(n => !taken.exists(_.raw == n)).get
  }

  /** The chains in an expression, in the order of reading. */
  private def chainLeaves(e: Ast.expr): List[List[String]] = {
    import Ast.expr._
    if (isChain(e)) chainNames(e) :: Nil
    else e match {
      case Attribute(v, _) => chainLeaves(v)
      case BinOp(l, _, r) => chainLeaves(l) ++ chainLeaves(r)
      case Compare(l, _, r) => chainLeaves(l) ++ chainLeaves(r)
      case BoolOp(_, vs) => vs.toList.flatMap(chainLeaves)
      case UnaryOp(_, v) => chainLeaves(v)
      case IfExp(a, b, c) => chainLeaves(a) ++ chainLeaves(b) ++ chainLeaves(c)
      case Call(f, args) => chainLeaves(f) ++ args.flatMap(chainLeaves)
      case Subscript(a, b) => chainLeaves(a) ++ chainLeaves(b)
      case _ => Nil
    }
  }

  /** The node of an expression, rebuilt with `f` applied to each child */
  private def mapChildren(e: Ast.expr)(f: Ast.expr => Ast.expr): Ast.expr = {
    import Ast.expr._
    e match {
      case Attribute(v, a) => Attribute(f(v), a)
      case BinOp(l, o, r) => BinOp(f(l), o, f(r))
      case Compare(l, o, r) => Compare(f(l), o, f(r))
      case BoolOp(o, vs) => BoolOp(o, vs.map(f))
      case UnaryOp(o, v) => UnaryOp(o, f(v))
      case IfExp(a, b, c) => IfExp(f(a), f(b), f(c))
      case Call(g, args) => Call(f(g), args.map(f))
      case Subscript(a, b) => Subscript(f(a), f(b))
      case List(es) => List(es.map(f))
      case CastToType(v, t) => CastToType(f(v), t)
      case EnumById(n, v, t) => EnumById(n, f(v), t)
      case other => other
    }
  }

  private def parentHops(e: Ast.expr): Option[Int] = e match {
    case Ast.expr.Name(Ast.identifier(Identifier.PARENT)) => Some(1)
    case Ast.expr.Attribute(v, Ast.identifier(Identifier.PARENT)) => parentHops(v).map(_ + 1)
    case _ => None
  }

  private def parentChain(hops: Int): Ast.expr =
    (2 to hops).foldLeft[Ast.expr](Ast.expr.Name(Ast.identifier(Identifier.PARENT)))((v, _) =>
      Ast.expr.Attribute(v, Ast.identifier(Identifier.PARENT)))

  /**
    * The expression `e` of the type `callee`, which `caller` uses with the arguments of `ut`, as it reads in `caller`:
    * what is `_parent.x` for the callee is `x`, a parameter is the argument that the caller gives for it.
    */
  private def liftExpr(caller: ClassSpec, ut: UserType, callee: ClassSpec, e0: Ast.expr): Ast.expr = {
    // a cast of an outside value only tells its type; the caller reads the value as its own
    def strip(e: Ast.expr): Ast.expr = e match {
      case Ast.expr.CastToType(v, _) if isChain(v) => strip(v)
      case _ => mapChildren(e)(strip)
    }
    def go(e: Ast.expr): Ast.expr = e match {
      case Ast.expr.Attribute(v, Ast.identifier(a)) if parentHops(e).isEmpty && parentHops(v).isDefined =>
        val h = parentHops(v).get
        if (ut.forcedParent.isDefined) {
          val base: Ast.expr = ut.forcedParent.get match {
            case Ast.expr.Bool(false) =>
              unsupported(s"the key `parent: false` on a field of type ${callee.nameAsStr}, which uses `_parent`")
            case p => p
          }
          Ast.expr.Attribute((2 to h).foldLeft(base)((x, _) => Ast.expr.Attribute(x, Ast.identifier(Identifier.PARENT))), Ast.identifier(a))
        } else if (h == 1) Ast.expr.Name(Ast.identifier(a))
        else Ast.expr.Attribute(parentChain(h - 1), Ast.identifier(a))
      case _ if parentHops(e).isDefined =>
        val h = parentHops(e).get
        if (ut.forcedParent.isDefined) unsupported("`_parent` used as a value")
        else if (h == 1) unsupported("`_parent` used as a value") else parentChain(h - 1)
      case Ast.expr.Attribute(v, Ast.identifier(a))
          if (rootOf(caller) eq caller) && a != Identifier.IO && chainOf(v).exists(c => c._1 == Identifier.ROOT && c._2.isEmpty) =>
        Ast.expr.Name(Ast.identifier(a))
      case Ast.expr.Name(Ast.identifier(n)) if callee.params.exists(p => idRaw(p.id) == n && !isPrimDt(p.dataType)) =>
        ut.args(callee.params.indexWhere(p => idRaw(p.id) == n))
      case _ =>
        mapChildren(e)(go) match {
          // an element of a list that the caller gives as an argument
          case Ast.expr.Subscript(Ast.expr.List(es), Ast.expr.IntNum(i)) if i >= 0 && i < es.size => es(i.toInt)
          case other => other
        }
    }
    go(strip(e0))
  }

  private def containsRoot(e: Ast.expr): Boolean = e match {
    case Ast.expr.Name(Ast.identifier(Identifier.ROOT)) => true
    case _ =>
      var found = false
      mapChildren(e) { c => if (containsRoot(c)) found = true; c }
      found
  }

  private lazy val refsMemo: Map[String, List[Ref]] = {
    val refs = mutable.LinkedHashMap[String, ListBuffer[Ref]]()
    allClasses.foreach(c => refs(c.nameAsStr) = ListBuffer())
    def add(c: ClassSpec, e: Ast.expr, dt: DataType): Boolean =
      if (refs(c.nameAsStr).exists(_.expr == e)) false
      else {
        guard(c.path)(refParamType(dt, showExpr(e)))
        if (refs(c.nameAsStr).size >= 64) fail(c.path, "more than 64 values from outside are needed by one type")
        val r = Ref(e, rawName(e, refs(c.nameAsStr).toList))
        refs(c.nameAsStr) += r
        refTypes((c.nameAsStr, r)) = dt
        true
      }
    allClasses.foreach { c =>
      guard(c.path) {
        outsideExprs(c).foreach(e => scanRefs(c, e).foreach { case (x, dt) => add(c, x, dt) })
      }
    }
    var changed = true
    while (changed) {
      changed = false
      allClasses.foreach { c =>
        useSites(c).foreach { ut =>
          val b = ut.classSpec.get
          if (ut.args.size == b.params.size) refs(b.nameAsStr).toList.foreach { rb =>
            if (!(containsRoot(rb.expr) && (rootOf(c) ne rootOf(b)))) guard(c.path) {
              val up = liftExpr(c, ut, b, rb.expr)
              scanRefs(c, up).foreach { case (x, dt) => changed |= add(c, x, dt) }
            }
          }
        }
      }
    }
    allClasses.foreach { c =>
      refs(c.nameAsStr).find(r => containsParent(r.expr)).foreach { r =>
        if (rootOf(c) eq c) fail(c.path, s"`${r.source}` in the top-level type of a description, which has no parent")
      }
    }
    refs.map(kv => kv._1 -> kv._2.toList).toMap
  }

  private def refsOf(cs: ClassSpec): List[Ref] = refsMemo.getOrElse(cs.nameAsStr, Nil)

  /** The parameters of the type that are passed to `Parse` and kept in `T`: those that are integers, booleans or enumerations. */
  private def keptParams(cs: ClassSpec): List[ParamDefSpec] = cs.params.filter(p => isPrimDt(p.dataType))

  /**
    * The parameters of a user type (or of the type `struct`, cast to one) that the type uses as a whole: the bare name,
    * or the name cast to the type. The record copies the value, `X : Pkg.T`, since `T` has no pointers; the caller
    * passes its own value. A parameter that the type only reads members of is not copied: the caller passes the
    * integers, booleans and enumerations that are read (`refsOf`), which costs nothing in the record.
    */
  private val wholeMemo = mutable.Map[String, List[(ParamDefSpec, ClassSpec)]]()
  private def wholeParams(cs: ClassSpec): List[(ParamDefSpec, ClassSpec)] = wholeMemo.getOrElseUpdate(cs.nameAsStr, {
    val exprs = outsideExprs(cs)
    cs.params.toList.flatMap { p =>
      val name = idRaw(p.id)
      var bare = false
      val casts = ListBuffer[ClassSpec]()
      def walk(e: Ast.expr, underAttr: Boolean): Unit = e match {
        case Ast.expr.Name(Ast.identifier(n)) if n == name => if (!underAttr) bare = true
        case Ast.expr.CastToType(Ast.expr.Name(Ast.identifier(n)), ty) if n == name =>
          if (!underAttr && !ty.isArray) casts ++= (try Some(provider.resolveClassSpec(ty)) catch { case _: Throwable => None })
        case Ast.expr.Attribute(v, _) => walk(v, underAttr = true)
        case other => exprKids(other).foreach(walk(_, underAttr = false))
      }
      exprs.foreach(walk(_, underAttr = false))
      p.dataType match {
        case ut: UserType if ut.classSpec.exists(c => !c.meta.isOpaque) =>
          val c = ut.classSpec.get
          if (bare || casts.exists(_ eq c)) List((p, c)) else Nil
        case _: StructType =>
          val distinct = casts.toList.groupBy(_.nameAsStr).values.map(_.head).toList
          distinct match {
            case Nil => Nil
            case List(c) if !c.meta.isOpaque => List((p, c))
            case _ => fail(p.path, s"parameter `$name` of the type `struct` that is cast to ${distinct.map(c => "`" + c.nameAsStr + "`").mkString(" and ")}: the value would have to be several types")
          }
        case _ => Nil
      }
    }
  })

  /** The data type of a whole parameter as a user type, also for one declared as `struct` */
  private def wholeTypeOf(cs: ClassSpec, p: ParamDefSpec): DataType =
    wholeParams(cs).find(_._1.id == p.id).map { case (_, c) =>
      val u = UserTypeInstream(c.name, None)
      u.classSpec = Some(c)
      u: DataType
    }.getOrElse(p.dataType)

  override def wholeParamClass(cs: ClassSpec, p: ParamDefSpec): Option[ClassSpec] = wholeParams(cs).find(_._1.id == p.id).map(_._2)

  /** The type of a whole parameter in Ada, as seen from the package of `cs` */
  private def wholeType(c: ClassSpec): String = {
    val u = UserTypeInstream(c.name, None)
    u.classSpec = Some(c)
    userPkg(u) + ".T"
  }

  /** Whether a whole parameter is the one named by the expression: `p` or `p.as<T>` */
  private def isWholeUse(cs: ClassSpec, e: Ast.expr): Boolean = {
    def nameOf(x: Ast.expr): Option[String] = x match {
      case Ast.expr.Name(Ast.identifier(n)) => Some(n)
      case Ast.expr.CastToType(v, _) => nameOf(v)
      case _ => None
    }
    nameOf(e).exists(n => wholeParams(cs).exists(w => idRaw(w._1.id) == n))
  }

  override def outsideRef(cs: ClassSpec, e: Ast.expr): Option[Either[(String, DataType), Ast.expr]] = e match {
    case _: Ast.expr.IntNum | _: Ast.expr.Str | _: Ast.expr.Bool => None
    case _ =>
      chainOf(e) match {
        case Some((Identifier.ROOT, attrs)) if attrs.nonEmpty && attrs.head != Identifier.IO && (rootOf(cs) eq cs) =>
          Some(Right(attrs.tail.foldLeft[Ast.expr](Ast.expr.Name(Ast.identifier(attrs.head)))((v, a) => Ast.expr.Attribute(v, Ast.identifier(a)))))
        case _ =>
          refsOf(cs).find(_.expr == e).map(r => Left((r.adaName, refTypes((cs.nameAsStr, r)))))
      }
  }

  /** Names of the seq fields of `cs` that the value of `e` depends on, instances taken apart. */
  private def memberDeps(cs: ClassSpec, e: Ast.expr, seen: Set[String] = Set()): Set[String] = e match {
    case Ast.expr.Name(Ast.identifier(n)) if !n.startsWith("_") =>
      memberOpt(cs, n) match {
        case Some(v: ValueInstanceSpec) if !seen.contains(n) =>
          (v.value :: v.ifExpr.toList).flatMap(x => memberDeps(cs, x, seen + n)).toSet
        case Some(_: AttrSpec) => Set(n)
        case _ => Set()
      }
    case Ast.expr.Attribute(v, _) => memberDeps(cs, v, seen)
    case Ast.expr.BinOp(l, _, r) => memberDeps(cs, l, seen) ++ memberDeps(cs, r, seen)
    case Ast.expr.Compare(l, _, r) => memberDeps(cs, l, seen) ++ memberDeps(cs, r, seen)
    case Ast.expr.BoolOp(_, vs) => vs.flatMap(memberDeps(cs, _, seen)).toSet
    case Ast.expr.UnaryOp(_, v) => memberDeps(cs, v, seen)
    case Ast.expr.IfExp(a, b, c) => memberDeps(cs, a, seen) ++ memberDeps(cs, b, seen) ++ memberDeps(cs, c, seen)
    case Ast.expr.Call(f, args) => memberDeps(cs, f, seen) ++ args.flatMap(memberDeps(cs, _, seen))
    case Ast.expr.Subscript(a, b) => memberDeps(cs, a, seen) ++ memberDeps(cs, b, seen)
    case Ast.expr.List(es) => es.flatMap(memberDeps(cs, _, seen)).toSet
    case _ => Set()
  }

  // ------------------------------------------- parse instances that the seq needs

  private def exprKids(e: Ast.expr): List[Ast.expr] = e match {
    case Ast.expr.Attribute(v, _) => List(v)
    case Ast.expr.BinOp(l, _, r) => List(l, r)
    case Ast.expr.Compare(l, _, r) => List(l, r)
    case Ast.expr.BoolOp(_, vs) => vs.toList
    case Ast.expr.UnaryOp(_, v) => List(v)
    case Ast.expr.IfExp(a, b, c) => List(a, b, c)
    case Ast.expr.Call(f, args) => f :: args.toList
    case Ast.expr.Subscript(a, b) => List(a, b)
    case Ast.expr.List(es) => es.toList
    case Ast.expr.CastToType(v, _) => List(v)
    case Ast.expr.EnumById(_, v, _) => List(v)
    case _ => Nil
  }

  /**
    * The expressions name the field `a` of `cs`: directly, as `_root.a` in the top type, or through the value
    * instances and the parse instances that they name.
    */
  private def namesField(cs: ClassSpec, es: List[Ast.expr], a: AttrLikeSpec): Boolean = {
    val seen = mutable.Set[String]()
    def named(n: String): Boolean =
      memberOpt(cs, n) match {
        case Some(m: AttrSpec) => m.id == a.id
        case Some(p: ParseInstanceSpec) if p.id == a.id => true
        case Some(v: ValueInstanceSpec) if !seen.contains(n) =>
          seen += n
          (v.value :: v.ifExpr.toList).exists(walk)
        case Some(p: ParseInstanceSpec) if !seen.contains(n) =>
          seen += n
          attrExprs(p).exists(walk)
        case _ => false
      }
    def walk(e: Ast.expr): Boolean = e match {
      case Ast.expr.Name(Ast.identifier(n)) if !n.startsWith("_") => named(n)
      case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.ROOT)), Ast.identifier(n)) if cs.upClass.isEmpty => named(n)
      case _ => exprKids(e).exists(walk)
    }
    es.exists(walk)
  }

  /** The attributes of `_io` that the expression uses */
  private def ioAttrsOf(e: Ast.expr): List[String] = e match {
    case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.IO)), Ast.identifier(a)) => List(a)
    case _ => exprKids(e).flatMap(ioAttrsOf)
  }

  /** A value instance of `cs` uses `_io`: the record holds the stream as `Parse` left it, for the accessors */
  private def valueUsesIo(cs: ClassSpec): Boolean =
    cs.instances.values.exists {
      case v: ValueInstanceSpec => (v.value :: v.ifExpr.toList).exists(mentionsIo)
      case _ => false
    }

  /** The value instances of `cs` that the expressions name, and those that these name in turn */
  private def valueNamesIn(cs: ClassSpec, es: List[Ast.expr]): Set[String] = {
    val seen = mutable.Set[String]()
    def walk(e: Ast.expr): Unit = e match {
      case Ast.expr.Name(Ast.identifier(n)) if !n.startsWith("_") =>
        memberOpt(cs, n) match {
          case Some(v: ValueInstanceSpec) if seen.add(n) => (v.value :: v.ifExpr.toList).foreach(walk)
          case _ =>
        }
      case _ => exprKids(e).foreach(walk)
    }
    es.foreach(walk)
    seen.toSet
  }

  /**
    * `_io.pos` and `_io.eof` of a value instance are what the stream had when `Parse` was done. The other targets take
    * them where the instance is first asked, which is the same only if the stream is the type's own (the type is the
    * root or has `size`: a type that is read in the stream of its parent leaves that stream wherever the parent goes
    * on) and nothing in the type asks the instance before it is done (the other targets keep the first value).
    */
  private def checkValueIo(cs: ClassSpec, v: ValueInstanceSpec): Unit = {
    val own = (v.value :: v.ifExpr.toList).flatMap(ioAttrsOf).toSet
    if (own.contains("pos") || own.contains("eof")) {
      val inStream = allClasses.exists(c => useSites(c).exists(u => u.isInstanceOf[UserTypeInstream] && u.classSpec.exists(_.nameAsStr == cs.nameAsStr)))
      if (inStream)
        throw new AdaUnsupported(s"`_io.pos` or `_io.eof` in the value instance `${v.id.humanReadable}` of the type `${cs.nameAsStr}`, which is also read in the stream of its parent: the other targets take them where the parent has got to when the instance is first asked, and the record cannot know that")
      val early = valueNamesIn(cs, cs.seq.toList.flatMap(attrExprs) ++ cs.instances.values.toList.collect { case p: ParseInstanceSpec => p }.flatMap(attrExprs))
      if (early.contains(v.id.humanReadable))
        throw new AdaUnsupported(s"`_io.pos` or `_io.eof` in the value instance `${v.id.humanReadable}`, which an expression of the `seq` or of a parse instance of the same type uses: the other targets keep the value of the first use, in the middle of the parse, and the accessor delivers the end of it")
    }
  }

  /** `_io` is written in the expression */
  private def mentionsIo(e: Ast.expr): Boolean = e match {
    case Ast.expr.Name(Ast.identifier(Identifier.IO)) => true
    case _ => exprKids(e).exists(mentionsIo)
  }

  /** `_io.pos` or `_io.eof` is written in the expression */
  private def mentionsIoPos(e: Ast.expr): Boolean = e match {
    case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.IO)), Ast.identifier("pos" | "eof")) => true
    case _ => exprKids(e).exists(mentionsIoPos)
  }

  /**
    * The parse instances of `cs` that the expressions need: those they name, and those that the value instances and
    * the parse instances they name need in turn, each after those it needs.
    */
  private def instanceUses(cs: ClassSpec, es: List[Ast.expr]): List[ParseInstanceSpec] = {
    val out = ListBuffer[ParseInstanceSpec]()
    val seenValues = mutable.Set[String]()
    def walk(e: Ast.expr, path: List[String]): Unit = e match {
      case Ast.expr.Name(Ast.identifier(n)) if !n.startsWith("_") =>
        memberOpt(cs, n) match {
          case Some(v: ValueInstanceSpec) if !seenValues.contains(n) =>
            seenValues += n
            (v.value :: v.ifExpr.toList).foreach(walk(_, path))
          case Some(p: ParseInstanceSpec) =>
            if (path.contains(n)) throw new AdaUnsupported(s"parse instances that need each other (`$n`)")
            if (!out.exists(_.id == p.id)) {
              attrExprs(p).foreach(walk(_, n :: path))
              if (!out.exists(_.id == p.id)) out += p
            }
          case _ =>
        }
      case _ => exprKids(e).foreach(walk(_, path))
    }
    es.foreach(walk(_, Nil))
    out.toList
  }

  /** Why `Parse` cannot keep the parse instance; empty if it can. */
  private def keptShape(p: ParseInstanceSpec): String = {
    val reason: Option[String] =
      if (p.cond.repeat.isInstanceOf[RepeatUntil]) Some("it has `repeat-until`")
      else if (p.cond.repeat != NoRepeat && AdaTranslator.fixedElement(p.dataType).isEmpty) Some("it has `repeat` and its elements are not integers or floats of a fixed size")
      else if (AdaTranslator.hasProcess(p.dataType)) Some("it has `process`")
      else if (p.pos.isEmpty) Some("it has no `pos`")
      else if (p.cond.ifExpr.isDefined) Some("it has `if`")
      else p.dataType match {
        case _: SwitchType => Some("its type depends on a value")
        case _: FloatType => Some("it is a float")
        case _ =>
          ioOf(p) match {
            case None => None
            case Some(e) if isRootIoExpr(e) =>
              if (attrExprs(p).exists(mentionsIoPos)) Some("it has `io: _root._io` and `_io.pos` or `_io.eof` in an expression") else None
            case Some(_) => Some("it has an `io` other than `_root._io`")
          }
      }
    reason.getOrElse("")
  }

  private val keptMemo = mutable.Map[String, List[ParseInstanceSpec]]()

  /** The parse instances of `cs` that an expression of its `seq` needs, and that `Parse` therefore keeps. */
  private def keptOf(cs: ClassSpec): List[ParseInstanceSpec] = keptMemo.getOrElseUpdate(cs.nameAsStr, {
    val all = guard(cs.path)(instanceUses(cs, cs.seq.toList.flatMap(attrExprs)))
    all.filter(p => keptShape(p).isEmpty)
  })

  private def isKept(cs: ClassSpec, p: ParseInstanceSpec): Boolean = keptOf(cs).exists(_.id == p.id)

  override def instanceNotKept(cs: ClassSpec, inst: ParseInstanceSpec): Option[String] =
    if (isKept(cs, inst)) None
    else {
      val shape = keptShape(inst)
      Some(if (shape.isEmpty) "only an instance that an expression of the `seq` needs can be used, and none does" else s"it cannot be kept: $shape")
    }

  /** The instance depends on `_io.pos` or `_io.eof`, itself or through the instances it needs */
  private def dependsOnIoPos(cs: ClassSpec, p: ParseInstanceSpec): Boolean =
    (p :: instanceUses(cs, attrExprs(p))).exists(q => attrExprs(q).exists(mentionsIoPos))

  /**
    * The expressions of a field by when they are evaluated: `ifE` always, at the start of the field; `start` once
    * when the field is there, before it is read; `until` after the first element of `repeat-until`; `valid` after the
    * field is read; `late` once per element of a repetition, or only in some case of a switch.
    */
  private case class Slots(ifE: List[Ast.expr], start: List[Ast.expr], until: List[Ast.expr], valid: List[Ast.expr], late: List[Ast.expr])

  private def slotsOf(a: AttrSpec): Slots = {
    val ifE = a.cond.ifExpr.toList
    val (own, perElement) = a.dataType match {
      case st: SwitchType => (List(st.on), st.cases.toList.flatMap { case (k, v) => k :: dtExprs(v) })
      case dt => (dtExprs(dt), Nil)
    }
    val valid = validExprs(a.valid)
    a.cond.repeat match {
      case NoRepeat => Slots(ifE, own, Nil, valid, perElement)
      case RepeatExpr(e) => Slots(ifE, List(e), Nil, Nil, own ++ perElement ++ valid)
      case RepeatEos => Slots(ifE, Nil, Nil, Nil, own ++ perElement ++ valid)
      case RepeatUntil(c) => Slots(ifE, own, List(c), Nil, perElement ++ valid)
    }
  }

  /** What `Parse` does to read the parse instances that the field needs, decided before the field is generated */
  private case class Plan(pre: List[String] = Nil, loop: List[String] = Nil, invariant: List[String] = Nil)

  private var plan: Plan = Plan()

  /** How often the generator of the field took `plan.pre`, and whether it took `plan.loop` */
  private var preTaken = 0
  private var loopTaken = false

  private def planLoop: List[String] = {
    loopTaken = true
    plan.loop
  }

  /** Terms for the loop invariant of the loop that reads parse instances */
  private def planInvariant: String = plan.invariant.map(" and then " + _).mkString

  /** Kept instances that `Parse` has read on every way to the field being generated, and those it reads inside a loop */
  private val certain = mutable.Set[String]()
  private val flagged = mutable.Set[String]()

  /**
    * `Parse` keeps the position where it read the parse instance (the component `X_At`), because `Write` cannot work
    * it out: it depends on `_io.pos` or `_io.eof`, the position or end of the stream where an expression of the `seq` first
    * needed the instance.
    */
  private def keptAt(cs: ClassSpec, p: ParseInstanceSpec): Boolean = config.readWrite && dependsOnIoPos(cs, p)

  /**
    * The statements that read the parse instance into `This`, at the position of `S`: from a copy of `S`, which is
    * joined to `S` afterwards, so that `S` stays where it is and fails if the instance cannot be read.
    */
  private def keptRead(cs: ClassSpec, p: ParseInstanceSpec, rc: RC, flag: Boolean): List[String] = {
    val nm = plain(idRaw(p.id))
    val bs = base(idRaw(p.id))
    val l = rc.scope.fresh("L")
    rc.scope.decls += s"$l : ${KS}Stream;"
    if (flag) rc.scope.needsInit = true
    val rcl = rc.copy(s = l, path = p.path)
    val init = if (ioOf(p).isDefined) s"$l := ${KS}Open (Buffer);" else s"$l := S;"
    val posT = T(p.pos.get, rcl, "Pos")
    val seek = guarded(posT.guards, List(seekPos(l, posT, p, p.dataType, p.cond.repeat != NoRepeat)), rcl, init = false)
    val target = s"This.$nm"
    val reads =
      if (p.cond.repeat != NoRepeat) sliceReadStatements(cs, p, p.dataType, AdaTranslator.fixedElement(p.dataType).get, p.cond.repeat, rcl)
      else readValue(p.dataType, target, rcl) ++ p.valid.toList.flatMap(v => validate(v, p.dataType, target, rcl))
    val at = if (keptAt(cs, p)) List(s"This.${nm}_At := ${KS}Pos ($l);") else Nil
    val body = List(init) ++ seek ++ at ++ reads ++ List(s"${KS}Join (S, $l);")
    if (flag) List(s"if not This.${hasNm(bs)} then") ++ ind(body ++ List(s"This.${hasNm(bs)} := ${KS}OK (S);")) ++ List("end if;")
    else body
  }

  /**
    * Decides where `Parse` reads the parse instances that the field `a` (number `i` of the `seq`) needs, and puts it in
    * `plan`. An instance is read where an expression first needs it, once, and every instance that `Parse` keeps has
    * to be read on every way through `Parse`, because its accessor is a function. So an instance may be first needed
    * only where the field is certainly evaluated.
    */
  private def planAttr(cs: ClassSpec, a: AttrSpec, i: Int, rc: RC): Unit = {
    plan = Plan()
    val sl = slotsOf(a)
    val kq = q(idRaw(a.id))
    def need(es: List[Ast.expr]) = instanceUses(cs, es).filter(p => isKept(cs, p))
    def withDeps(ps: List[ParseInstanceSpec]) =
      ps.flatMap(p => need(attrExprs(p)) :+ p).distinct
    val ifU = need(sl.ifE)
    val startU = need(sl.start)
    val untilU = need(sl.until)
    val validU = need(sl.valid)
    val lateU = need(sl.late)
    if (ifU.isEmpty && startU.isEmpty && untilU.isEmpty && validU.isEmpty && lateU.isEmpty) return
    val pre = ListBuffer[String]()
    val loop = ListBuffer[String]()
    val inv = ListBuffer[String]()
    def key(p: ParseInstanceSpec) = idRaw(p.id)
    def fieldsBefore(p: ParseInstanceSpec): Unit =
      (p :: instanceUses(cs, attrExprs(p))).flatMap(attrExprs).flatMap(e => memberDeps(cs, e)).foreach { n =>
        if (cs.seq.indexWhere(x => idRaw(x.id) == n) >= i)
          throw new AdaUnsupported(s"parse instance `${key(p)}` is first needed by the field `${idRaw(a.id)}`, but it needs the field `$n`, which is read at the same place or after")
      }
    def top(ps: List[ParseInstanceSpec]): Unit = ps.filterNot(p => certain.contains(key(p))).foreach { p =>
      fieldsBefore(p)
      pre ++= keptRead(cs, p, rc, flag = false)
      certain += key(p)
    }
    def conditional(ps: List[ParseInstanceSpec], why: String): Unit = ps.filterNot(p => certain.contains(key(p))).foreach { p =>
      throw new AdaUnsupported(s"parse instance `${key(p)}` is first needed $why, where it may not be evaluated at all; it can be kept only if it is certainly read")
    }
    top(ifU)
    if (a.cond.ifExpr.isEmpty) {
      top(startU)
      // before the loop, where the position of the stream does not matter
      top(withDeps(untilU.filterNot(p => dependsOnIoPos(cs, p))))
      top(validU.filterNot(p => dependsOnIoPos(cs, p)))
      validU.filter(p => dependsOnIoPos(cs, p) && !certain.contains(key(p))).foreach { p =>
        throw new AdaUnsupported(s"parse instance `${key(p)}` is first needed by the `valid` of the field $kq and depends on `_io.pos` or `_io.eof`, which would be taken after the field is read")
      }
      val inLoop = withDeps(untilU.filter(p => dependsOnIoPos(cs, p))).filterNot(p => certain.contains(key(p)))
      inLoop.foreach { p =>
        fieldsBefore(p)
        flagged += key(p)
        loop ++= keptRead(cs, p, rc, flag = true)
        p.dataType match {
          case ut: UserType => inv += s"(if This.${hasNm(base(key(p)))} then ${userPkg(ut)}.Valid (This.${plain(key(p))}))"
          case _ =>
        }
      }
      inLoop.foreach(p => certain += key(p))
    } else {
      conditional(startU, s"by the field $kq, which has an `if`")
      conditional(untilU, s"by the field $kq, which has an `if`")
      conditional(validU, s"by the field $kq, which has an `if`")
    }
    conditional(lateU, s"by an expression of the field $kq that is evaluated for each element of a repetition, or only in some case of a `switch-on`")
    plan = Plan(pre.toList, loop.toList, inv.toList)
  }

  /** The accessor and the component of a parse instance that `Parse` keeps */
  private def genKeptInstance(cs: ClassSpec, p: ParseInstanceSpec, o: Out): Unit = {
    val nm = plain(idRaw(p.id))
    val bs = base(idRaw(p.id))
    val k = idRaw(p.id)
    val dt = p.dataType
    if (keptAt(cs, p)) o.comps += s"${nm}_At : ${KT}Length := 0;"
    if (p.cond.repeat != NoRepeat) {
      // elements of a fixed size: the slice of the buffer that holds them, and the accessors of a repeated field
      if (namesField(cs, attrExprs(p), p))
        throw new AdaUnsupported(s"parse instance `$k` with `repeat` whose own expressions (`repeat-expr`, `valid` or `pos`) use the instance itself")
      if (flagged.contains(k)) o.comps += s"${hasNm(bs)} : Boolean := False;"
      genSliceMembers(cs, p, dt, AdaTranslator.fixedElement(dt).get, p.cond.repeat, "Valid (This)", None, p.doc, o)
      o.kept += nm
      return
    }
    val (stored, default) = storedType(dt, p.path)
    o.comps += s"$nm : $stored${default.map(d => s" := $d").getOrElse("")};"
    stateBits(o, dt, nm)
    if (flagged.contains(k)) o.comps += s"${hasNm(bs)} : Boolean := False;"
    val after = List("Parse read it once, where an expression of the `seq` first needed it, and keeps it in This") ++
      (if (ioOf(p).isDefined) List("It is read from the whole of Buffer (`io: _root._io`)") else Nil)
    val pre = "Valid (This)"
    dt match {
      case et: EnumType =>
        enumAccessors(o, nm, bs, stored, et, pre, s"Instance ${q(k)}", "as the integer that is in the data", "The integer in the data", p.doc, after)
      case ut: UserType =>
        val pkg = userPkg(ut)
        accessor(o, nm, stored, pre, Some(s"$pkg.Valid ($nm'Result)"), s"This.$nm",
          comment = describe(List(s"Instance ${q(k)}, ${whatIs(dt)}"), p.doc, after))
        o.valid += s"$pkg.Valid (This.$nm)"
        if (hasBelongs(ut.classSpec.get)) o.belongs += s"$pkg.Belongs_To (This.$nm, Buffer)"
      case _: BytesType | _: StrType =>
        accessor(o, nm, stored, pre, None, s"This.$nm", comment = describe(sliceHead(s"Instance ${q(k)}", dt), p.doc, after))
        o.belongs += s"${KT}Within (This.$nm, Buffer)"
      case _ =>
        accessor(o, nm, stored, pre, None, s"This.$nm", comment = describe(List(s"Instance ${q(k)}, ${whatIs(dt)}"), p.doc, after))
    }
    o.kept += nm
  }

  /** Position in the seq of the field that is being generated; larger than any for an instance. */
  private var curSeqIdx: Int = Int.MaxValue

  // ------------------------------------------------------------ output helpers

  private def ind(lines: Seq[String], n: Int = 1): List[String] =
    lines.toList.map(l => if (l.isEmpty) l else ("   " * n) + l)

  // ------------------------------------------------------------ documentation

  /**
    * Nesting depth of the package that is generated: 0 for the library-level one. The declarations of its visible
    * part are indented by three blanks more than the package itself, which decides how long a line of a comment may
    * be: gnatformat does the indenting afterwards, and the style checks of the generated code ask for 120 columns.
    */
  private var level = 0

  private def columns(indent: Int): Int = 120 - indent - 4

  private def memberColumns: Int = columns(3 * (level + 1))

  /** Control characters and line separators, which would end a comment or confuse a reader, become blanks. */
  private def sanitize(s: String): String =
    s.map { c =>
      val t = Character.getType(c)
      if (Character.isISOControl(c) || t == Character.LINE_SEPARATOR || t == Character.PARAGRAPH_SEPARATOR ||
          (c >= '\u202a' && c <= '\u202e') || (c >= '\u2066' && c <= '\u2069')) ' ' else c
    }

  /**
    * The width of a text in the source. A character beyond ASCII counts as twice its bytes in UTF-8: gnatformat reads a
    * source as Latin-1 and writes every byte of it as a character of UTF-8, so the line must be short enough then too.
    */
  private def bytesOf(s: String): Int =
    s.codePoints.toArray.map(cp => if (cp < 128) 1 else 2 * new String(Character.toChars(cp)).getBytes("UTF-8").length).sum

  /** A word that is longer than a line is cut into pieces that fit. */
  private def pieces(w: String, width: Int): List[String] =
    if (bytesOf(w) <= width) List(w)
    else {
      var i = 0
      var n = 0
      def step: Int = Character.charCount(w.codePointAt(i))
      while (i < w.length && n + bytesOf(w.substring(i, i + step)) <= width) {
        n += bytesOf(w.substring(i, i + step))
        i += step
      }
      if (i == 0) List(w) else w.substring(0, i) :: pieces(w.substring(i), width)
    }

  /** The lines of a text, each at most `width` bytes long. */
  private def wrapText(text: String, width: Int): List[String] = {
    val words = sanitize(text).split("\\s+").toList.filter(_.nonEmpty)
    // A word that starts with `@` stays with the word before it, so that no line starts with a tag of GNATdoc
    val tokens = ListBuffer[String]()
    words.foreach { w =>
      if (w.startsWith("@") && tokens.nonEmpty) tokens(tokens.size - 1) = tokens.last + " " + w else tokens += w
    }
    val lines = ListBuffer[String]()
    var cur = ""
    tokens.toList.flatMap { t =>
      if (!t.contains(' ')) pieces(t, width)
      else if (bytesOf(t) <= width) List(t)
      else t.split(" ").toList.flatMap(pieces(_, width))
    }.foreach { w =>
      if (cur.isEmpty) cur = w
      else if (bytesOf(cur) + 1 + bytesOf(w) > width) { lines += cur; cur = w }
      else cur = cur + " " + w
    }
    if (cur.nonEmpty) lines += cur
    lines.toList
  }

  /** A paragraph of a comment, or the blank line between two */
  private type Item = Option[String]
  private def P(text: String): Item = Some(text)
  private val Gap: Item = None

  private def render(items: List[Item], indent: Int = -1): List[String] = {
    val width = columns(if (indent < 0) 3 * (level + 1) else indent)
    items.flatMap {
      case Some(t) => wrapText(t, width).map(l => s"--  $l")
      case None => List("--")
    }
  }

  /** A comment of one paragraph */
  private def wrapComment(text: String): List[String] = render(List(P(text)))

  private def q(name: String): String = "`" + name + "`"

  private def endSentence(s: String): String = {
    val t = s.trim
    if (t.isEmpty || t.endsWith(".") || t.endsWith("!") || t.endsWith("?") || t.endsWith(":")) t else t + "."
  }

  /** One phrase has no full stop, several sentences have one each. */
  private def sentences(parts: List[String]): String = parts.filter(_.trim.nonEmpty) match {
    case List(one) => one.trim
    case many => many.map(endSentence).mkString(" ")
  }

  /** The text of a `doc` in paragraphs, as it is written: a blank line ends a paragraph, a list item begins one. */
  private def docItems(doc: DocSpec): List[Item] = {
    val out = ListBuffer[Item]()
    val cur = new StringBuilder
    def flush(): Unit = if (cur.nonEmpty) { out += Some(cur.toString); cur.clear() }
    val listItem = "^([-*+]|[0-9]+[.)])\\s.*".r
    doc.summary.toList.flatMap(_.split("\r\n|\r|\n", -1)).foreach { raw =>
      val line = sanitize(raw).trim
      if (line.isEmpty) { flush(); if (out.nonEmpty && out.last.isDefined) out += Gap }
      else if (listItem.pattern.matcher(line).matches) { flush(); cur ++= line }
      else { if (cur.nonEmpty) cur += ' '; cur ++= line }
    }
    flush()
    while (out.nonEmpty && out.last.isEmpty) out.remove(out.size - 1)
    out.toList
  }

  private def refText(r: RefSpec): String = r match {
    case TextRef(t) => t
    case UrlRef(u, t) => if (t == "Source") u else s"$u $t"
  }

  private def refItems(doc: DocSpec): List[Item] = doc.ref.map(r => P("See " + refText(r)))

  /**
    * The comment of a declaration: `head` as phrases or sentences, then the first paragraph of the description,
    * then `after`; the other paragraphs of the description, and its references, follow.
    */
  private def describe(head: List[String], doc: DocSpec, after: List[String] = Nil): List[String] = {
    val items = docItems(doc)
    val refs = refItems(doc)
    val (first, rest) = items match {
      case Some(p) :: tl => (List(p), tl)
      case _ => (Nil, Nil)
    }
    val parts = head ++ first ++ after
    val main: List[Item] =
      if (rest.isEmpty) {
        val t = sentences(parts)
        List(P(if (refs.nonEmpty && parts.size == 1) endSentence(t) else t))
      } else List(P(sentences(head ++ first))) ++ rest ++ (if (after.isEmpty) Nil else List(Gap, P(sentences(after))))
    render(main ++ refs)
  }

  /** The description of an enumeration value, a parameter, ... as one line of text, for a tag of GNATdoc */
  private def oneLine(doc: DocSpec): List[String] = (docItems(doc).flatten ++ refItems(doc).flatten).toList

  /** `@param Name text` and the like; the text goes on in the lines that follow */
  private def tag(kind: String, name: String, text: String): List[String] =
    render(List(P(s"@$kind $name $text")))

  private def docLines(doc: DocSpec): List[String] = describe(Nil, doc)

  private class Scope {
    val decls = ListBuffer[String]()
    private val counts = mutable.Map[String, Int]()
    var needsInit = false
    var passesThis = false
    var bit = false
    def fresh(b: String): String = {
      val n = counts.getOrElse(b, 0) + 1
      counts(b) = n
      if (n == 1) b else s"${b}_$n"
    }
  }

  /** Context of the statements of a read */
  private case class RC(s: String, order: String, scope: Scope, path: List[String], w: Boolean = false)

  private class Out {
    val pub = ListBuffer[String]()
    val privTypes = ListBuffer[String]()
    /** The constants of the package: the bytes of value instances that are known when the code is generated */
    val privConsts = ListBuffer[String]()
    val comps = ListBuffer[String]()
    val privFuncs = ListBuffer[String]()
    val valid = ListBuffer[String]()
    val belongs = ListBuffer[String]()
    val parse = ListBuffer[String]()
    val bodyConsts = ListBuffer[String]()
    val bodyBefore = ListBuffer[String]()
    /** The subprograms that evaluate expressions with floats for `Parse` and `Write`, and the names they were given */
    val steps = ListBuffer[String]()
    val stepNames = mutable.Map[String, String]()
    val stepCounts = mutable.Map[String, Int]()
    val bodyAfter = ListBuffer[String]()
    val write = ListBuffer[String]()
    /** The statements of `Write_Instances` of a type whose instances are written after the `seq` of the stream, and its variables */
    val writeInst = ListBuffer[String]()
    val wscope2 = new Scope
    /** The statements of `Write_Root_Instances`, which writes the instances that read `_root._io`, and its variables */
    val writeRoot = ListBuffer[String]()
    val wscope3 = new Scope
    /** Where `Write` is put together in the package `Deferred`: the place in `write` before which the statements go, and the statements */
    val cuts = ListBuffer[(Int, List[String])]()
    /** Fields cut from bytes with a `size` whose type is written in `Deferred`: the name of the field and the statements that open its writer */
    val windows = ListBuffer[(String, List[String])]()
    val wscope = new Scope
    /** Fields that `Parse` goes over once but does not keep, and parse instances and processed fields that it does not look at */
    val rereads = ListBuffer[String]()
    val unread = ListBuffer[String]()
    /** Parse instances that `Parse` reads once and keeps */
    val kept = ListBuffer[String]()
    /** `Depth` is a public function of the type: the operations of the package `Deferred` need it */
    var depthExported = false
    /** The declarations and the bodies of the setters of the type, and the terms of `Check` beyond `Valid` */
    val setters = ListBuffer[String]()
    val setBodies = ListBuffer[String]()
    val checkTerms = ListBuffer[String]()
  }

  /** The translation of an expression of a statement; one with a float is evaluated by a subprogram of its own */
  private def T(e: Ast.expr, rc: RC, role: String = "", unique: Boolean = false): ATr = floatStep(e, Tplain(e, rc), rc, role, unique)

  /** The translation of an expression, as it is written where it is used */
  private def Tplain(e: Ast.expr, rc: RC): ATr = {
    tr.buffer = Some("Buffer")
    tr.io = Some(rc.s)
    tr.thisName = "This"
    tr.iterator = None
    tr.knownValid = Set()
    guard(rc.path)(tr.translate(e))
  }

  // ------------------------------------------------ float expressions in procedures

  /** The `Out` of the class that is being generated; None outside of it */
  private var stepOut: Out = null

  /** Names that the generated procedures declare and that a subprogram of the package cannot see */
  private val StepLocals: Set[String] = ParamReserved ++ Set("buffer", "s", "w", "l", "target", "number", "before", "order", "depth")

  /** How a subprogram that evaluates an expression gets what the expression uses */
  private case class StepCtx(params: List[(String, String)], args: List[String], sub: String => String, pre: List[String] = Nil)

  private def exprMentionsIterator(e: Ast.expr): Boolean = e match {
    case Ast.expr.Name(Ast.identifier(Identifier.ITERATOR)) => true
    case _ => exprKids(e).exists(exprMentionsIterator)
  }

  private def exprHasFloat(e: Ast.expr): Boolean = tr.isFloatNode(e) || exprKids(e).exists(exprHasFloat)

  /** The names in `text` that are not part of a longer name and not numbers */
  private def leadingNames(text: String): Set[String] =
    "(?<![\\w.'#])[A-Za-z_][A-Za-z0-9_]*".r.findAllIn(text.replaceAll("(?<![A-Za-z0-9_])\\d[0-9A-Za-z_#.]*", " ")).toSet

  /**
    * What a subprogram that evaluates the expression `e`, whose translation is in `text`, takes as parameters: the
    * record `This`, and where the expression uses `_` or `_index` of a loop, the value (`Item`) and the number
    * (`Index`). None if it uses anything else of the procedure (the buffer, the stream, a variable), or has no float.
    */
  private def stepCtx(e: Ast.expr, text: String, rc: RC, usesBuffer: Boolean): Option[StepCtx] = {
    val itFloat = tr.iterator.exists(_._1.isInstanceOf[FloatMultiType]) && exprMentionsIterator(e)
    if (stepOut == null || usesBuffer || !(exprHasFloat(e) || itFloat)) return None
    val it = tr.iterator.filter(_._2.matches("[A-Za-z_]\\w*"))
    val ix = tr.indexCode
    def sub(x: String): String = {
      var r = x
      it.foreach { case (_, code) => r = r.replaceAll("(?<![\\w.'])" + java.util.regex.Pattern.quote(code) + "\\b", "Item") }
      // as a whole expression only: `This.I - 1` of a field `i` is not the index `I - 1` of the loop
      ix.foreach(c => if (c != "Index") r = r.replaceAll("(?<![\\w.'])" + java.util.regex.Pattern.quote(c) + "(?![\\w.])", "Index"))
      r
    }
    val sx = sub(text)
    val names = leadingNames(sx)
    val own = Set("this", "item", "index")
    val locals = StepLocals ++ Set(rc.s.toLowerCase) ++ rc.scope.decls.toList.map(_.takeWhile(c => c != ' ' && c != ':').toLowerCase)
    if (names.exists(n => !own(n.toLowerCase) && locals(n.toLowerCase))) return None
    val params = ListBuffer[(String, String)]()
    val args = ListBuffer[String]()
    if (names.contains("This")) { params += (("This", "T")); args += "This" }
    if (names.contains("Item")) {
      val ty = try storedType(it.get._1, rc.path)._1 catch { case _: Throwable => return None }
      params += (("Item", ty)); args += it.get._2
    }
    if (names.contains("Index")) { params += (("Index", KT + "Length")); args += ix.get }
    // the element of a repetition of a type is valid where the loop uses it, and the accessors of the type need it
    val pre =
      if (names.contains("Item") && tr.knownValid.contains(it.get._2) && it.get._1.isInstanceOf[UserType]) {
        val ty = params.find(_._1 == "Item").get._2
        List((if (ty == "T") "" else ty.stripSuffix("T")) + "Valid (Item)")
      } else Nil
    if (params.isEmpty) None else Some(StepCtx(params.toList, args.toList, sub, pre))
  }

  /**
    * Declares the subprogram that evaluates a float expression for a procedure, once for equal ones, and returns the
    * expression that stands for its value. `value` is the expression, `defined` the condition under which it is
    * defined, if there is one, and `dflt` the value where it is not. The prover sees only the declaration of the
    * subprogram, which says nothing, so the float operations stay out of the context of the procedure.
    *
    * Without a condition the subprogram is a function `Eval_X`. With one it is a procedure that computes both at once,
    * `Eval_X (This, Eval_Defined, Eval_Holds)` (or `Eval_Value` for an integer): the guard that the translation
    * returns is the variable `Eval_Defined`, its code is the other variable, and the call is marked in the guard to be
    * written before the statement that uses them (see `expandStepCalls`). Two functions, one for the condition and one
    * for the value, would evaluate the condition twice.
    */
  private def makeStep(role: String, rc: RC, ret: String, vt: VT, defined: Option[String], value: String, dflt: String, ctx: StepCtx, unique: Boolean = false): ATr = {
    val o = stepOut
    val params = ctx.params.map { case (n, t) => s"$n : $t" }.mkString("; ")
    val contract = "Global => null" + (if (ctx.pre.isEmpty) "" else ctx.pre.mkString(", Pre => ", " and then ", ""))
    val key = List(ret, params, defined.getOrElse(""), value, dflt, contract).mkString("|")
    val name = o.stepNames.getOrElseUpdate(key, {
      val member = rc.path.takeRight(2) match {
        case List("seq", i) if i.nonEmpty && i.forall(_.isDigit) && i.toInt < provider.nowClass.seq.size => base(idRaw(provider.nowClass.seq(i.toInt).id))
        case List("instances", n) => base(n)
        case _ => "Step"
      }
      val b = "Eval_" + member + (if (role.isEmpty) "" else "_" + role)
      val n = o.stepCounts.getOrElse(b, 0) + 1
      o.stepCounts(b) = n
      val nm = if (n == 1) b else s"${b}_$n"
      val what = role match {
        case "If" => "the condition (`if`)"
        case "Size" => "the size"
        case "Count" => "the number of repetitions (`repeat-expr`)"
        case "Until" => "the end of the repetition (`repeat-until`)"
        case "Valid" => "the check of `valid`"
        case "Min" => "the check of the lower limit of `valid`"
        case "Max" => "the check of the upper limit of `valid`"
        case "Pos" => "the position (`pos`)"
        case "On" => "the expression of `switch-on`"
        case "Order" => "the byte order"
        case "Arg" => "an argument"
        case _ => "an expression"
      }
      o.steps += s"--  The result of $what of ${q(member)}, which computes with floats."
      o.steps += "--  It is a subprogram of its own so that the proof of Parse does not see the float operations."
      defined match {
        case None =>
          o.steps ++= List(s"function $nm ($params) return $ret with $contract;", "",
            s"function $nm ($params) return $ret is", "begin", s"   return $value;", s"end $nm;", "")
        case Some(d) =>
          val ps = s"$params; Eval_Defined : out Boolean; Eval_Result : out $ret"
          o.steps ++= List(s"procedure $nm ($ps) with $contract;", "",
            s"procedure $nm ($ps) is", "begin", s"   Eval_Defined := $d;", "   if Eval_Defined then", s"      Eval_Result := $value;",
            "   else", s"      Eval_Result := $dflt;", "   end if;", s"end $nm;", "")
      }
      nm
    })
    val args = ctx.args.mkString(", ")
    // the subprogram takes the whole record, which has to be set by then
    if (ctx.params.exists(_._1 == "This")) rc.scope.passesThis = true
    defined match {
      case None => ATr(s"$name ($args)", 0, Nil, vt)
      case Some(_) =>
        // The variables are shared by the steps of a procedure, which is what the prover takes best (twelve steps with a
        // variable each did not prove, with three shared did), unless the results of several steps are used together
        val dv = if (unique) name + "_Defined" else "Eval_Defined"
        val rv = if (unique) name + "_Result" else if (ret == "Boolean") "Eval_Holds" else "Eval_Value"
        List(s"$dv : Boolean;", s"$rv : $ret;").foreach(d => if (!rc.scope.decls.contains(d)) rc.scope.decls += d)
        ATr(rv, 0, List(s"$StepOpen$name ($args, $dv, $rv);$StepClose$dv"), vt)
    }
  }

  private val StepOpen = "\u0001"
  private val StepClose = "\u0002"

  /** Writes each call of a procedure that evaluates a float expression, which is marked in a condition, before the line */
  private def expandStepCalls(lines: List[String]): List[String] =
    lines.flatMap(_.split("\n", -1).toList).flatMap { l =>
      if (!l.contains(StepOpen)) List(l)
      else {
        val indent = l.takeWhile(_ == ' ')
        val calls = s"$StepOpen(.*?)$StepClose".r.findAllMatchIn(l).map(m => indent + m.group(1)).toList
        calls ++ List(s"$StepOpen.*?$StepClose".r.replaceAllIn(l, ""))
      }
    }

  private def floatStep(e: Ast.expr, t: ATr, rc: RC, role: String, unique: Boolean): ATr = {
    if (!(t.vt == VInt || t.vt == VBool) || t.isLiteral) return t
    stepCtx(e, (t.code :: t.guards).mkString("\n"), rc, t.usesBuffer) match {
      case None => t
      case Some(ctx) =>
        val gs = t.guards.map(ctx.sub)
        val (ret, dflt) = if (t.vt == VInt) (KT + "S64", "0") else ("Boolean", "False")
        makeStep(role, rc, ret, t.vt, if (gs.isEmpty) None else Some(conjoin(gs)), ctx.sub(t.code), dflt, ctx, unique)
    }
  }

  private def conjoin(gs: List[String]): String = gs.mkString(" and then ")

  private def failStmt(rc: RC, reason: String): String =
    if (rc.w) s"${KW}Fail (W, $KT$reason);" else s"${KS}Fail (${rc.s}, $KT$reason);"

  /** Statements that run only where all guards hold; otherwise the stream fails. */
  private def guarded(gs: List[String], thenStmts: List[String], rc: RC, elseStmts: List[String] = Nil, init: Boolean = true): List[String] =
    if (gs.isEmpty) thenStmts
    else {
      if (init) rc.scope.needsInit = true
      List(s"if ${conjoin(gs)} then") ++ ind(thenStmts) ++ List("else") ++
        ind(failStmt(rc, "Arithmetic_Error") :: elseStmts) ++ List("end if;")
    }

  private def sizeCode(t: ATr): String =
    if (t.isLiteral && t.lo >= 0 && t.hi < (BigInt(1) << 31)) t.code else s"${KT}To_Size (${t.code})"

  /**
    * Whether a parse instance of this type can read nothing: a size that is not a positive literal, or a type whose
    * fields can all be absent. Where it certainly reads something, a position beyond the data fails at the `Seek` or
    * at the read, the same way; where it may not, the other targets do not look at the position (`seek` is not
    * checked there, only a read from it fails), and `Seek_Or_End` does the same.
    */
  private def mayReadNothing(dt: DataType): Boolean = dt match {
    case BytesLimitType(Ast.expr.IntNum(n), _, _, _, _) => n <= 0
    case StrFromBytesType(bt, _, _) => mayReadNothing(bt)
    case ut: UserTypeFromBytes => mayReadNothing(ut.bytes)
    case _ => mayBeEmpty(dt)
  }

  /**
    * Something that is evaluated after the seek of the parse instance asks `_io.pos` of its stream: an expression of
    * the instance other than `pos`, or one of a type that is read in that stream. `Seek_Or_End` leaves the stream at
    * its end where the other targets leave it at the position that was asked for, so such an expression would get
    * another number there.
    */
  private def posObserved(p: ParseInstanceSpec): Boolean = {
    def asks(es: List[Ast.expr]): Boolean = es.flatMap(ioAttrsOf).contains("pos")
    def inStream(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserTypeInstream => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(inStream)
      case _ => Nil
    }
    val seen = mutable.Set[String]()
    def inClass(c: ClassSpec): Boolean =
      seen.add(c.nameAsStr) && (asks(c.seq.toList.flatMap(attrExprs) ++ c.instances.values.toList.flatMap {
        case q: ParseInstanceSpec => attrExprs(q)
        case v: ValueInstanceSpec => v.value :: v.ifExpr.toList
      }) || (c.seq.toList.map(_.dataType) ++ c.instances.values.toList.collect { case q: ParseInstanceSpec => q.dataType })
        .flatMap(inStream).exists(inClass))
    asks(attrExprs(p).filterNot(e => p.pos.exists(_ eq e) || p.cond.ifExpr.exists(_ eq e))) || inStream(p.dataType).exists(inClass)
  }

  /**
    * The statement that puts the stream where `pos` of the parse instance `p`, read as the type `dt`, says. Where
    * the position can be seen afterwards (`posObserved`) the instance keeps `Seek`, which fails beyond the end.
    */
  private def seekPos(stream: String, posT: ATr, p: ParseInstanceSpec, dt: DataType, repeated: Boolean = false): String =
    if ((repeated || mayReadNothing(dt)) && !posObserved(p)) s"${KS}Seek_Or_End ($stream, ${posT.code});"
    else s"${KS}Seek ($stream, ${sizeCode(posT)});"

  private def countCode(t: ATr): String =
    if (t.isLiteral && t.lo >= 0 && t.hi < (BigInt(1) << 31)) t.code
    else if (t.isLiteral) "0"
    else s"${KT}To_Count (${t.code})"

  // ----------------------------------------------------------------- types

  private def intAda(dt: DataType): String = dt match {
    case EnumType(_, _, b) => intAda(b)
    case _: BooleanType => "Boolean"
    case _ =>
      AdaTranslator.intInfo(dt).map(i => KT + i._1).getOrElse(throw new AdaUnsupported(s"type $dt"))
  }

  private def plainInt(dt: DataType): String = intAda(dt).stripPrefix(KT)

  /** The width of a bit field, or of the bit field that an enumeration is over, below 64 bits */
  private def narrowBits(dt: DataType): Option[Int] = dt match {
    case BitsType(w, _) if w < 64 => Some(w)
    case EnumType(_, _, BitsType(w, _)) if w < 64 => Some(w)
    case _ => None
  }

  /**
    * The type of an element of a repetition of bit fields. The value of a bit field is below 2**w, and a subtype of
    * its own tells the proof, wherever the element goes: into a kept component, an expression, `Next`.
    */
  private def bitsElementType(bs: String, dt: DataType): String =
    if (narrowBits(dt).isDefined) s"${bs}_Element" else intAda(dt)

  /**
    * The value of a bit field is below 2**w, and `Valid` says so of each component that holds one: a caller that has
    * `Valid` then knows the guards of the value instances that use such a field (`Has_X`), wherever the value came
    * from.
    */
  private def stateBits(o: Out, dt: DataType, nm: String): Unit =
    narrowBits(dt).foreach { w => opTypes += "U64"; o.valid += s"This.$nm <= ${(BigInt(1) << w) - 1}" }

  private def floatBits(w: IntWidth): String = if (w.width == 4) KT + "U32" else KT + "U64"

  private def defaultOf(adaType: String): String = if (adaType == "Boolean") "False" else "0"

  private def userPkg(ut: UserType): String = packageOf(ut.classSpec.get)

  /** Prefix for a name of the package of `cs`: none inside the package itself */
  private def qualOf(cs: ClassSpec): String = if (cs eq provider.nowClass) "" else packageOf(cs) + "."

  /** Ada type of the stored value of a non-repeated, non-switch type */
  private def storedType(dt: DataType, path: List[String]): (String, Option[String]) = dt match {
    case _: IntType | _: EnumType | _: BooleanType =>
      val t = guard(path)(intAda(dt))
      (t, Some(defaultOf(t)))
    case FloatMultiType(w, _) =>
      val t = floatBits(w)
      (t, Some("0"))
    case _: BytesType | _: StrType => (KT + "Slice", None)
    case ut: UserType => (userPkg(ut) + ".T", None)
    case other => fail(path, s"type $other")
  }

  // ------------------------------------------------------------- the reading

  private def orderOf(rc: RC, dt: DataType): String = {
    if (rc.order.isEmpty) throw new AdaUnsupported(s"byte order of $dt is not known")
    rc.order
  }

  private def readInt(dt: DataType, target: String, rc: RC): List[String] = dt match {
    case Int1Type(sg) =>
      List(s"${KS}Read_${if (sg) "S1" else "U1"} (Buffer, ${rc.s}, $target);")
    case IntMultiType(sg, w, e) =>
      val nm = s"Read_${if (sg) "S" else "U"}${w.width}"
      e match {
        case Some(fe) => List(s"$KS$nm${fe.toSuffix} (Buffer, ${rc.s}, $target);")
        case None => List(s"$KS$nm (Buffer, ${rc.s}, ${orderOf(rc, dt)}, $target);")
      }
    case FloatMultiType(w, e) =>
      val nm = s"Read_U${w.width}"
      e match {
        case Some(fe) => List(s"$KS$nm${fe.toSuffix} (Buffer, ${rc.s}, $target);")
        case None => List(s"$KS$nm (Buffer, ${rc.s}, ${orderOf(rc, dt)}, $target);")
      }
    case BitsType1(be) =>
      rc.scope.bit = true
      opTypes += "U64"
      List(s"${KS}Read_Bits_Int_${if (be == BigBitEndian) "Be" else "Le"} (Buffer, ${rc.s}, 1, Bit);", s"$target := Bit /= 0;")
    case BitsType(w, be) =>
      if (w > 64) throw new AdaUnsupported(s"bit field of $w bits")
      List(s"${KS}Read_Bits_Int_${if (be == BigBitEndian) "Be" else "Le"} (Buffer, ${rc.s}, $w, $target);")
    case EnumType(_, _, b) => readInt(b, target, rc)
    case other => throw new AdaUnsupported(s"type $other")
  }

  /**
    * The bytes of a field of a user type are cut at a terminator or padding: the cut can hold bytes that the type does
    * not read, and `Write` needs them to give a value that parses to the same value
    */
  private def cutKept(bt: BytesType): Boolean = bt match {
    case BytesLimitType(_, None, false, None, None) | BytesEosType(None, false, None, None) => false
    case _ => true
  }

  private def bytesLiteral(bs: Seq[Int]): String =
    if (bs.size == 1) f"(1 => 16#${bs.head}%02X#)" else bs.map(b => f"16#$b%02X#").mkString("(", ", ", ")")

  private def unsignedByte(b: Byte): Int = b & 0xff

  private def postBytes(
    target: String,
    term: Option[Seq[Byte]],
    include: Boolean,
    pad: Option[Int]
  ): List[String] = {
    // the padding is not stripped if it is the terminator: the terminator is applied to the whole
    val strip = pad.filter(p => term.forall(t => p != unsignedByte(t.last))).toList.map(p => s"$target := ${KB}Strip_Right (Buffer, $target, $p);")
    val terminate = term.toList.map { t =>
      if (t.size == 1)
        s"$target := ${KB}Terminate_At (Buffer, $target, ${unsignedByte(t.head)}, ${if (include) "True" else "False"});"
      else
        s"$target := ${KB}Terminate_At_Multi (Buffer, $target, ${bytesLiteral(t.map(unsignedByte))}, ${if (include) "True" else "False"});"
    }
    strip ++ terminate
  }

  private def readBytes(bt: BytesType, target: String, rc: RC, defaultTarget: Boolean): List[String] = {
    bt match {
      case BytesLimitType(size, term, include, pad, _) =>
        val t = T(size, rc, "Size")
        val read = s"${KS}Read_Bytes (${rc.s}, ${sizeCode(t)}, $target);" :: postBytes(target, term, include, pad)
        guarded(t.guards, read, rc, if (defaultTarget) List(s"$target := (First => 1, Last => 0);") else Nil)
      case BytesEosType(term, include, pad, _) =>
        s"${KS}Read_Bytes_Full (${rc.s}, $target);" :: postBytes(target, term, include, pad)
      case BytesTerminatedType(term, include, consume, eos, _) =>
        val args = s"Include => ${b(include)}, Consume => ${b(consume)}, EOS_Error => ${b(eos)}, Data => $target"
        if (term.size == 1)
          List(s"${KS}Read_Bytes_Term (Buffer, ${rc.s}, Term => ${unsignedByte(term.head)}, $args);")
        else
          List(s"${KS}Read_Bytes_Term_Multi (Buffer, ${rc.s}, Term => ${bytesLiteral(term.map(unsignedByte))}, $args);")
      case other => throw new AdaUnsupported(s"bytes $other")
    }
  }

  private def b(x: Boolean): String = if (x) "True" else "False"

  private def withPath(path: List[String])(f: => List[String]): List[String] = guard(path)(f)

  /** Statements that read a value of any type into `target`. */
  private def readValue(dt: DataType, target: String, rc: RC, defaultTarget: Boolean = false): List[String] =
    withPath(rc.path) {
      dt match {
        case _: IntType | _: EnumType | _: FloatType | _: BooleanType => readInt(dt, target, rc)
        case bt: BytesType => readBytes(bt, target, rc, defaultTarget)
        case StrFromBytesType(bt, _, _) if bt.process.isDefined => throw new AdaUnsupported("`process` on a string")
        case StrFromBytesType(bt, enc, _) =>
          val read = readBytes(bt, target, rc, defaultTarget)
          val e = encodingName(enc, rc.path)
          if (e == "Kaitai.Strings.Single_Byte") read
          else
            read ++ List(
              s"if not ${KStr}Is_Valid (Buffer, $target, $e) then",
              "   " + failStmt(rc, "Illegal_Sequence"),
              "end if;"
            )
        case ut: UserTypeInstream => userCall(ut, target, rc)
        case ut: UserTypeFromBytes => userCallSub(ut, target, rc)
        case other => throw new AdaUnsupported(s"type $other")
      }
    }

  // arguments of a call of the parser of another type

  private def paramAda(p: ParamDefSpec): String = p.dataType match {
    case _: IntType | _: EnumType | _: BooleanType => intAda(p.dataType)
    case other => throw new AdaUnsupported(s"parameter `${p.id.humanReadable}` of type $other")
  }

  private def convertArg(t: ATr, ada: String, p: ParamDefSpec): (String, List[String]) = {
    val plainT = ada.stripPrefix(KT)
    if (ada == "Boolean") {
      if (t.vt != VBool) throw new AdaUnsupported(s"argument for `${p.id.humanReadable}` is not a boolean")
      (t.code, Nil)
    } else {
      t.vt match {
        case VInt | VEnum(_) =>
        case _ => throw new AdaUnsupported(s"argument for `${p.id.humanReadable}` is not an integer")
      }
      val (_, plo, phi) = AdaTranslator.intInfo(p.dataType match {
        case EnumType(_, _, bb) => bb
        case o => o
      }).get
      if (t.native.exists(_._2 == plainT)) (t.native.get._1, Nil)
      else if (plainT == "S64") (t.code, Nil)
      else if (t.isLiteral && t.lo >= plo && t.hi <= phi) (t.code, Nil)
      else if (t.lo >= plo && t.hi <= phi) (s"$ada (${t.code})", Nil)
      else (s"$ada (${t.code})", List(s"${t.atom} in $plo .. $phi"))
    }
  }

  /** Byte order that a caller passes on to a type */
  private def orderArg(callee: ClassSpec, rc: RC): (List[String], Option[String]) = callee.meta.endian match {
    case Some(ce: CalcEndian) if containsParent(ce.on) =>
      val v = rc.scope.fresh("Order")
      rc.scope.decls += s"$v : ${KT}Byte_Order;"
      val ce2 = CalcEndian(rewriteParent(ce.on), ce.cases)
      (calcOrder(ce2, v, rc), Some(v))
    case Some(InheritedEndian) =>
      provider.nowClass.meta.endian match {
        case Some(LittleEndian) => (Nil, Some(KT + "Little_Endian"))
        case Some(BigEndian) => (Nil, Some(KT + "Big_Endian"))
        case Some(_) => (Nil, Some(rc.order))
        case None => (List(failStmt(rc, "Undecided_Endianness")), Some(KT + "Little_Endian"))
      }
    case _ => (Nil, None)
  }

  /** Statements that compute the byte order of a calculated endianness into `target`. */
  private def calcOrder(ce: CalcEndian, target: String, rc: RC): List[String] = {
    def lit(e: FixedEndian) = if (e == LittleEndian) KT + "Little_Endian" else KT + "Big_Endian"
    val elseCase = ce.cases.collectFirst { case (k, v) if k == SwitchType.ELSE_CONST => v }
    val labeled = ce.cases.toList.filter(_._1 != SwitchType.ELSE_CONST)
    val conds = labeled.map { case (k, v) => (T(Ast.expr.Compare(ce.on, Ast.cmpop.Eq, k), rc, "Order", unique = true), v) }
    val gs = conds.flatMap(_._1.guards).distinct
    val chain = ListBuffer[String]()
    conds.zipWithIndex.foreach { case ((c, v), i) =>
      chain += s"${if (i == 0) "if" else "elsif"} ${c.code} then"
      chain += s"   $target := ${lit(v)};"
    }
    val elseStmts = elseCase match {
      case Some(e) => List(s"$target := ${lit(e)};")
      case None => List(failStmt(rc, "Undecided_Endianness"), s"$target := ${KT}Little_Endian;")
    }
    val body =
      if (conds.isEmpty) elseStmts
      else chain.toList ++ List("else") ++ ind(elseStmts) ++ List("end if;")
    guarded(gs, body, rc, List(s"$target := ${KT}Little_Endian;"))
  }

  /** What kind of value an argument is, for a message */
  private def kindOf(vt: VT): String = vt match {
    case VInt | VU64Lit(_) => "an integer"
    case VFloat => "a float"
    case VBool => "a boolean"
    case VEnum(_) => "an enumeration"
    case VBytes | VBytesLit(_) => "bytes"
    case VStr(_) | VStrLit(_) => "a string"
    case VUser(_) => "a value of a type"
    case VArray => "an array"
    case VStream | VRootStream => "a stream"
  }

  /**
    * The arguments that a call of the parser of an opaque type gets: the arguments of the description and nothing else,
    * an integer as a `Kaitai.Types.S64` and a boolean as a `Boolean` (see "Foreign code" in docs/codegen.md).
    */
  private def opaqueArgs(ut: UserType, rc: RC): (List[String], List[String]) = {
    val pre = ListBuffer[String]()
    val args = ListBuffer[String]()
    ut.args.zipWithIndex.foreach { case (a, i) =>
      val t = T(a, rc, "Arg")
      val ada = t.vt match {
        case VInt => KT + "S64"
        case VBool => "Boolean"
        case other => unsupported(s"argument ${i + 1} of the opaque type `${ut.classSpec.get.nameAsStr}`, which is ${kindOf(other)}; only integers and booleans can be passed")
      }
      if (t.guards.isEmpty) args += t.code
      else {
        val v = rc.scope.fresh("Arg")
        rc.scope.decls += s"$v : $ada;"
        pre ++= guarded(t.guards, List(s"$v := ${t.code};"), rc, List(s"$v := ${defaultOf(ada)};"), init = false)
        args += v
      }
    }
    (pre.toList, args.toList)
  }

  /**
    * Statements that test a range of the argument (the `extra` of `convertArg`). Where the argument is a number of an
    * element, a `Length`, the test is true whatever it is on a target whose `Length` is narrower than the range, and
    * GNAT says so (-gnatwc); the test is the same on every target, so the warning is switched off for it.
    */
  private def quietRange(extra: List[String], stmts: List[String]): List[String] =
    if (extra.isEmpty) stmts
    else {
      val msg = "condition can only be False if invalid values present"
      List(s"""pragma Warnings (Off, "$msg");""") ++ stmts ++ List(s"""pragma Warnings (On, "$msg");""")
    }

  /** Statements before the call, and the arguments of the call (including the byte order). */
  private def callArgs(ut: UserType, rc: RC): (List[String], List[String]) = {
    val callee = ut.classSpec.get
    if (callee.meta.isOpaque) return opaqueArgs(ut, rc)
    if (ut.args.size != callee.params.size)
      throw new AdaUnsupported(s"type ${callee.nameAsStr} takes ${callee.params.size} parameters")
    val pre = ListBuffer[String]()
    val args = ListBuffer[String]()
    val (ostm, oarg) = orderArg(callee, rc)
    pre ++= ostm
    oarg.foreach(args += _)
    ut.args.zip(callee.params).filter(ap => isPrimDt(ap._2.dataType)).foreach { case (a, p) =>
      val t = T(a, rc, "Arg")
      val ada = paramAda(p)
      val (code, extra) = convertArg(t, ada, p)
      val gs = t.guards ++ extra
      if (gs.isEmpty) args += code
      else {
        val v = rc.scope.fresh("Arg")
        rc.scope.decls += s"$v : $ada;"
        pre ++= quietRange(extra, guarded(gs, List(s"$v := $code;"), rc, List(s"$v := ${defaultOf(ada)};"), init = false))
        args += v
      }
    }
    // a parameter that the callee keeps as a whole value gets the value of the caller as it is: a copy
    ut.args.zip(callee.params).foreach { case (a, p) =>
      wholeParams(callee).find(_._1.id == p.id).foreach { case (_, c) =>
        val t = T(a, rc, "Arg")
        t.vt match {
          case VUser(x) if x eq c =>
          case VUser(x) => throw new AdaUnsupported(s"argument for `${p.id.humanReadable}` is a value of ${x.nameAsStr}; the parameter is used as a value of ${c.nameAsStr}")
          case other => throw new AdaUnsupported(s"argument for `${p.id.humanReadable}` is not a value of ${c.nameAsStr}")
        }
        // The callee requires a valid value: one that may not exist (a case that the value is not, a field with `if`) has
        // no value to give, and the other targets do not fail where the callee does not look at it.
        if (t.guards.nonEmpty)
          throw new AdaUnsupported(s"argument for `${p.id.humanReadable}` of type ${callee.nameAsStr} is a value that may not exist (${t.guards.mkString(" and ")}), and the parameter is passed as a whole")
        memberDeps(provider.nowClass, a).foreach { n =>
          val j = provider.nowClass.seq.indexWhere(x => idRaw(x.id) == n)
          if (j >= curSeqIdx)
            throw new AdaUnsupported(s"argument for `${p.id.humanReadable}` of type ${callee.nameAsStr} is the field `$n`, which is parsed after the field that needs it")
        }
        args += t.code
      }
    }
    val caller = provider.nowClass
    refsOf(callee).foreach { r =>
      val dt = refTypes((callee.nameAsStr, r))
      val ada = refParamType(dt, r.source)
      val p = ParamDefSpec(callee.path, NamedIdentifier(r.raw), dt)
      if (containsRoot(r.expr) && (rootOf(callee) ne rootOf(caller)))
        unsupported(s"type ${callee.nameAsStr} of another description uses `_root`")
      val expr = liftExpr(caller, ut, callee, r.expr)
      memberDeps(caller, expr).foreach { n =>
        val j = caller.seq.indexWhere(a => idRaw(a.id) == n)
        if (j >= curSeqIdx)
          unsupported(s"`${r.source}` of type ${callee.nameAsStr} is the field `$n`, which is parsed after the field that needs it")
      }
      val t: ATr = T(expr, rc, "Arg")
      val (code, extra) = convertArg(t, ada, p)
      val gs = t.guards ++ extra
      if (gs.isEmpty) args += code
      else {
        val v = rc.scope.fresh("Arg")
        rc.scope.decls += s"$v : $ada;"
        pre ++= quietRange(extra, guarded(gs, List(s"$v := $code;"), rc, List(s"$v := ${defaultOf(ada)};"), init = false))
        args += v
      }
    }
    if (isRecursive(callee))
      args += (
        if (sameCycle(caller, callee)) (if (heldCall) "Depth" else s"$depthRef - 1")
        else if (classFile(callee) == classFile(caller)) "Max_Depth"
        else base(classFile(callee)) + ".Max_Depth"
      )
    (pre.toList, args.toList)
  }

  /** The call is of a field that the record holds, in `Parse` itself: the callee is passed the `Depth` that `Parse` has */
  private var heldCall = false

  /** The component that gets the window of the substream that `userCallSub` opens, for a field that instances name in their `io` */
  private var windowTarget: Option[String] = None

  /** The component that gets the bytes that `userCallSub` cuts out for a field, if `Write` needs them */
  private var cutTarget: Option[String] = None

  /** Where the depth is: `This.Depth`, in `Parse` itself `Depth` is the same */
  private var depthRef = "This.Depth"

  /**
    * The call of the parser of the type from a type that parses it again, or from one in the same group of types that
    * parse each other: it asks for levels that are left. A field that the record holds does not cost a level, since
    * the type declared before it is the one that is held.
    */
  private def selfGuard(ut: UserType, call: List[String], target: String, rc: RC): List[String] =
    if (!isRecursive(ut.classSpec.get) || heldCall || !sameCycle(provider.nowClass, ut.classSpec.get)) call
    else if (ut.classSpec.get eq provider.nowClass)
      List(s"if $depthRef > 0 then") ++ ind(call) ++ List("else") ++
        ind(List(failStmt(rc, "Limit_Exceeded"), s"$target := (others => <>);")) ++ List("end if;")
    else {
      // the type of the target is another one: its full view is not visible here
      val none = rc.scope.fresh("None")
      rc.scope.decls += s"$none : ${userPkg(ut)}.T;"
      List(s"if $depthRef > 0 then") ++ ind(call) ++ List("else") ++
        ind(List(failStmt(rc, "Limit_Exceeded"), s"$target := $none;")) ++ List("end if;")
    }

  /** The component that gets the span of the input that an opaque type was parsed from, if `Write` needs it */
  private var spanTarget: Option[String] = None

  /** The statements that keep a copy of the stream before a call that parses an opaque type, and the span after it */
  private def keepSpan(stream: String, rc: RC): (List[String], List[String]) = {
    val sp = spanTarget
    spanTarget = None
    sp match {
      case None => (Nil, Nil)
      case Some(t) =>
        val start = rc.scope.fresh("Start")
        rc.scope.decls += s"$start : ${KS}Stream;"
        (List(s"$start := $stream;"), List(s"$t := ${KS}Between ($start, $stream);"))
    }
  }

  private def userCall(ut: UserTypeInstream, target: String, rc: RC): List[String] = {
    val (pre, args) = callArgs(ut, rc)
    val (before, after) = keepSpan(rc.s, rc)
    selfGuard(ut, pre ++ before ++ List(s"${qualOf(ut.classSpec.get)}Parse (${(List(target, "Buffer", rc.s) ++ args).mkString(", ")});") ++ after, target, rc)
  }

  private def userCallSub(ut: UserTypeFromBytes, target: String, rc: RC): List[String] = {
    if (ut.process.isDefined) throw new AdaUnsupported("`process`")
    val (pre, args) = callArgs(ut, rc)
    val sub = rc.scope.fresh("Sub")
    rc.scope.decls += s"$sub : ${KS}Stream;"
    val mk = ut.bytes match {
      case BytesLimitType(size, None, false, None, None) =>
        val t = T(size, rc, "Size")
        if (t.guards.isEmpty) List(s"${KS}Substream (Buffer, ${rc.s}, ${sizeCode(t)}, $sub);")
        else {
          rc.scope.needsInit = true
          List(s"if ${conjoin(t.guards)} then", s"   ${KS}Substream (Buffer, ${rc.s}, ${sizeCode(t)}, $sub);", "else",
            "   " + failStmt(rc, "Arithmetic_Error"), s"   ${KS}Substream (Buffer, ${rc.s}, 0, $sub);", "end if;")
        }
      case BytesEosType(None, false, None, None) =>
        // an opaque type is written again from all the bytes that are left, not only from those that it reads
        cutTarget.toList.map(c => s"$c := ${KS}Rest (${rc.s});") ++
          List(s"${KS}Substream (Buffer, ${rc.s}, ${KS}Remaining (${rc.s}), $sub);")
      case bt =>
        // the bytes are cut at their terminator or padding; the value is parsed from what is left
        val raw = cutTarget.getOrElse(rc.scope.fresh("Raw"))
        if (cutTarget.isEmpty) rc.scope.decls += s"$raw : ${KT}Slice;"
        readBytes(bt, raw, rc, defaultTarget = true) ++ List(s"$sub := ${KS}Open (Buffer, $raw);")
    }
    cutTarget = None
    // the substream of cut bytes does not know that the stream has failed before: the value is not valid then
    val cut = ut.bytes match {
      case BytesLimitType(_, None, false, None, None) | BytesEosType(None, false, None, None) => false
      case _ => true
    }
    val none = if (cut) rc.scope.fresh("None") else ""
    if (cut) rc.scope.decls += s"$none : ${userPkg(ut)}.T;"
    val reset = if (cut) List(s"if not ${KS}OK (${rc.s}) then", s"   $target := $none;", "end if;") else Nil
    val keep = windowTarget.toList.map(w => s"$w := ${KS}Rest ($sub);")
    windowTarget = None
    val (before, after) = keepSpan(sub, rc)
    selfGuard(ut, pre ++ mk ++ keep ++ before ++ List(s"${qualOf(ut.classSpec.get)}Parse (${(List(target, "Buffer", sub) ++ args).mkString(", ")});") ++ after ++
      List(s"${KS}Join (${rc.s}, $sub);") ++ reset, target, rc)
  }

  // ---------------------------------------------------------------- validation

  private val UnderscoreName = Ast.expr.Name(Ast.identifier(Identifier.ITERATOR))

  private def validate(v: ValidationSpec, dt: DataType, target: String, rc: RC): List[String] = {
    // A float that is infinity or not-a-number is compared as the other targets compare it (a not-a-number is
    // neither at least nor at most anything), where the comparison is the one that the description states. In
    // an expression such a float is not defined.
    val isFloat = dt.isInstanceOf[FloatMultiType]
    val wide = dt match { case FloatMultiType(w, _) => w.width == 8; case _ => false }
    val plusInf = if (wide) "16#7FF0_0000_0000_0000#" else "16#7F80_0000#"
    val minusInf = if (wide) "16#FFF0_0000_0000_0000#" else "16#FF80_0000#"
    def check(cond: Ast.expr, reason: String, nonFinite: Option[(List[String], String)] = None, role: String = "Valid"): List[String] = {
      tr.buffer = Some("Buffer")
      tr.io = Some(rc.s)
      tr.thisName = "This"
      tr.knownValid = Set()
      tr.iterator = Some((dt, target))
      tr.iteratorTyped = !target.startsWith("This.")
      tr.finiteKnown = if (isFloat && nonFinite.isDefined) Set(target) else Set()
      var t = try guard(rc.path)(tr.translate(cond)) finally { tr.iterator = None; tr.finiteKnown = Set() }
      var floatFirst = false
      // an expression with a float is evaluated by a subprogram of its own, with the test of a float that is not finite
      val nfTest = nonFinite.filter(_ => isFloat)
      val saved = tr.iterator
      tr.iterator = Some((dt, target))
      try {
        val text = (t.code :: t.guards ++ List(target) ++ nfTest.map(_._2).toList).mkString("\n")
        if (t.vt == VBool && !t.isLiteral) stepCtx(cond, text, rc, t.usesBuffer).foreach { ctx =>
          val gs = t.guards.map(ctx.sub)
          val code = ctx.sub(t.code)
          val tgt = ctx.sub(target)
          val finite = s"Kaitai.Floats.Is_Finite ($tgt)"
          val (value, defined) = nfTest match {
            case None => (code, if (gs.isEmpty) None else Some(conjoin(gs)))
            case Some((_, nf)) =>
              (s"(if not $finite then ${ctx.sub(nf)} else $code)", if (gs.isEmpty) None else Some(s"not $finite or else (${conjoin(gs)})"))
          }
          t = makeStep(role, rc, "Boolean", VBool, defined, value, "False", ctx)
          floatFirst = true
        }
      } finally tr.iterator = saved
      val test = List(s"if ${t.code} then", "   " + failStmt(rc, reason), "end if;")
      val body = nonFinite match {
        case Some(nf) if isFloat && !floatFirst => List(s"if not Kaitai.Floats.Is_Finite ($target) then") ++ ind(nf._1) ++ List("else") ++ ind(test) ++ List("end if;")
        case _ => test
      }
      // the statements only fail the stream, so that no component of This depends on the guard
      guarded(t.guards, body, rc, init = false)
    }
    def failUnless(inf: String, reason: String): Option[(List[String], String)] = {
      if (isFloat) opTypes += (if (wide) "U64" else "U32")
      Some((List(s"if $target /= $inf then", "   " + failStmt(rc, reason), "end if;"), s"$target /= $inf"))
    }
    def failAlways(reason: String): Option[(List[String], String)] = Some((List(failStmt(rc, reason)), "True"))
    def cmp(op: Ast.cmpop, e: Ast.expr) = Ast.expr.Compare(UnderscoreName, op, e)
    v match {
      case ValidationEq(e) => check(cmp(Ast.cmpop.NotEq, e), "Validation_Not_Equal", failAlways("Validation_Not_Equal"))
      case ValidationMin(e) => check(cmp(Ast.cmpop.Lt, e), "Validation_Less_Than", failUnless(plusInf, "Validation_Less_Than"), "Min")
      case ValidationMax(e) => check(cmp(Ast.cmpop.Gt, e), "Validation_Greater_Than", failUnless(minusInf, "Validation_Greater_Than"), "Max")
      case ValidationRange(lo, hi) =>
        check(cmp(Ast.cmpop.Lt, lo), "Validation_Less_Than", failUnless(plusInf, "Validation_Less_Than"), "Min") ++
          check(cmp(Ast.cmpop.Gt, hi), "Validation_Greater_Than", failUnless(minusInf, "Validation_Greater_Than"), "Max")
      case ValidationAnyOf(values) =>
        check(Ast.expr.BoolOp(Ast.boolop.And, values.map(x => cmp(Ast.cmpop.NotEq, x))), "Validation_Not_Any_Of", failAlways("Validation_Not_Any_Of"))
      case ValidationInEnum() =>
        dt match {
          case et: EnumType =>
            if (isWide(et.enumSpec.get)) unsupported("`valid: in-enum` with an enumeration that has a value beyond 63 bits")
            val t = fromValueChecked(dt, target, rc)
            val chk = s"${enumTypeName(et.enumSpec.get).split('.').dropRight(1).mkString(".")}"
            val isFn = (if (chk.isEmpty) "" else chk + ".") + "Is_" + enumTy(et.enumSpec.get)
            guarded(t.guards, List(s"if not $isFn (${t.code}) then", "   " + failStmt(rc, "Validation_Not_In_Enum"), "end if;"), rc, init = false)
          case _ => throw new AdaUnsupported("`in-enum` on something that is not an enumeration")
        }
      case ValidationExpr(Ast.expr.Compare(l, Ast.cmpop.NotEq, r)) =>
        // the failure is `l == r`; not `not (not Equal (...))`
        check(Ast.expr.Compare(l, Ast.cmpop.Eq, r), "Validation_Expr")
      case ValidationExpr(e) =>
        check(Ast.expr.UnaryOp(Ast.unaryop.Not, e), "Validation_Expr")
    }
  }

  private def fromValueChecked(dt: DataType, code: String, rc: RC): ATr = guard(rc.path)(tr.fromValue(dt, code, Nil))

  // --------------------------------------------------------------- compiling

  override def compile: CompileLog.SpecSuccess = {
    if (topClass.meta.isOpaque)
      fail(topClass.path, "opaque types")
    if (topAdaName == "Kaitai" || Reserved.contains(topAdaName.toLowerCase) || topAdaName.contains("__"))
      fail(topClass.meta.path ++ List("id"), s"description id `${topClass.name.head}` is a reserved name in Ada")
    checkRecursion()
    lateParts.clear(); lateNames.clear(); deferredWriteMemo.clear(); deferredWriteBusy.clear()
    checkParentKey()
    checkBitStart()
    checkBitOrder()
    checkForeign()
    checkRootIo()
    refsOf(topClass)
    val (spec, body) = genClass(topClass)
    // after everything else: the message of a description that is rejected without the option too is the same with it
    if (config.readWrite) checkWrittenInstances()
    val srcName = topClass.fileName.map(f => new java.io.File(f).getName).getOrElse(topClass.name.head + ".ksy")
    val header = List(s"--  Generated by the Kaitai Struct compiler from $srcName.  Do not edit.", "")
    val specImports = importedWiths(spec)
    val specText = header ++ specImports ++ withClauses(spec, Nil) ++ spec
    val specSet = usedLibs(spec.mkString("\n"))
    val bodyText = header ++ importedWiths(body, specImports) ++ withClauses(body, specSet.toList) ++ body
    val file = topClass.name.head
    CompileLog.SpecSuccess(
      "",
      List(
        CompileLog.FileSuccess(s"${file}.ads", specText.mkString("\n") + "\n"),
        CompileLog.FileSuccess(s"${file}.adb", bodyText.mkString("\n") + "\n")
      ) ++ deferredChild(header, spec)
    )
  }

  /** The child package `Deferred` of the description, where the late parts are that use a type of another description */
  private def deferredChild(header: List[String], parent: List[String]): List[CompileLog.FileSuccess] =
    if (!lateInChild || lateParts.isEmpty) Nil
    else {
      val pkg = s"$topAdaName.Deferred"
      val file = topClass.name.head
      val spec = lateParts.toList.flatMap(_.spec)
      val priv = lateParts.toList.flatMap(_.priv)
      val body = lateParts.toList.flatMap(_.body)
      val specLines = ListBuffer[String]()
      val intro = render(List(P(s"The operations of ${q(topClass.name.head)} that parse a field or the elements of a repeated field late, since the types of the descriptions contain each other. The section \"Types that contain each other\" of docs/codegen.md says why and how to use them.")), 3)
      specLines += s"package $pkg"
      specLines += "  with SPARK_Mode, Always_Terminates"
      specLines += "is"
      specLines += ""
      specLines ++= intro
      specLines += ""
      val text = (spec ++ priv).mkString("\n")
      // what the specification of the description has is in effect in its children too
      def inParent(t: String) = parent.exists(_.trim == s"use type $KT$t;")
      if (text.contains("Remaining (Position) >") && !inParent("Length")) specLines += s"   use type ${KT}Length;"
      if (text.contains("Outcome = ") && !inParent("Status_Kind")) specLines += s"   use type ${KT}Status_Kind;"
      if (specLines.last.startsWith("   use type")) specLines += ""
      specLines ++= ind(spec)
      if (priv.nonEmpty) { specLines += "private"; specLines += ""; specLines ++= ind(priv) }
      specLines += ""
      specLines += s"end $pkg;"
      val bodyLines = ListBuffer[String]()
      bodyLines += s"package body $pkg"
      bodyLines += "  with SPARK_Mode"
      bodyLines += "is"
      bodyLines += ""
      bodyLines ++= ind(body)
      bodyLines += s"end $pkg;"
      val withsSpec = importedWiths(specLines.toList)
      val specAll = header ++ withsSpec ++ withClauses(specLines.toList, Nil) ++ specLines
      val specLibs = usedLibs(specLines.mkString("\n"))
      val bodyAll = header ++ importedWiths(bodyLines.toList, withsSpec) ++ withClauses(bodyLines.toList, specLibs.toList) ++ bodyLines
      List(
        CompileLog.FileSuccess(s"$file-deferred.ads", specAll.map(_.replaceAll("\\s+$", "")).mkString("\n") + "\n"),
        CompileLog.FileSuccess(s"$file-deferred.adb", bodyAll.map(_.replaceAll("\\s+$", "")).mkString("\n") + "\n")
      )
    }

  /** The names that a caller gives `Parse` between the stream and the result */
  private def parseArgNames(cs: ClassSpec): List[String] =
    (if (hasOrderParam(cs)) List("Order") else Nil) ++ keptParams(cs).map(p => paramName(idRaw(p.id))) ++
      refsOf(cs).map(_.adaName) ++ (if (isRecursive(cs)) List("Depth") else Nil)

  /** A call as lines of code in a comment: one line, or the name and then the arguments */
  private def callLines(name: String, args: List[String]): List[String] = {
    val one = s"$name (${args.mkString(", ")});"
    if (one.length <= 90) List(one)
    else name :: wrapText(s"(${args.mkString(", ")});", 80).map("  " + _)
  }

  /** What the description is: its name, its title, and the `doc` and `doc-ref` of its top-level type */
  private def parserItems: List[Item] = {
    val cs = topClass
    val title = cs.meta.title.map(sanitize(_).trim.replaceAll("\\s+", " ")).filter(_.nonEmpty)
    val doc = docItems(cs.doc) ++ refItems(cs.doc)
    List(P(s"Parser for ${q(cs.name.head)}${title.map(t => ": " + t.stripSuffix(".")).getOrElse("")}.")) ++
      (if (doc.isEmpty) Nil else Gap :: doc)
  }

  /**
    * The comment of the library-level package: what the description is, and how to use the parser. It is the first
    * thing after the `is` of the package, which is where GNATdoc looks for the description of a package before it
    * takes the comment at the top of the file: with the comment at the top, GNATdoc took the comment of the first
    * declaration after the `use type` clauses for that of the package.
    */
  private def libraryDoc: List[String] = {
    val cs = topClass
    val pkg = topAdaName
    val args = parseArgNames(cs).map(n => if (n == "Depth") s"$pkg.Max_Depth" else n)
    val belongs = hasBelongs(cs)
    val code = ListBuffer[String]()
    code += "S : Kaitai.Streams.Stream := Kaitai.Streams.Open (Buffer);"
    code += s"V : $pkg.T;"
    code += "..."
    code ++= callLines(s"$pkg.Parse", List("V", "Buffer", "S") ++ args)
    code ++= List(s"if $pkg.Valid (V) then", "   --  read V with the functions below", "else",
      "   --  Kaitai.Streams.Status (S) tells why the data were not accepted", "end if;")
    val items = ListBuffer[Item]()
    items ++= parserItems
    items += Gap
    items += P("Use, where Buffer is the data (a Kaitai.Types.Bytes):")
    val out = ListBuffer[String]()
    out ++= render(items.toList, 3)
    out += "--"
    code.foreach(l => out += "--     " + l)
    val tail = ListBuffer[Item]()
    if (belongs)
      tail ++= List(Gap, P("V does not hold byte arrays, strings and repetitions but says where they are in Buffer. Buffer must stay unchanged while V is used, and the functions and procedures that take a buffer must be given the same one."))
    val foreign = foreignPackagesOf(allClasses.filter(c => classFile(c) == classFile(topClass)))
    if (foreign.nonEmpty)
      tail ++= List(Gap, P(s"This parser calls ${if (foreign.size == 1) "a package" else "packages"} that ${if (foreign.size == 1) "is" else "are"} written by hand: ${foreign.mkString(", ")}. The section \"Foreign code\" of docs/codegen.md says what ${if (foreign.size == 1) "it has" else "they have"} to provide."))
    tail ++= List(Gap, P("Nothing here allocates memory or raises an exception" +
      (if (foreign.isEmpty) "." else s", as long as ${if (foreign.size == 1) "that package keeps" else "those packages keep"} to that contract.")))
    if (config.readWrite) {
      val wr = ListBuffer[String]()
      wr += "W : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target);"
      wr ++= callLines(if (deferredWrite(topClass) && lateInChild) s"$pkg.Deferred.Write" else s"$pkg.Write",
        List("V") ++ (if (belongs) List("Buffer") else Nil) ++ List("Target", "W") ++ (if (writeHasDepth(topClass)) List(s"$pkg.Max_Depth") else Nil))
      wr ++= List("if Kaitai.Writers.OK (W) then", "   --  Kaitai.Writers.Written (W) is the part of Target that holds the bytes",
        "else", "   --  Kaitai.Writers.Status (W) tells why they could not be written", "end if;")
      tail ++= List(Gap, P("Write, which the compiler generates because of --read-write, puts a valid value back into bytes:"))
      out ++= render(tail.toList, 3)
      out += "--"
      wr.foreach(l => out += "--     " + l)
    } else out ++= render(tail.toList, 3)
    out.toList
  }

  /** `with` clauses for the packages of other descriptions that the lines use and that are not named yet */
  private def importedWiths(lines: List[String], known: List[String] = Nil): List[String] = {
    val clean = lines.map(l => l.takeWhile(_ != '-')).mkString("\n")
    val ws = (classSpecs.keys.toList.filter(_ != topClass.name.head).map(base) ++ foreignPackages).sorted.distinct
      .filter(p => ("\\b" + java.util.regex.Pattern.quote(p) + "\\.").r.findFirstIn(clean).isDefined)
      .map(p => s"with $p;").filterNot(known.contains)
    // the child package `Deferred` of another description is a library unit of its own
    val kids = classSpecs.keys.toList.filter(d => d != topClass.name.head && cycles.homeChild.contains(d)).map(base).sorted.distinct
      .filter(p => clean.contains(p + ".Deferred."))
      .map(p => s"with $p.Deferred;").filterNot(known.contains)
    if (ws.isEmpty && kids.isEmpty) Nil else ws ++ kids
  }

  private val LibPackages = List("Streams", "Types", "Arithmetic", "Decoding", "Strings", "Byte_Arrays", "Floats", "Float_Arithmetic", "Processing", "Zlib", "Writers", "Texts", "Composing")

  private def usedLibs(text: String): Set[String] = {
    // the text of a line before a comment (`--`); a single minus sign is no comment
    val clean = text.split("\n").map(l => l.indexOf("--") match { case -1 => l; case i => l.take(i) }).mkString("\n")
    LibPackages.filter(p => clean.contains(s"Kaitai.$p.")).toSet
  }

  private def withClauses(lines: List[String], alreadyInSpec: List[String]): List[String] = {
    val used = usedLibs(lines.mkString("\n")).filterNot(alreadyInSpec.contains)
    val ws = LibPackages.filter(used.contains).map(p => s"with Kaitai.$p;")
    if (ws.isEmpty) Nil else ws :+ ""
  }

  private val opTypes = mutable.Set[String]()
  /** Repeated fields (their paths) whose element procedure takes the number of the element, `_index` */
  private val indexUsers = mutable.Set[String]()

  private val UseTypes = List("U8", "U16", "U32", "U64", "S8", "S16", "S32", "S64", "Length", "Slice", "Status_Kind", "Byte_Order", "Bytes")

  /** Generates specification and body of a class, as lines of a library unit or a nested package. */
  private def genClass(cs: ClassSpec): (List[String], List[String]) = {
    if (cs.meta.isOpaque) fail(cs.path, s"opaque type ${cs.nameAsStr}")
    val isTop = cs.upClass.isEmpty && cs.name.size == 1
    level = cs.name.size - 1
    val pkgName = if (isTop) topAdaName else typePkg(cs.name.last)
    val specB = ListBuffer[String]()
    val bodyB = ListBuffer[String]()

    if (isTop && allClasses.exists(c => classFile(c) == classFile(topClass) && isRecursive(c))) {
      specB ++= wrapComment(
        "How deep values of a type that contains itself may be nested. Every level takes room on the stack while it is parsed, and nothing checks on a light run-time library that the stack is large enough."
      )
      specB += s"Max_Depth : constant := ${config.adaMaxDepth};"
      specB += ""
    }

    // enumerations
    cs.enums.values.foreach { e => specB ++= genEnum(e); specB += "" }

    // nested types
    val children = orderedChildren(cs)
    val childOut = children.map { c =>
      val (s, bd) = genClass(c)
      (c, s, bd)
    }
    childOut.foreach { case (_, s, _) =>
      specB ++= s
      specB += ""
    }

    level = cs.name.size - 1
    provider.nowClass = cs
    val o = new Out
    stepOut = o
    val sc = new Scope
    genMembers(cs, o, sc)
    w3Emit(cs, o, hasBelongs(cs))
    val builderOut = if (config.readWrite) genBuilder(cs) else (Nil, Nil)

    // ---- T and its public interface
    val orderPar = if (hasOrderParam(cs)) List(s"Order : ${KT}Byte_Order") else Nil
    val paramDecls = keptParams(cs).map(p => s"${paramName(idRaw(p.id))} : ${guard(p.path)(paramAda(p))}")
    val wholeDecls = wholeParams(cs).map { case (p, c) => s"${paramName(idRaw(p.id))} : ${wholeType(c)}" }
    val refDecls = refsOf(cs).map(r => s"${r.adaName} : ${refParamType(refTypes((cs.nameAsStr, r)), r.source)}")
    val depthDecl = if (isRecursive(cs)) List("Depth : Natural") else Nil
    val parseParams = (List("This : out T", s"Buffer : ${KT}Bytes", s"S : in out ${KS}Stream") ++ orderPar ++ paramDecls ++ wholeDecls ++ refDecls ++ depthDecl).mkString("; ")
    val belongsOk = hasBelongs(cs)
    val rootWinPars = rootWins(cs)
    val rootParams = s"This : T; Buffer : ${KT}Bytes; " + rootWinPars.map(w => s"${w.param} : ${KT}Slice; ").mkString +
      s"Target : in out ${KT}Bytes; W : in out ${KW}Writer" + instDepthPar(cs)
    val writeParams = "This : T; " + (if (belongsOk) s"Buffer : ${KT}Bytes; " else "") + s"Target : in out ${KT}Bytes; W : in out ${KW}Writer" +
      (if (writeHasDepth(cs)) "; Depth : Natural" else "")
    // Write of a type that has a late part is made in the package Deferred (see deferredWrite)
    val composedWrite = config.readWrite && cs.name.size > 1 && deferredWrite(cs)
    val childWrite = config.readWrite && isTop && deferredWrite(cs) && lateInChild
    val afterWrite = config.readWrite && isTop && deferredWrite(cs) && !lateInChild
    val writeVariant = if (parseLoops(cs)) s",\n     Subprogram_Variant => (Decreases => Depth, Decreases => ${rankOf(cs)})" else ""
    val (writeSegments, writeComposition) = if (composedWrite) writePieces(cs, o) else (Nil, Nil)
    if (composedWrite || childWrite) {
      val oq = lateQual(cs)
      val wname = takeLateName(cs.path, if (composedWrite) latePfx(cs) + "Write" else "Write")
      val params = "This : " + oq + "T; " + (if (belongsOk) s"Buffer : ${KT}Bytes; " else "") + s"Target : in out ${KT}Bytes; W : in out ${KW}Writer" +
        (if (writeHasDepth(cs)) "; Depth : Natural" else "")
      val pre = s"${oq}Valid (This) and then ${if (belongsOk) oq + "Belongs_To (This, Buffer) and then " else ""}${KW}Is_Valid (W, Target)"
      val spec = ind(writeDoc(belongsOk, writeHasDepth(cs), composedWrite, instanceNote(cs)) ++ List(
        s"procedure $wname ($params)", "with", s"  Pre  => $pre,",
        s"  Post => ${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Old, W)" + writeVariant.replace("\n     ", "\n  ") + ";", ""))
      val stmts = if (composedWrite) writeComposition else o.write.toList
      val text = stmts.mkString("\n")
      val unused = List("Buffer" -> belongsOk, "This" -> true, "Target" -> true, "W" -> true, "Depth" -> writeHasDepth(cs)).collect {
        case (n, true) if !("\\b" + n + "\\b").r.findFirstIn(text).isDefined => n
      }
      val warn = unused.map(n => s"pragma Warnings (Off, $n);")
      val decls = if (composedWrite) Nil else o.wscope.decls.toList
      val body = List(s"procedure $wname ($params) is") ++ ind(decls ++ warn) ++ List("begin") ++ ind(if (stmts.isEmpty) List("null;") else stmts) ++ List(s"end $wname;", "")
      lateParts += LatePart(cs, spec, Nil, body)
    }

    val tName = q(cs.nameAsStr)
    specB ++= render(List(P(sentences(List(
      s"A parsed $tName",
      "A variable that Parse has not filled is not valid (see Valid)",
      "It has no pointers and can be copied and kept freely" +
        (if (belongsOk) "; it refers to the buffer it was parsed from, which must not change while it is used" else "")
    )))))
    specB += "type T is private;"
    specB += ""
    specB ++= render(List(P(sentences(List(
      "True if This is the result of a Parse that succeeded",
      "The accessors below require it" + (if (config.readWrite) ", and so does Write" else "")
    )))))
    specB += "function Valid (This : T) return Boolean;"
    specB += ""
    if (hasSetters(cs)) {
      specB ++= w3CheckDoc(cs, o)
      specB += "function Check (This : T) return Boolean;"
      specB += ""
    }
    if (belongsOk) {
      specB ++= render(List(P(sentences(List(
        "True if everything that This refers to lies within Buffer",
        "It holds for the buffer that This was parsed from",
        "The operations below that take a buffer require it, for This or for a position taken from This; give them that same buffer"
      )))))
      specB += s"function Belongs_To (This : T; Buffer : ${KT}Bytes) return Boolean;"
      specB += ""
    }
    specB ++= parseDoc(cs, isTop, o, belongsOk)
    specB += s"procedure Parse ($parseParams)"
    specB += "with"
    // The value that a parameter holds is valid if the stream has not failed (a field that failed to parse is passed on
    // like any other: the callee reads nothing then), and refers to the buffer where it has parts of it
    val wholePre = wholeParams(cs).map { case (p, c) =>
      val u = UserTypeInstream(c.name, None); u.classSpec = Some(c)
      val pkg = userPkg(u); val n = paramName(idRaw(p.id))
      s"\n and then (if ${KS}OK (S) then $pkg.Valid ($n))" + (if (hasBelongs(c)) s" and then $pkg.Belongs_To ($n, Buffer)" else "")
    }.mkString
    specB += s"  Pre  => ${KS}Is_Valid (S, Buffer)" + wholePre +
      (if (needsAlign(cs)) s"\n and then (if ${KS}OK (S) then ${KS}Bits_Left (S) = 0)," else ",")
    specB += s"  Post => ${KS}Is_Valid (S, Buffer) and then ${KS}Advanced (S'Old, S) and then Valid (This) = ${KS}OK (S)" +
      (if (belongsOk) " and then Belongs_To (This, Buffer)" else "") +
      {
        val consumed = w3Consumed(cs).map { n => opTypes += "Length"; s"${KS}Pos (S) = ${KS}Pos (S'Old) + $n" }
        val terms = (if (hasSetters(cs)) List("Check (This)") else Nil) ++ consumed
        if (terms.nonEmpty) "\n and then (if Valid (This) then " + terms.mkString(" and then ") + ")" else ""
      } + (if (parseLoops(cs)) "," else ";")
    if (parseLoops(cs)) specB += s"  Subprogram_Variant => (Decreases => Depth, Decreases => ${rankOf(cs)});"
    specB += ""
    specB ++= o.pub
    specB ++= o.setters
    val writeSpec = ListBuffer[String]()
    if (config.readWrite && !composedWrite && !childWrite) {
      // the instances of a type that reaches itself are written by procedures that call themselves, a level lower
      val instVariant = if (instDepth(cs)) List("     Subprogram_Variant => (Decreases => Depth);") else Nil
      def post(variant: Boolean): String = if (variant && instVariant.nonEmpty) "," else ";"
      def opSpec(name: String, doc: List[String], extra: String = ""): Unit = {
        writeSpec ++= ind(doc)
        writeSpec += s"   procedure $name ($writeParams$extra)"
        writeSpec += "   with"
        writeSpec += s"     Pre  => Valid (This) and then ${if (hasSetters(cs)) "Check (This) and then " else ""}${if (belongsOk) "Belongs_To (This, Buffer) and then " else ""}${KW}Is_Valid (W, Target),"
        writeSpec += s"     Post => ${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Old, W)$writeVariant${post(extra.nonEmpty)}"
        if (extra.nonEmpty) writeSpec ++= instVariant
        writeSpec += ""
      }
      if (bearing(cs)) {
        opSpec("Write_Seq", writeSeqDoc(belongsOk))
        opSpec("Write_Instances", writeInstancesDoc(belongsOk, instDepth(cs)), instDepthPar(cs))
      }
      if (needsRoot(cs)) {
        writeSpec ++= ind(writeRootDoc(rootWinPars, instDepth(cs)))
        writeSpec += s"   procedure Write_Root_Instances ($rootParams)"
        writeSpec += "   with"
        writeSpec += s"     Pre  => Valid (This) and then ${if (belongsOk) "Belongs_To (This, Buffer) and then " else ""}" +
          rootWinPars.map(w => s"${KT}Within (${w.param}, Buffer) and then ").mkString + s"${KW}Is_Valid (W, Target),"
        writeSpec += s"     Post => ${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Old, W)${post(true)}"
        writeSpec ++= instVariant
        writeSpec += ""
      }
      opSpec("Write", writeDoc(belongsOk, writeHasDepth(cs), false, instanceNote(cs), hasSetters(cs)))
    }
    if (!afterWrite) specB ++= writeSpec
    if (!afterWrite) specB ++= ind(builderOut._1)
    writeSegments.zipWithIndex.foreach { case (_, i) =>
      specB ++= ind(writePieceDoc(belongsOk))
      specB += s"   procedure Write_Part_${i + 1} (This : T; ${if (belongsOk) s"Buffer : ${KT}Bytes; " else ""}Target : in out ${KT}Bytes; W : in out ${KW}Writer)"
      specB += "   with"
      specB += s"     Pre  => Valid (This) and then ${if (belongsOk) "Belongs_To (This, Buffer) and then " else ""}${KW}Is_Valid (W, Target),"
      specB += s"     Post => ${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Old, W);"
      specB += ""
    }
    o.windows.foreach { case (bs, _) =>
      specB ++= ind(writeWindowDoc(bs, belongsOk))
      specB += s"   procedure Write_Open_$bs (${writeWindowParams(belongsOk)})"
      specB += "   with"
      specB += s"     Pre  => Valid (This) and then ${if (belongsOk) "Belongs_To (This, Buffer) and then " else ""}${KW}Is_Valid (W, Target),"
      specB += s"     Post => ${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Old, W) and then ${KW}Is_Valid (Sub, Target);"
      specB += ""
    }
    if (isTop && lateParts.nonEmpty && !lateInChild) {
      specB ++= render(List(P("The operations that parse a field or the elements of a repeated field late, since the types of the description contain each other. They are declared here, after the types. The section \"Types that contain each other\" of docs/codegen.md says why and how to use them.")))
      specB += "package Deferred is"
      specB += ""
      val text = lateParts.toList.flatMap(l => l.spec ++ l.priv)
      specB ++= ind(lateParts.toList.flatMap(_.spec))
      val priv = lateParts.toList.flatMap(_.priv)
      if (priv.nonEmpty) { specB += "private"; specB += ""; specB ++= ind(priv) }
      specB += ""
      specB += "end Deferred;"
      specB += ""
    }
    if (afterWrite) specB ++= writeSpec
    if (afterWrite) specB ++= ind(builderOut._1)
    specB += "private"
    specB += ""
    specB ++= ind(o.privTypes.toList)
    specB ++= ind(o.privConsts.toList)
    // record
    val ioComp = if (hasIo(cs)) List(s"Io : ${KS}Stream;") else Nil
    val orderComp = if (storesOrder(cs)) List(s"Order : ${KT}Byte_Order := ${KT}Little_Endian;") else Nil
    val paramComps = keptParams(cs).flatMap(p => paramComponent(p))
    val wholeComps = wholeParams(cs).map { case (p, c) => s"${plain(idRaw(p.id))} : ${wholeType(c)};" }
    val refComps = refsOf(cs).map { r =>
      val t = refParamType(refTypes((cs.nameAsStr, r)), r.source)
      s"${r.adaName} : $t := ${defaultOf(t)};"
    }
    val depthComp = if (isRecursive(cs)) List("Depth : Natural := 0;") else Nil
    val vioComps = if (valueUsesIo(cs)) List(s"Io_End : ${KS}Stream;") else Nil
    val comps = List("Is_Valid : Boolean := False;") ++ ioComp ++ orderComp ++ paramComps ++ wholeComps ++ refComps ++ depthComp ++ vioComps ++ o.comps.toList
    specB += "   type T is record"
    specB ++= ind(comps, 2)
    specB += "   end record;"
    specB += ""
    val validTerms = (List("This.Is_Valid") ++ o.valid.toList)
    specB += "   function Valid (This : T) return Boolean"
    val validAt = specB.size
    specB += s"   is (${validTerms.mkString("\n and then ")});"
    specB += ""
    if (belongsOk) {
      val ioTerm = if (hasIo(cs)) List(s"${KS}Is_Valid (This.Io, Buffer)") else Nil
      val bt = ioTerm ++ o.belongs.toList
      specB += s"   function Belongs_To (This : T; Buffer : ${KT}Bytes) return Boolean"
      specB += s"   is (${if (bt.isEmpty) "True" else bt.mkString("\n and then ")});"
      specB += ""
    }
    if (hasSetters(cs)) {
      specB += "   function Check (This : T) return Boolean"
      specB += s"   is (${(List("Valid (This)") ++ o.checkTerms).mkString("\n and then ")});"
      specB += ""
    }
    keptParams(cs).foreach(p => specB ++= genParamAccessor(p, cs))
    val madeAt = specB.size
    specB ++= ind(o.privFuncs.toList)
    // ---- Parse body
    val bodyParse = genParseBody(cs, o, sc, parseParams)
    // the functions that make values, which this type uses, and what `Valid` says of the sizes of the fields that they take
    val madeText = (o.privFuncs ++ o.steps ++ o.bodyBefore ++ bodyParse ++ o.bodyAfter ++ o.write ++ o.writeInst ++ writeSegments.flatten ++ o.windows.flatMap(_._2)).mkString("\n")
    val madeUsed = madeFns.values.filter(f => ("\\b" + f.name + "\\b").r.findFirstIn(madeText).isDefined).toList
    if (madeUsed.nonEmpty) specB.insertAll(madeAt, ind(madeUsed.flatMap(_.spec)))
    val boundedTerms = sizeBounded.getOrElse(cs.nameAsStr, mutable.LinkedHashSet[String]()).toList.flatMap { n =>
      cs.seq.find(_.id.humanReadable == n).toList.flatMap { a =>
        val b = withNow(cs)(tr.sliceBound(a))
        b.map(x => validWrap(a, s"${KT}Size (This.${plain(idRaw(a.id))}) <= $x"))
      }
    }
    if (boundedTerms.nonEmpty) {
      opTypes += "Length"
      specB(validAt) = s"   is (${(validTerms ++ boundedTerms).mkString("\n and then ")});"
    }

    val specOut = ListBuffer[String]()
    if (isTop) {
      specOut += s"package $pkgName"
      specOut += "  with SPARK_Mode, Always_Terminates"
      specOut += "is"
      specOut += ""
      specOut ++= ind(libraryDoc)
      specOut += ""
      val needed = UseTypes.filter(t => opTypes.contains(t) || tr.ops.contains(t))
      needed.foreach(t => specOut += s"   use type $KT$t;")
      val orderUse = tr.ops.contains("Byte_Arrays.Order")
      if (orderUse) specOut += "   use type Kaitai.Byte_Arrays.Order;"
      if (needed.nonEmpty || orderUse) specOut += ""
      specOut ++= ind(specB.toList)
      specOut += ""
      specOut += s"end $pkgName;"
    } else {
      specOut ++= packageDoc(cs)
      specOut += s"package $pkgName is"
      specOut += ""
      specOut ++= ind(specB.toList)
      specOut += ""
      specOut += s"end $pkgName;"
    }

    val bodyOut = ListBuffer[String]()
    bodyB ++= o.bodyConsts
    if (o.bodyConsts.nonEmpty) bodyB += ""
    childOut.foreach { case (_, _, bd) => bodyB ++= bd; bodyB += "" }
    if (isTop && lateParts.nonEmpty && !lateInChild) {
      bodyB += "package body Deferred is"
      bodyB += ""
      bodyB ++= ind(lateParts.toList.flatMap(_.body))
      bodyB += "end Deferred;"
      bodyB += ""
    }
    bodyB ++= madeUsed.flatMap(_.body)
    bodyB ++= o.steps
    bodyB ++= o.bodyBefore
    bodyB ++= bodyParse
    bodyB += ""
    bodyB ++= o.bodyAfter
    bodyB ++= o.setBodies
    bodyB ++= builderOut._2
    // `Write` of the top-level type ends with the instances that read `_root._io`, of all the values under it
    val rootPass = if (needsRoot(cs) && (rootOf(cs) eq cs)) List(s"Write_Root_Instances (This, Buffer, Target, W${if (instDepth(cs)) ", Max_Depth" else ""});") else Nil
    rootFrom = cs
    if (config.readWrite && !composedWrite && !childWrite && needsRoot(cs)) {
      val textR = o.writeRoot.mkString("\n")
      val warnR = (List("Buffer", "This", "Target") ++ rootWinPars.map(_.param)).collect {
        case n if !("\\b" + n + "\\b").r.findFirstIn(textR).isDefined => s"pragma Warnings (Off, $n);"
      }
      bodyB += s"procedure Write_Root_Instances ($rootParams) is"
      bodyB ++= ind(o.wscope3.decls.toList ++ warnR)
      bodyB += "begin"
      bodyB ++= ind(if (o.writeRoot.isEmpty) List("null;") else o.writeRoot.toList)
      bodyB += "end Write_Root_Instances;"
      bodyB += ""
    }
    if (config.readWrite && !composedWrite && !childWrite) {
      // the pass is a statement of `Write`, which has the statements of the fields too only where it is not split
      val text = (if (bearing(cs)) o.write else o.write ++ rootPass).mkString("\n")
      val unused = List("Buffer" -> belongsOk, "This" -> true, "Target" -> true, "W" -> true, "Depth" -> writeHasDepth(cs)).collect {
        case (n, true) if !("\\b" + n + "\\b").r.findFirstIn(text).isDefined => n
      }
      val warn = unused.map(n => s"pragma Warnings (Off, $n);")
      if (bearing(cs)) {
        bodyB += s"procedure Write_Seq ($writeParams) is"
        bodyB ++= ind(o.wscope.decls.toList ++ warn)
        bodyB += "begin"
        bodyB ++= ind(if (o.write.isEmpty) List("null;") else o.write.toList)
        bodyB += "end Write_Seq;"
        bodyB += ""
        val textI = o.writeInst.mkString("\n")
        val warnI = List("Buffer" -> belongsOk, "This" -> true, "Target" -> true, "W" -> true).collect {
          case (n, true) if !("\\b" + n + "\\b").r.findFirstIn(textI).isDefined => s"pragma Warnings (Off, $n);"
        }
        bodyB += s"procedure Write_Instances ($writeParams${instDepthPar(cs)}) is"
        bodyB ++= ind(o.wscope2.decls.toList ++ warnI)
        bodyB += "begin"
        bodyB ++= ind(if (o.writeInst.isEmpty) List("null;") else o.writeInst.toList)
        bodyB += "end Write_Instances;"
        bodyB += ""
        val args = (if (belongsOk) "Buffer, " else "") + "Target, W"
        bodyB += s"procedure Write ($writeParams) is"
        bodyB += "begin"
        bodyB += s"   Write_Seq (This, $args);"
        bodyB += s"   Write_Instances (This, $args${if (instDepth(cs)) ", Max_Depth" else ""});"
        bodyB ++= ind(rootPass)
        bodyB += "end Write;"
        bodyB += ""
      } else {
        bodyB += s"procedure Write ($writeParams) is"
        bodyB ++= ind(o.wscope.decls.toList ++ warn)
        bodyB += "begin"
        bodyB ++= ind(if (o.write.isEmpty && rootPass.isEmpty) List("null;") else o.write.toList ++ rootPass)
        bodyB += "end Write;"
        bodyB += ""
      }
    }
    writeSegments.zipWithIndex.foreach { case (stmts, i) =>
      val text = stmts.mkString("\n")
      def uses(n: String) = ("\\b" + n + "\\b").r.findFirstIn(text).isDefined
      val warn = List("Buffer" -> belongsOk, "This" -> true, "Target" -> true, "W" -> true).collect { case (n, true) if !uses(n) => s"pragma Warnings (Off, $n);" }
      val decls = o.wscope.decls.toList.filter(d => uses(d.takeWhile(c => c != ' ' && c != ':')))
      bodyB += s"procedure Write_Part_${i + 1} (This : T; ${if (belongsOk) s"Buffer : ${KT}Bytes; " else ""}Target : in out ${KT}Bytes; W : in out ${KW}Writer) is"
      bodyB ++= ind(decls ++ warn)
      bodyB += "begin"
      bodyB ++= ind(stmts)
      bodyB += s"end Write_Part_${i + 1};"
      bodyB += ""
    }
    o.windows.foreach { case (bs, stmts) =>
      val text = stmts.mkString("\n")
      def uses(n: String) = ("\\b" + n + "\\b").r.findFirstIn(text).isDefined
      val warn = List("Buffer" -> belongsOk, "This" -> true, "Target" -> true, "W" -> true).collect { case (n, true) if !uses(n) => s"pragma Warnings (Off, $n);" }
      bodyB += s"procedure Write_Open_$bs (${writeWindowParams(belongsOk)}) is"
      bodyB ++= ind(warn)
      bodyB += "begin"
      bodyB ++= ind(stmts)
      bodyB += s"end Write_Open_$bs;"
      bodyB += ""
    }
    if (isTop) {
      bodyOut += s"package body $pkgName"
      bodyOut += "  with SPARK_Mode"
      bodyOut += "is"
    } else bodyOut += s"package body $pkgName is"
    bodyOut += ""
    bodyOut ++= ind(expandStepCalls(bodyB.toList))
    bodyOut += ""
    bodyOut += s"end $pkgName;"
    stepOut = null
    (specOut.toList.map(_.replaceAll("\\s+$", "")), bodyOut.toList.map(_.replaceAll("\\s+$", "")))
  }

  /** The comment of a package that a nested type becomes */
  private def packageDoc(cs: ClassSpec): List[String] = {
    val indent = 3 * level
    val head = render(List(P(s"The type ${q(cs.name.last)} of the description (${q(cs.nameAsStr)})")), indent)
    val d = docItems(cs.doc) ++ refItems(cs.doc)
    head ++ (if (d.isEmpty) Nil else "--" :: render(d, indent))
  }

  /** The comment of `Parse`: what it does, what it leaves, and the tags of its parameters */
  private def parseDoc(cs: ClassSpec, isTop: Boolean, o: Out, belongsOk: Boolean): List[String] = {
    val items = ListBuffer[Item]()
    items += P(s"Parses one ${q(cs.nameAsStr)} at the position of S and leaves S behind it.")
    items += Gap
    items += P("It does not raise an exception. If the data are not accepted (for example they end too early, or a fixed content or a `valid` of the description does not hold), S has failed afterwards, Kaitai.Streams.Status (S) is the reason and This is not valid. If S had failed before the call, nothing is read and This is not valid.")
    if (isTop) {
      items += Gap
      items += P("Bytes that follow the value are not an error. Kaitai.Streams.Is_EOF (S) tells whether everything was read.")
    }
    if (o.kept.nonEmpty) {
      items += Gap
      items += P(s"Parsed here once, where an expression of the description first needs them, and kept in This: ${o.kept.mkString(", ")}.")
    }
    if (o.rereads.nonEmpty || o.unread.nonEmpty) {
      items += Gap
      items += P(List(
        if (o.rereads.isEmpty) "" else s"Not kept in This, but read again when asked for (Parse has gone over them once and checked them): ${o.rereads.mkString(", ")}",
        if (o.unread.isEmpty) "" else s"Not looked at here at all, so that an error in them shows only when they are asked for: ${o.unread.mkString(", ")}"
      ).filter(_.nonEmpty).map(endSentence).mkString(" "))
    }
    if (needsAlign(cs)) {
      items += Gap
      items += P("S must be at a byte boundary (Kaitai.Streams.Bits_Left (S) = 0) unless it has failed. That holds for a stream that was just opened and after a read of whole bytes, such as an integer or a byte array.")
    }
    items += Gap
    val tags = ListBuffer[String]()
    tags ++= tag("param", "This", "The result. Valid if and only if S has not failed")
    tags ++= tag("param", "Buffer", "The data. S must be a stream on it (Kaitai.Streams.Is_Valid (S, Buffer))")
    tags ++= tag("param", "S", "Where to read. Afterwards it is at the position behind the value, or it has failed")
    if (hasOrderParam(cs)) {
      val why = cs.meta.endian match {
        case Some(_: CalcEndian) => "The `endian` of the type is calculated from `_parent`, so the parser of the parent computes it and passes it"
        case _ => "The type inherits a calculated `endian` from its parent, so the parser of the parent passes its own"
      }
      tags ++= tag("param", "Order", s"The byte order of the integers of this value. $why")
    }
    keptParams(cs).foreach { p =>
      val d = oneLine(p.doc)
      tags ++= tag("param", paramName(idRaw(p.id)), s"Parameter ${q(idRaw(p.id))} of the type" + (if (d.isEmpty) "" else ": " + d.mkString(" ")))
    }
    wholeParams(cs).foreach { case (p, c) =>
      val d = oneLine(p.doc)
      tags ++= tag("param", paramName(idRaw(p.id)), s"Parameter ${q(idRaw(p.id))} of the type, a valid value of ${q(c.nameAsStr)}, which Parse copies into the record" + (if (d.isEmpty) "" else ": " + d.mkString(" ")))
    }
    refsOf(cs).foreach { r =>
      val chain = chainOf(r.expr)
      val text = chain match {
        case Some((Identifier.ROOT, _)) => s"The value of ${q(r.source)}, passed down from the top-level value"
        case Some((Identifier.PARENT, attrs)) if !attrs.contains(Identifier.IO) && attrs.takeWhile(_ == Identifier.PARENT).isEmpty =>
          s"The value of ${q(r.source)}: the caller is the parser of the value that this one is part of and passes its own ${q(attrs.mkString("."))}"
        case Some((Identifier.PARENT, attrs)) if !attrs.contains(Identifier.IO) =>
          val hops = 1 + attrs.takeWhile(_ == Identifier.PARENT).size
          s"The value of ${q(r.source)}: the caller passes what it has itself as ${q((List.fill(hops - 1)("_parent") ++ attrs.drop(hops - 1)).mkString("."))}"
        case _ =>
          s"The value of ${q(r.source)}: the caller computes it, from the arguments that it gives for the parameters of the type and from what it has itself, and passes it"
      }
      tags ++= tag("param", r.adaName, text)
    }
    if (isRecursive(cs))
      tags ++= tag("param", "Depth", "How many levels of values of this type may be nested inside this one. Pass Max_Depth. A nested value is parsed with Depth - 1, and where Depth is 0 the stream fails with Limit_Exceeded instead")
    render(items.toList) ++ tags
  }

  /** The comment of `Write` */
  /** The comment of a procedure that writes some of the fields of a type whose `Write` is put together in the package `Deferred` */
  private def writePieceDoc(belongsOk: Boolean): List[String] =
    render(List(
      P("Writes some of the fields of This, those that Write of the type in the package Deferred does not leave to the parts that are parsed late. Write is put together from these procedures and those parts, so call Write, not this procedure."),
      Gap)) ++
      tag("param", "This", "The value to write. It must be valid") ++
      (if (belongsOk) tag("param", "Buffer", "The buffer that This was parsed from, unchanged") else Nil) ++
      tag("param", "Target", "Where the bytes go. W must be a writer over it (Kaitai.Writers.Is_Valid (W, Target))") ++
      tag("param", "W", "Where to write in Target. Afterwards it is behind the bytes written, or it has failed")

  private def writeWindowParams(belongsOk: Boolean): String =
    s"This : T; ${if (belongsOk) s"Buffer : ${KT}Bytes; " else ""}Target : in out ${KT}Bytes; W : in out ${KW}Writer; Sub : out ${KW}Writer"

  /** The comment of the procedure that opens the writer of a field that is cut out with a `size` */
  private def writeWindowDoc(bs: String, belongsOk: Boolean): List[String] =
    render(List(
      P(s"Opens the writer for the bytes of the field ${q(bs.toLowerCase)}, which is cut out of the stream with a `size`: moves W past them and makes Sub a writer over just those bytes, as Kaitai.Writers.Subwriter does. The size is an expression of the fields of This, which the package Deferred cannot see. Write of the type in the package Deferred calls this procedure, writes the field with Sub and joins Sub to W, so call Write, not this procedure."),
      Gap)) ++
      tag("param", "This", "The value to write. It must be valid") ++
      (if (belongsOk) tag("param", "Buffer", "The buffer that This was parsed from, unchanged") else Nil) ++
      tag("param", "Target", "Where the bytes go. W must be a writer over it (Kaitai.Writers.Is_Valid (W, Target))") ++
      tag("param", "W", "Where to write in Target. Afterwards it is behind the bytes of the field, or it has failed") ++
      tag("param", "Sub", "The writer over the bytes of the field")

  /** What the comment of `Write` says of the parse instances of the type */
  private def instanceNote(cs: ClassSpec): String =
    if (bearing(cs)) "a parse instance with a position is written at its position, after all of the fields of the stream that the value lies in, with the bytes of Buffer that it covers"
    else if (cs.instances.values.exists(_.isInstanceOf[ParseInstanceSpec])) "a parse instance that is not written (see the section Writing of docs/codegen.md) is not in the output"
    else ""

  /** The comment of `Write_Seq` of a type whose instances are written after the fields of the stream */
  private def writeSeqDoc(belongsOk: Boolean): List[String] =
    render(List(
      P("Writes the fields of This to Target, at the position of W, and leaves W behind them. The parse instances of This, and of the values in the same stream as This, are not written: Write_Instances writes them, after all of the fields that lie in the stream, since an instance replaces what is at its position. Write of This calls both, and Write of a type that has This as a field calls this procedure for This and Write_Instances after its own fields, so call Write, not this procedure."),
      Gap)) ++
      tag("param", "This", "The value to write. It must be valid") ++
      (if (belongsOk) tag("param", "Buffer", "The buffer that This was parsed from, unchanged") else Nil) ++
      tag("param", "Target", "Where the bytes go. W must be a writer over it (Kaitai.Writers.Is_Valid (W, Target))") ++
      tag("param", "W", "Where to write in Target. Afterwards it is behind the fields written, or it has failed")

  /** The comment of `Write_Instances` of a type whose instances are written after the fields of the stream */
  private def writeInstancesDoc(belongsOk: Boolean, depth: Boolean): List[String] =
    render(List(
      P("Writes the parse instances of This, and of the values that lie in the same stream as This, each at its position in the window of W, and leaves W where it was. Zeros fill the bytes between what was written and a position beyond it, and an instance replaces what is written at its position, so this must come after the fields of the whole stream: Write_Seq of This and of every value after it in the stream. An instance that Parse does not keep is parsed again from Buffer, and the bytes of Buffer that it covers are written, all of them, also those that its value does not read; if it cannot be parsed again, W has failed afterwards. An instance that Parse keeps is written from its value. Write of This calls Write_Seq and then this procedure, so call Write, not this procedure."),
      Gap)) ++
      tag("param", "This", "The value whose instances to write. It must be valid") ++
      (if (belongsOk) tag("param", "Buffer", "The buffer that This was parsed from, unchanged") else Nil) ++
      tag("param", "Target", "Where the bytes go. W must be a writer over it (Kaitai.Writers.Is_Valid (W, Target))") ++
      tag("param", "W", "Where the stream of This is written, as it was for Write_Seq. Afterwards it is where it was, or it has failed") ++
      (if (depth) depthTag else Nil)

  /** The comment of `Write_Root_Instances` */
  private def writeRootDoc(wins: List[Window], depth: Boolean): List[String] =
    render(List(
      P("Writes the parse instances that read the stream of the top-level value (`io: _root._io`) or the window of a field (`io: x._io`, `io: _root.x._io`), of This and of every value under it, each at its position in the window of W, and leaves W where it was. W must be the writer that the top-level value is written with, after all that Write of that value writes otherwise: Write of the top-level type calls this procedure last, so call Write, not this procedure. Each instance is parsed again from Buffer, and the bytes of Buffer that it covers are written; if it cannot be parsed again, W has failed afterwards."),
      Gap)) ++
      tag("param", "This", "The value whose instances to write. It must be valid") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      wins.flatMap(w => tag("param", w.param, s"The window of the field ${q(idRaw(w.field.id))} of the root: ${w.accessor} of the root")) ++
      tag("param", "Target", "Where the bytes go. W must be a writer over it (Kaitai.Writers.Is_Valid (W, Target))") ++
      tag("param", "W", "The writer of the top-level value. Afterwards it is where it was, or it has failed") ++
      (if (depth) depthTag else Nil)

  private def writeDoc(belongsOk: Boolean, depth: Boolean = false, composed: Boolean = false, instances: String = "", checked: Boolean = false): List[String] = {
    val items = List(
      P("Writes This to Target, at the position of W, and leaves W behind what it wrote."),
      Gap,
      P("It does not raise an exception. If Target has not room enough, or the value cannot be written (the expression of a size is not defined, or the buffer is no longer what was parsed), W has failed afterwards, Kaitai.Writers.Status (W) is the reason (Capacity_Exceeded for lack of room) and Target may hold some of the bytes. If W had failed before the call, nothing is written. Kaitai.Writers.Written (W) is the part of Target that holds what has been written through W."),
      Gap,
      P("Parsing what was written gives the same value again, with the same fields and slices of the same contents. The output is the input again, except for what a parsed value does not keep: bytes that no field uses and skipped bits are written as zeros, bytes after a terminator in a field with a size as the terminator byte, padding as the padding byte." + (if (instances.isEmpty) "" else s" Also, $instances."))
    )
    render(items :+ Gap) ++
      tag("param", "This", if (checked) "The value to write. It must be valid and satisfy Check" else "The value to write. It must be valid") ++
      (if (belongsOk) tag("param", "Buffer", "The buffer that This was parsed from, unchanged. What This refers to is written from it") else Nil) ++
      tag("param", "Target", "Where the bytes go. W must be a writer over it (Kaitai.Writers.Is_Valid (W, Target))") ++
      tag("param", "W", "Where to write in Target, for example Kaitai.Writers.Open (Target). Afterwards it is behind the bytes written, or it has failed") ++
      (if (depth) tag("param", "Depth", "How many levels of values of this type may be nested inside this one: pass the Depth that Parse was given (Max_Depth). A nested value is written with Depth - 1, and where Depth is 0 the writer fails with Limit_Exceeded instead") else Nil)
  }

  /** The pieces of `Write` of a type that is made in `Deferred`: the statements between the late ones, and the statements of `Write` put together from them */
  private def writePieces(cs: ClassSpec, o: Out): (List[List[String]], List[String]) = {
    val oq = lateQual(cs)
    val args = (if (hasBelongs(cs)) "Buffer, " else "") + "Target, W"
    val segs = ListBuffer[List[String]]()
    val comp = ListBuffer[String]()
    var prev = 0
    def seg(to: Int): Unit = {
      val st = o.write.slice(prev, to).toList
      if (st.nonEmpty) { segs += st; comp += s"${oq}Write_Part_${segs.size} (This, $args);" }
      prev = to
    }
    o.cuts.foreach { case (i, stmts) => seg(i); comp ++= stmts }
    seg(o.write.size)
    (segs.toList, comp.toList)
  }

  private def paramComponent(p: ParamDefSpec): List[String] = {
    val t = guard(p.path)(paramAda(p))
    List(s"${plain(idRaw(p.id))} : $t := ${defaultOf(t)};")
  }

  private def genParamAccessor(p: ParamDefSpec, cs: ClassSpec): List[String] = Nil

  // enumerations

  /** An enumeration with a value that is above the largest S64: its functions take a U64 */
  private def isWide(e: EnumSpec): Boolean = e.map.keys.exists(_ > AdaTranslator.S64Max)

  private def genEnum(e: EnumSpec): List[String] = {
    val n = enumTy(e)
    val entries = e.map.toList
    val wide = isWide(e)
    entries.foreach { case (v, _) =>
      if (v < AdaTranslator.S64Min || v > AdaTranslator.U64Max || (wide && v < 0))
        fail(e.path, s"enum value $v does not fit into 64 bits" + (if (wide && v < 0) " together with values above 2**63-1" else ""))
    }
    // the functions take the integer as it was read: a U64 if a value is above the largest S64
    val intT = if (wide) KT + "U64" else KT + "S64"
    val lits = entries.map { case (_, s) => enumLit(e, s.name) }
    val values = entries.map(_._1.toString)
    val out = ListBuffer[String]()
    out ++= render(List(P(s"Enumeration ${q(e.name.last)}")))
    entries.foreach { case (v, ev) =>
      out ++= tag("enum", enumLit(e, ev.name), sentences(List(s"${q(ev.name)}, $v") ++ oneLine(ev.doc)))
    }
    out += s"type $n is (${lits.mkString(", ")});"
    out += ""
    out ++= render(List(P(s"True if Value is the number of a label of $n")))
    out += s"function Is_$n (Value : $intT) return Boolean"
    out += s"is (Value in ${values.mkString(" | ")});"
    out += ""
    out ++= render(List(P(s"The label of $n that has the number Value")))
    out += s"function To_$n (Value : $intT) return $n"
    // a chain of `if` needs two labels; the `case` of one label has no choice but `others`
    val chained = entries.size > 1 && entries.exists(_._1 < 0)
    // a negative number is the unary minus of a literal, which needs the operators of S64
    if (entries.exists(_._1 < 0)) opTypes += "S64"
    if (chained) {
      // GNAT is very slow on a case with a negative choice over a 64-bit type
      val chain = entries.dropRight(1).zipWithIndex.map { case ((v, s), i) =>
        s"${if (i == 0) "if" else "elsif"} Value = $v then ${enumLit(e, s.name)}"
      }
      out += s"is (${chain.mkString(" ")} else ${enumLit(e, entries.last._2.name)})"
    } else {
      val cases = entries.zipWithIndex.map { case ((v, s), i) =>
        if (i == entries.size - 1) s"when others => ${enumLit(e, s.name)}" else s"when $v => ${enumLit(e, s.name)}"
      }
      out += s"is (case Value is ${cases.mkString(", ")})"
    }
    out += s"with Pre => Is_$n (Value);"
    out += ""
    out ++= render(List(P(s"The number of a label of $n, as it is in the data")))
    out += s"function To_Integer (Value : $n) return $intT"
    if (chained) {
      val chain = entries.dropRight(1).zipWithIndex.map { case ((v, s), i) =>
        s"${if (i == 0) "if" else "elsif"} Value = ${enumLit(e, s.name)} then $v"
      }
      out += s"is (${chain.mkString(" ")} else ${entries.last._1});"
    } else {
      val cases2 = entries.map { case (v, s) => s"when ${enumLit(e, s.name)} => $v" }
      out += s"is (case Value is ${cases2.mkString(", ")});"
    }
    out.toList
  }

  // ------------------------------------------------------------------ members

  // ------------------------------------------------------------------ writing

  private def writeCtx(cs: ClassSpec, sc: Scope, path: List[String]): RC =
    RC("Unavailable_Stream", if (storesOrder(cs)) "This.Order" else "", sc, path, w = true)

  private def writeInt(dt: DataType, target: String, rc: RC): List[String] = dt match {
    case Int1Type(sg) => List(s"${KW}Write_${if (sg) "S1" else "U1"} (Target, W, $target);")
    case IntMultiType(sg, w, e) =>
      val nm = s"Write_${if (sg) "S" else "U"}${w.width}"
      e match {
        case Some(fe) => List(s"$KW$nm${fe.toSuffix} (Target, W, $target);")
        case None => List(s"$KW$nm (Target, W, ${orderOf(rc, dt)}, $target);")
      }
    case FloatMultiType(w, e) =>
      val nm = s"Write_U${w.width}"
      e match {
        case Some(fe) => List(s"$KW$nm${fe.toSuffix} (Target, W, $target);")
        case None => List(s"$KW$nm (Target, W, ${orderOf(rc, dt)}, $target);")
      }
    case BitsType1(be) =>
      List(s"${KW}Write_Bits_Int_${if (be == BigBitEndian) "Be" else "Le"} (Target, W, 1, (if $target then 1 else 0));")
    case BitsType(w, be) =>
      List(s"${KW}Write_Bits_Int_${if (be == BigBitEndian) "Be" else "Le"} (Target, W, $w, $target);")
    case EnumType(_, _, b) => writeInt(b, target, rc)
    case other => throw new AdaUnsupported(s"type $other")
  }

  /**
    * Statements that write a field of bytes that is kept as the slice `target`, so that parsing what is written
    * gives the same slice again.
    */
  private def writeBytes(bt: BytesType, target: String, rc: RC): List[String] = {
    val src = s"Buffer ($target.First .. $target.Last)"
    val none = "(1 .. 0 => 0)"
    def single(term: Seq[Byte]): Int =
      if (term.size != 1) throw new AdaUnsupported("a terminator of more than one byte") else unsignedByte(term.head)
    bt match {
      case _ if multiTerm(bt) => writeBytesMulti(bt, target, rc)
      case BytesLimitType(_, None, _, None, _) => List(s"${KW}Write_Bytes (Target, W, $src);")
      case BytesLimitType(size, term, include, pad, _) =>
        val padByte = pad.getOrElse(single(term.get))
        term.foreach(single)
        val t = T(size, rc, "Size")
        val sz = sizeCode(t)
        val body =
          if (term.isDefined && pad.isDefined && !include && padByte != single(term.get) && !(t.isLiteral && t.lo == 0))
            // padding is stripped before the terminator is looked for: the terminator has to be written
            { opTypes += "Length"; List(s"${KW}Write_Bytes (Target, W, $src);", s"if ${KT}Size ($target) < $sz then",
              s"   ${KW}Write_U1 (Target, W, ${single(term.get)});",
              s"   ${KW}Write_Padded (Target, W, $none, $sz - ${KT}Size ($target) - 1, $padByte);", "end if;") }
          else List(s"${KW}Write_Padded (Target, W, $src, $sz, $padByte);")
        guarded(t.guards, body, rc)
      case BytesEosType(term, include, pad, _) =>
        term.foreach(single)
        List(s"${KW}Write_Bytes (Target, W, $src);") ++
          (if (term.isDefined && !include) {
             opTypes += "Length"
             List(s"if ${KW}Remaining (W) > 0 then", s"   ${KW}Write_U1 (Target, W, ${single(term.get)});", "end if;")
           } else Nil) ++
          pad.toList.map(p => s"${KW}Write_Padded (Target, W, $none, ${KW}Remaining (W), $p);")
      case BytesTerminatedType(term, include, consume, eosError, _) =>
        val t = single(term)
        if (include && !consume) throw new AdaUnsupported("a terminator that is included but not consumed")
        if (!include && consume && eosError) List(s"${KW}Write_Bytes_Term (Target, W, $src, $t);")
        else if (!include && consume) {
          opTypes += "Length"
          List(s"${KW}Write_Bytes (Target, W, $src);", s"if ${KW}Remaining (W) > 0 then", s"   ${KW}Write_U1 (Target, W, $t);", "end if;")
        }
        else if (!include) List(s"${KW}Write_Bytes (Target, W, $src);") ++ writeTermLeft(t, eosError)
        else List(s"${KW}Write_Bytes (Target, W, $src);")
      case other => throw new AdaUnsupported(s"bytes $other")
    }
  }

  /** Whether the terminator of the bytes is of more than one byte: that of a string in UTF-16 or UTF-32 */
  private def multiTerm(bt: BytesType): Boolean = bt match {
    case BytesLimitType(_, Some(t), _, _, _) => t.size > 1
    case BytesEosType(Some(t), _, _, _) => t.size > 1
    case BytesTerminatedType(t, _, _, _, _) => t.size > 1
    case _ => false
  }

  /**
    * Statements that write a field of bytes with a terminator of several bytes, so that parsing what is written gives
    * the same slice again. The bytes up to the terminator are read in units as long as the terminator (`Read_Bytes_Term_Multi`,
    * `Terminate_At_Multi`): a value that was read with a terminator is a whole number of units, none of which is the
    * terminator, and the terminator follows it. A value that was read without one (`eos-error: false` at the end of the
    * stream, a `size` that is full, padding that was stripped) is not followed by the terminator, as it may not be a whole
    * number of units, or there is no room for all of it: a part of it would be read as a part of the value. Where the
    * terminator is missing in the output, the writer has no room for it, as the stream of the input had none.
    * What follows the terminator in a field with a `size` is not read, unless it is the padding that is stripped before the
    * terminator is looked for (not if it is the last byte of the terminator, `postBytes`): the padding byte, or the last
    * byte of the terminator, fills the rest.
    */
  private def writeBytesMulti(bt: BytesType, target: String, rc: RC): List[String] = {
    val src = s"Buffer ($target.First .. $target.Last)"
    val none = "(1 .. 0 => 0)"
    val k = s"${KT}Size ($target)"
    opTypes += "Length"
    def lit(t: Seq[Byte]) = bytesLiteral(t.map(unsignedByte))
    def termWrite(srcx: String, t: Seq[Byte]): List[String] =
      List(s"${KW}Write_Bytes_Term_Multi (Target, W, $srcx, ${lit(t)});")
    // the value and the terminator if the value reads back with it and the writer has room for all of it, else the value
    def withTerm(t: Seq[Byte], room: String, terminated: List[String]): List[String] = {
      val n = t.size
      List(s"if $k mod $n = 0 and then $room >= $n and then $k <= $room - $n then") ++ ind(terminated) ++
        List("else", s"   ${KW}Write_Bytes (Target, W, $src);", "end if;")
    }
    bt match {
      case BytesTerminatedType(t, include, consume, eosError, _) =>
        if (include && !consume) throw new AdaUnsupported("a terminator that is included but not consumed")
        val n = t.size
        val write = termWrite(src, t)
        val back = List(s"if ${KW}OK (W) then", s"   ${KW}Seek (W, ${KW}Pos (W) - $n);", "end if;")
        if (include) List(s"${KW}Write_Bytes (Target, W, $src);")
        else if (consume && eosError) write
        else if (consume) withTerm(t, s"${KW}Remaining (W)", write)
        else if (eosError) write ++ back
        else withTerm(t, s"${KW}Remaining (W)", write ++ back)
      case BytesEosType(Some(t), include, pad, _) =>
        (if (include) List(s"${KW}Write_Bytes (Target, W, $src);")
         else withTerm(t, s"${KW}Remaining (W)", termWrite(src, t))) ++
          pad.toList.map(p => s"${KW}Write_Padded (Target, W, $none, ${KW}Remaining (W), $p);")
      case BytesLimitType(size, Some(t), include, pad, _) =>
        val n = t.size
        val fill = pad.getOrElse(unsignedByte(t.last))
        val sz = T(size, rc, "Size")
        val code = sizeCode(sz)
        val padded = List(s"${KW}Write_Padded (Target, W, $src, $code, $fill);")
        val body =
          if (include || (sz.isLiteral && sz.lo < n)) padded
          else {
            val fits =
              if (sz.isLiteral) s"$k mod $n = 0 and then $k <= ${sz.lo - n}"
              else s"$k mod $n = 0 and then $k <= $code and then $code - $k >= $n"
            List(s"if $fits then") ++ ind(termWrite(src, t)) ++ List(
              s"   ${KW}Write_Padded (Target, W, $none, $code - $k - $n, $fill);", "else") ++ ind(padded) ++ List("end if;")
          }
        guarded(sz.guards, body, rc)
      case other => throw new AdaUnsupported(s"bytes $other")
    }
  }

  /** The terminator of a field with `consume: false`: it is written and the writer goes back to it, so that the next
    * field writes over it, as it reads it again, and it is in the output if there is no next field. With
    * `eos-error: false` the field may have ended at the end of the stream, so it is written only if there is room. */
  private def writeTermLeft(t: Any, eosError: Boolean): List[String] = {
    opTypes += "Length"
    val back = List(s"if ${KW}OK (W) then", s"   ${KW}Seek (W, ${KW}Pos (W) - 1);", "end if;")
    if (eosError) List(s"${KW}Write_U1 (Target, W, $t);") ++ back
    else List(s"if ${KW}Remaining (W) > 0 then", s"   ${KW}Write_U1 (Target, W, $t);") ++ ind(back) ++ List("end if;")
  }

  /** The call of `Write` of the type of a field kept as `target` */
  private def writeCall(callee: ClassSpec, target: String, writer: String, op: String = "Write"): String = {
    // an opaque type has no `Write`: the bytes that it was parsed from are written again
    if (callee.meta.isOpaque) {
      val sp = writeSpan.getOrElse(throw new AdaUnsupported(
        s"`--read-write` for the opaque type `${callee.nameAsStr}` where it is a case of a `switch-on` or an element of a repetition: " +
          "its bytes are kept for a field of its own only"))
      return s"${KW}Write_Bytes (Target, $writer, Buffer ($sp.First .. $sp.Last));"
    }
    val buf = if (hasBelongs(callee)) "Buffer, " else ""
    val d = writeDepthArg(provider.nowClass, callee, writeCosted)
    if (deferredWrite(callee) && classFile(callee) == classFile(provider.nowClass))
      throw new AdaUnsupported(s"`--read-write` for a field of the type ${callee.nameAsStr}, which is written late since the types contain each other, where its type is chosen by a value or cut from bytes")
    val name = if (deferredWrite(callee)) writeCalleeName(callee, false) else qualOf(callee) + op
    val di = if (op == "Write_Instances") instDepthArg(provider.nowClass, callee) else ""
    val call = s"$name ($target, ${buf}Target, $writer${d.map(", " + _).mkString}$di);"
    // the value of a field that `Valid` of the type says is checked; any other value is checked here
    if (hasSetters(callee) && !w3Plain) s"if ${qualOf(callee)}Check ($target) then $call else ${KW}Fail (W, ${KT}Validation_Expr); end if;"
    else call
  }

  /** The value that is being written is a field of the type that `Valid` says is checked (its type has setters) */
  private var w3Plain = false

  /** The component that holds the span of the bytes of the opaque type of the field that is being written */
  private var writeSpan: Option[String] = None

  /** The slice of the bytes that the field that is being written was cut out as, where `Parse` kept it */
  private var writeCut: Option[String] = None

  /**
    * A value of a type that is cut from bytes at a terminator or padding. The cut can hold bytes that the type does not
    * read: the type is written into a writer over just the bytes of the cut, and what it leaves of them is written as it
    * was in the input. The terminator and the padding follow as for bytes.
    */
  private def writeCutValue(callee: ClassSpec, target: String, bt: BytesType, rc: RC): List[String] = {
    def single(term: Seq[Byte]): Int =
      if (term.size != 1) throw new AdaUnsupported("a terminator of more than one byte") else unsignedByte(term.head)
    val opaque = callee.meta.isOpaque
    val cut = (if (opaque) writeSpan else writeCut).getOrElse(throw new AdaUnsupported(
      s"`--read-write` for the type `${callee.nameAsStr}`, cut from bytes at a terminator or padding, where it is a case of a `switch-on` that is repeated, or an opaque type that is a case of a `switch-on`: " +
        "the bytes of the cut are not kept"))
    val none = "(1 .. 0 => 0)"
    val k = s"${KT}Size ($cut)"
    opTypes += "Length"
    val value: List[String] =
      if (opaque) List(writeCall(callee, target, "W"))
      else {
        val sub = rc.scope.fresh("Sub")
        rc.scope.decls += s"$sub : ${KW}Writer;"
        List(s"${KW}Subwriter (Target, W, $k, $sub);", writeCall(callee, target, sub),
          s"${KW}Write_Bytes (Target, $sub, Buffer ($cut.First + ${KW}Pos ($sub) .. $cut.Last));", s"${KW}Join (W, $sub);")
      }
    bt match {
      case BytesTerminatedType(term, include, consume, eosError, _) =>
        val t = single(term)
        if (include && !consume) throw new AdaUnsupported("a terminator that is included but not consumed")
        value ++
          (if (!include && consume && eosError) List(s"${KW}Write_U1 (Target, W, $t);")
           else if (!include && consume) List(s"if ${KW}Remaining (W) > 0 then", s"   ${KW}Write_U1 (Target, W, $t);", "end if;")
           else if (!include) writeTermLeft(t, eosError)
           else Nil)
      case BytesLimitType(size, term, include, pad, _) =>
        val padByte = pad.getOrElse(single(term.get))
        term.foreach(single)
        val t = T(size, rc, "Size")
        val sz = sizeCode(t)
        val fill =
          if (term.isDefined && pad.isDefined && !include && padByte != single(term.get) && !(t.isLiteral && t.lo == 0))
            // padding is stripped before the terminator is looked for: the terminator has to be written
            List(s"if $k < $sz then", s"   ${KW}Write_U1 (Target, W, ${single(term.get)});",
              s"   ${KW}Write_Padded (Target, W, $none, $sz - $k - 1, $padByte);", "end if;")
          else
            List(s"if $k <= $sz then", s"   ${KW}Write_Padded (Target, W, $none, $sz - $k, $padByte);", "else",
              s"   ${KW}Fail (W, ${KT}Validation_Greater_Than);", "end if;")
        guarded(t.guards, value ++ fill, rc)
      case BytesEosType(term, include, pad, _) =>
        term.foreach(single)
        value ++
          (if (term.isDefined && !include) List(s"if ${KW}Remaining (W) > 0 then", s"   ${KW}Write_U1 (Target, W, ${single(term.get)});", "end if;") else Nil) ++
          pad.toList.map(p => s"${KW}Write_Padded (Target, W, $none, ${KW}Remaining (W), $p);")
      case other => throw new AdaUnsupported(s"bytes $other")
    }
  }

  /** The use of the type that is being written costs a level of `Depth` (an element of a repetition) */
  private var writeCosted = false

  private def writeValue(dt: DataType, target: String, rc: RC): List[String] = withPath(rc.path) {
    dt match {
      // the instances that read `_root._io`, of the values under the value, whatever stream they lie in
      case ut: UserType if wmode == 3 =>
        val processed = ut match { case fb: UserTypeFromBytes => fb.process.isDefined; case _ => false }
        if (!processed && needsRoot(ut.classSpec.get)) List(rootCall(ut.classSpec.get, target)) else Nil
      case _ if wmode == 3 => Nil
      // the instances of the values that lie in the stream of the type, written after all of its `seq`
      case ut: UserTypeInstream if wmode == 2 =>
        val c = ut.classSpec.get
        if (bearing(c)) List(writeCall(c, target, "W", "Write_Instances")) else Nil
      case _ if wmode == 2 => Nil
      case ut: UserTypeInstream if wmode == 1 && bearing(ut.classSpec.get) =>
        List(writeCall(ut.classSpec.get, target, "W", "Write_Seq"))
      case _: IntType | _: EnumType | _: FloatType | _: BooleanType => writeInt(dt, target, rc)
      case bt: BytesType => writeBytes(bt, target, rc)
      case StrFromBytesType(bt, _, _) => writeBytes(bt, target, rc)
      case ut: UserTypeInstream => List(writeCall(ut.classSpec.get, target, "W"))
      case ut: UserTypeFromBytes =>
        val callee = ut.classSpec.get
        ut.bytes match {
          case BytesLimitType(size, None, false, None, None) =>
            val t = T(size, rc, "Size")
            val sub = rc.scope.fresh("Sub")
            rc.scope.decls += s"$sub : ${KW}Writer;"
            guarded(t.guards,
              List(s"${KW}Subwriter (Target, W, ${sizeCode(t)}, $sub);", writeCall(callee, target, sub), s"${KW}Join (W, $sub);"), rc)
          case BytesEosType(None, false, None, None) => List(writeCall(callee, target, "W"))
          case bt => writeCutValue(callee, target, bt, rc)
        }
      case other => throw new AdaUnsupported(s"type $other")
    }
  }

  private def genWriteAttr(cs: ClassSpec, a: AttrSpec, first: Boolean, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    // a type of another description that writes instances cannot be written where the instances would be replaced by the
    // fields that follow in the stream: its own compilation cannot know that use
    ((if (!capable(cs) || shareUnsafe.contains(cs.nameAsStr)) streamCallees(a) else Nil) ++ eosCallees(a))
      .filter(c => classFile(c) != classFile(cs) && bearing(c)).headOption.foreach { c =>
        throw new AdaUnsupported(s"`--read-write` for a field of the type `${c.nameAsStr}` of another description, which writes parse instances, in a type that is written late or as the rest of a stream (`size-eos`): the instances would be written before the fields that follow in the stream")
      }
    def wrapIf(stmts: List[String]): List[String] =
      if (!hasCond(a)) stmts else List(s"if This.${hasNm(bs)} then") ++ ind(stmts) ++ List("end if;")
    val selfField = a.cond.repeat == NoRepeat && (a.dataType match { case u: UserType => u.classSpec.exists(_ eq cs); case _ => false })
    // the bytes of a field with `process` are written as they are in the input, so the nested value is not needed
    val processed = AdaTranslator.hasProcess(a.dataType) && !(a.cond.repeat != NoRepeat && isLate(cs, a))
    if (!processed && (selfField || deferredAttr(cs, a))) {
      genWriteLate(cs, a, o, rc)
      return
    }
    val align =
      if (first && alignedTypes.contains(cs) && a.cond.repeat == NoRepeat && (a.dataType match {
            case _: BitsType | _: BitsType1 => true
            case EnumType(_, _, _: BitsType) => true
            case _ => false
          })) List(s"${KW}Align_To_Byte (W);")
      else Nil
    val stmts: List[String] =
      if (isContents(a)) {
        if (hasCond(a)) throw new AdaUnsupported("`contents` with a condition")
        List(s"${KW}Write_Bytes (Target, W, ${bs}_Expected);")
      } else if (AdaTranslator.hasProcess(a.dataType)) {
        // the elements of a repeated field are the bytes of the input, which are written as they are
        if (a.cond.repeat != NoRepeat) {
          o.write ++= wrapIf(writeRepeat(cs, a, nm, bs, rc, Some(rawTypeOf(a.dataType))))
          return
        }
        // a field that is parsed late keeps the processed bytes as ${bs}_Raw
        val rawNm = if (isConverted(cs, a)) s"${bs}_Raw" else nm
        wrapIf(a.dataType match {
          case b: BytesType => writeBytes(b, s"This.$rawNm", rc)
          case ut: UserTypeFromBytes => writeBytes(ut.bytes, s"This.$rawNm", rc)
          case _ => throw new AdaUnsupported("`process` on a string")
        })
      } else
        a.cond.repeat match {
          case NoRepeat =>
            a.dataType match {
              case st: SwitchType =>
                writeCut = Some(s"This.${bs}_Raw")
                try wrapIf(writeSwitch(cs, a, st, nm, bs, rc)) finally writeCut = None
              case dt =>
                writeSpan = Some(s"This.${bs}_Span")
                writeCut = Some(s"This.${bs}_Raw")
                w3Plain = true
                try wrapIf(writeValue(dt, s"This.$nm", rc)) finally { writeSpan = None; writeCut = None; w3Plain = false }
            }
          case _ => wrapIf(writeRepeat(cs, a, nm, bs, rc))
        }
    o.write ++= align ++ stmts
    if (o.write.exists(_.contains("Unavailable_Stream"))) throw new AdaUnsupported("`_io` in an expression of a field that is written")
  }

  /**
    * What the statements of `Write` that are being generated are for: 0 the whole value, 1 the fields of a type whose
    * instances are written after the fields of its stream (`Write_Seq`), 2 those instances of the values that lie in the
    * stream of the type (`Write_Instances`), 3 the instances that read `_root._io`, of all the values under the value
    * (`Write_Root_Instances`).
    */
  private var wmode = 0

  /** The types that a field is written with in the stream of its own type: the writer of the type is the writer of the field */
  private def streamCallees(a: AttrLikeSpec): List[ClassSpec] = {
    def ofType(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserTypeInstream => ut.classSpec.toList.filterNot(_.meta.isOpaque)
      case st: SwitchType => st.cases.values.toList.flatMap(ofType)
      case _ => Nil
    }
    if (AdaTranslator.hasProcess(a.dataType)) Nil else ofType(a.dataType)
  }

  /** The types of a field that is written as the rest of the stream of its type (`size-eos`) */
  private def eosCallees(a: AttrLikeSpec): List[ClassSpec] = {
    def ofType(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserTypeFromBytes =>
        ut.bytes match {
          case BytesEosType(None, false, None, None) => ut.classSpec.toList.filterNot(_.meta.isOpaque)
          case _ => Nil
        }
      case st: SwitchType => st.cases.values.toList.flatMap(ofType)
      case _ => Nil
    }
    if (AdaTranslator.hasProcess(a.dataType)) Nil else ofType(a.dataType)
  }

  /** `Write` of the field is made by the operations that handle types that contain each other (`genWriteLate`) */
  private def lateRoute(cs: ClassSpec, a: AttrSpec): Boolean = {
    val selfField = a.cond.repeat == NoRepeat && (a.dataType match { case u: UserType => u.classSpec.exists(_ eq cs); case _ => false })
    val processed = AdaTranslator.hasProcess(a.dataType) && !(a.cond.repeat != NoRepeat && isLate(cs, a))
    !processed && (selfField || deferredAttr(cs, a))
  }

  /**
    * `Write` of the type is a procedure of its package that can be split into the fields and the instances. A type
    * that contains itself only in a parse instance that `Parse` does not read is one: its fields are written as those
    * of any type, and `Write_Instances` calls itself for the value of the instance.
    */
  private def capable(cs: ClassSpec): Boolean =
    !cs.meta.isOpaque && !deferredWrite(cs) && !parseRecurses(cs) && !cs.seq.exists(a => lateRoute(cs, a))

  /**
    * The types of a description whose instances `Write` does not write because the stream of the type goes on after the
    * value, where the writer of the type is not one that writes the instances after all of the fields of the stream: the
    * type of a field of a type that is written late or contains itself, the type of a field that is written as the rest
    * of the stream (`size-eos`: the positions count from the start of the field, and the writer does not know the
    * extent of it), and the types in the stream of such a type. A type of another description is not marked, as its
    * own compilation cannot know its uses; its uses are checked where they are made.
    */
  private lazy val shareUnsafe: Set[String] = {
    val out = mutable.Set[String]()
    def mark(o: ClassSpec, c: ClassSpec): Boolean = classFile(o) == classFile(c) && out.add(c.nameAsStr)
    allClasses.foreach { o =>
      o.seq.foreach { a =>
        eosCallees(a).foreach(c => mark(o, c))
        if (!capable(o)) streamCallees(a).foreach(c => mark(o, c))
      }
    }
    var changed = true
    while (changed) {
      changed = false
      allClasses.filter(o => out.contains(o.nameAsStr)).foreach { o =>
        o.seq.foreach(a => streamCallees(a).foreach(c => if (mark(o, c)) changed = true))
      }
    }
    out.toSet
  }

  /**
    * `Write` that leaves an instance out gives an output without the bytes that only the instance reads, and nothing
    * says so (measured on the gallery: `network/hccap`, `game/quake_pak` and `archive/mozilla_mar` were written with
    * zeros where the data of the file is). A description with such an instance is rejected with `--read-write`.
    */
  private def checkWrittenInstances(): Unit =
    // the types of imported descriptions too: `Write` of this description would call theirs, which is not generated
    allClasses.filterNot(_.meta.isOpaque).foreach { c =>
      c.instances.values.foreach {
        case p: ParseInstanceSpec =>
          // an instance that the `seq` needs has its own message, where `Write` of the type is generated
          if (!isKept(c, p)) instanceNotWritten(c, p).foreach { why =>
            fail(p.path, s"`Write` of a type with the parse instance `${idRaw(p.id)}`: $why, so it is not written, and the bytes that only the instance reads would be missing in the output")
          }
        case _ =>
      }
    }

  /** The parse instances of the type that `Write` writes */
  private def writtenInstances(cs: ClassSpec): List[ParseInstanceSpec] =
    cs.instances.values.collect { case p: ParseInstanceSpec if ioOf(p).isEmpty && instanceNotWritten(cs, p).isEmpty => p }.toList

  /**
    * A value of the type can write bytes that it does not read (the bytes after the terminator of a string with a size,
    * the rest of a window that the value inside does not use, bits that no field reads). Written from its value, such
    * an instance that lies over the bytes that another instance reads would replace them, and the output would parse to
    * another value. A parse instance that `Parse` does not keep is written from the bytes of the input instead, which
    * cannot disagree; one that `Parse` keeps is written from its value, and so only where its type is not one of these.
    */
  private def typeFiller(dt: DataType): Boolean = dt match {
    case EnumType(_, _, _: BitsType) | _: BitsType | _: BitsType1 => true
    case _: IntType | _: EnumType | _: FloatType | _: BooleanType => false
    case BytesLimitType(_, term, _, _, _) => term.isDefined
    case BytesEosType(term, _, _, _) => term.isDefined
    case _: BytesType => false
    case StrFromBytesType(bt, _, _) => typeFiller(bt)
    case ut: UserTypeInstream => !plainType(ut.classSpec.get)
    case _ => true
  }

  private val plainMemo = mutable.Map[String, Boolean]()

  /** Nothing that `Write` of the type writes is a byte that the value does not read, and it writes no instances */
  private def plainType(cs: ClassSpec): Boolean = plainMemo.get(cs.nameAsStr) match {
    case Some(v) => v
    case None =>
      plainMemo(cs.nameAsStr) = false
      val v = !cs.meta.isOpaque && !cs.instances.values.exists(_.isInstanceOf[ParseInstanceSpec]) &&
        cs.seq.forall(a => !AdaTranslator.hasProcess(a.dataType) && !typeFillerAttr(a.dataType))
      plainMemo(cs.nameAsStr) = v
      v
  }

  private def typeFillerAttr(dt: DataType): Boolean = dt match {
    case st: SwitchType => st.cases.values.exists(typeFillerAttr)
    case _ => typeFiller(dt)
  }

  private val bearingMemo = mutable.Map[String, Boolean]()

  /**
    * `Write` of the type writes instances after all the fields of the stream that it is written into: it has parse
    * instances that it writes, or it has a field, in its own stream, of a type that is so. Its operations are then
    * `Write_Seq`, `Write_Instances` and `Write`.
    */
  private def bearing(cs: ClassSpec): Boolean = config.readWrite && bearingMemo.getOrElseUpdate(cs.nameAsStr,
    capable(cs) && !shareUnsafe.contains(cs.nameAsStr) &&
      (writtenInstances(cs).nonEmpty || cs.seq.exists(a => streamCallees(a).exists(bearing))))

  /**
    * The statements of `Write_Instances` for a field whose type, in the stream of its type, has instances to write: the
    * values of the field are gone over as for `Write`, and each calls `Write_Instances` of its type.
    */
  private def genWriteInstancesOf(cs: ClassSpec, a: AttrSpec, o: Out, rc: RC, root: Boolean = false): Unit = {
    val dest = if (root) o.writeRoot else o.writeInst
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val stmts: List[String] = a.cond.repeat match {
      case NoRepeat =>
        a.dataType match {
          case st: SwitchType => writeSwitch(cs, a, st, nm, bs, rc)
          case dt =>
            w3Plain = true
            try writeValue(dt, s"This.$nm", rc) finally w3Plain = false
        }
      case _ => writeRepeat(cs, a, nm, bs, rc)
    }
    if (stmts.nonEmpty) dest ++= (if (hasCond(a)) List(s"if This.${hasNm(bs)} then") ++ ind(stmts) ++ List("end if;") else stmts)
    if (dest.exists(_.contains("Unavailable_Stream"))) throw new AdaUnsupported("`_io` in an expression of a field that is written")
  }

  /**
    * `Write` of the parse instances of a type, after the fields of the stream: each is written at its `pos`, in the
    * writer of the type (the stream of the type, as `Parse` read it), and the writer goes back to where it was. The
    * value of an instance that `Parse` keeps is written from `This`; any other is parsed again from `Buffer`, as its
    * procedure does, and the bytes of `Buffer` that the parse passed over are written, so that the output holds the
    * bytes of the input at that position whatever the value does not read. If that parse fails, so does the writer. The
    * bytes between what was written and the position are zeros (`Kaitai.Writers.Seek_Zeroed`); an instance that
    * overlaps what was written replaces it. They are the statements of `Write_Instances`, after those that write the
    * instances of the values in the stream of the type.
    */
  private def genWriteInstances(cs: ClassSpec, o: Out): Unit = {
    val insts = cs.instances.values.collect { case p: ParseInstanceSpec => p }.toList
    // a parse instance that the `seq` needs has to be written, for what is written to agree with what was computed from it
    insts.foreach { p =>
      if (isKept(cs, p)) instanceNotWritten(cs, p).foreach { why =>
        fail(p.path, s"`Write` of a type whose `seq` needs the parse instance `${idRaw(p.id)}`: $why, so it is not written, and what is written would not agree with the count, size or condition that was computed from it")
      }
    }
    val written = writtenInstances(cs)
    if (written.isEmpty) return
    // the value of an instance that `Parse` keeps cannot be written from the bytes of the input, and where it can write
    // bytes that it does not read, it would replace the bytes that another instance reads
    written.filter(p => isKept(cs, p) && typeFillerAttr(p.dataType)).foreach { p =>
      fail(p.path, s"`Write` of the parse instance `${idRaw(p.id)}`, which the `seq` needs: its type writes bytes that it does not read (padding, bytes after a terminator, the rest of a window, unused bits), which could replace the bytes that another instance reads")
    }
    val back = o.wscope2.fresh("Back")
    o.wscope2.decls += s"$back : ${KT}Length;"
    wmode = 0
    // the instances that are written from their values come first, and then those that are written from the input
    val (keptInsts, spanInsts) = written.partition(p => isKept(cs, p))
    // after each instance the proof is told what the postcondition says, so that it does not have to find it in all of the
    // statements before it (as `Parse` does with `S_Entry`)
    val entry = o.wscope2.fresh("W_Entry")
    val own = (keptInsts ++ spanInsts).flatMap { p =>
      val st = guard(p.path)(writeInstance(cs, p, o, back))
      if (st.isEmpty) st
      else st :+ s"pragma Assert (${KW}Is_Valid (W, Target) and then ${KW}Same_Window ($entry, W));"
    }
    if (own.nonEmpty) {
      o.wscope2.decls ++= List("pragma Assertion_Policy (Ghost => Ignore, Assert => Ignore);", s"$entry : constant ${KW}Writer := W with Ghost;")
      val before = o.writeInst.toList
      o.writeInst.clear()
      o.writeInst ++= List(s"$back := ${KW}Pos (W);") ++ before ++ own ++ List(s"${KW}Seek (W, $back);")
    }
  }

  /**
    * Why `Write` does not write the parse instance, where it is a kind of instance that it does not write yet; empty
    * if it does. The values of such instances are not in the output, as before `Write` wrote instances at all.
    */
  def instanceNotWritten(cs: ClassSpec, p: ParseInstanceSpec): Option[String] = {
    val kept = isKept(cs, p)
    if (ioOf(p).exists(isRootIoExpr) && !rootWritable(cs, p))
      Some("it reads the stream of the top-level value (`io: _root._io`) where the pass that writes such instances does not reach it")
    else if (winOf(cs, p).isDefined && !rootWritable(cs, p))
      Some("it reads the window of a field (`io`) where the pass that writes such instances does not reach it")
    else if (ioOf(p).isDefined && !rootWritable(cs, p)) Some("it has an `io` other than the stream of its type")
    else if (!capable(cs) || isLate(cs, p) || isConverted(cs, p)) Some("its type contains itself or is part of a cycle of types")
    else if (shareUnsafe.contains(cs.nameAsStr))
      Some("its type is used in the stream of a type that contains itself or is part of a cycle of types, or as the rest of a stream (`size-eos`), where the writer cannot write the instances after the fields of the stream")
    // an instance whose type contains the type that has it is written as any other: `Write_Instances` calls itself
    // for its value, and the calls end, since the value of an instance is parsed with one level of nesting less than
    // the value that has it (`Depth`), and is not parsed where no level is left
    else if (p.pos.exists(mentionsIoPos) && !kept) Some("its position depends on `_io.pos` or `_io.eof`")
    else if (p.pos.exists(mentionsIo) && !hasIo(cs) && !(kept && keptAt(cs, p))) Some("its position uses `_io.size`, and the type keeps no stream")
    else None
  }

  /** The classes that a value of the data type holds */
  private def dataClasses(dt: DataType): List[ClassSpec] = dt match {
    case ut: UserType => ut.classSpec.toList
    case st: SwitchType => st.cases.values.toList.flatMap(dataClasses)
    case _ => Nil
  }

  /** The fields and the parse instances of a type */
  private def members(c: ClassSpec): List[AttrLikeSpec] =
    c.seq ++ c.instances.values.collect { case p: ParseInstanceSpec => p }

  /**
    * The types that have a parse instance that reads `_root._io` where that is not the stream of the type (a type under
    * the top-level type), and the types that hold a value of such a type in a field or a parse instance
    */
  private lazy val needsRootSet: Set[String] = {
    val local = allClasses.filter(c => !c.meta.isOpaque && classFile(c) == classFile(topClass))
    var s = local.filter(c => c.instances.values.exists { case p: ParseInstanceSpec => passIo(c, p); case _ => false }).map(_.nameAsStr).toSet
    var changed = true
    while (changed) {
      val more = local.filter(c => !s.contains(c.nameAsStr) && members(c).exists(m => dataClasses(m.dataType).exists(d => s.contains(d.nameAsStr))))
      changed = more.nonEmpty
      s ++= more.map(_.nameAsStr)
    }
    s
  }

  /** `Write_Root_Instances` of the type has something to write, in the value or under it */
  private def needsRoot(c: ClassSpec): Boolean = config.readWrite && needsRootSet.contains(c.nameAsStr)

  /** `Write_Root_Instances` of the type goes into the values of the member, to write the instances under them */
  private def rootEdge(o: ClassSpec, m: AttrLikeSpec): Boolean = capable(o) && !AdaTranslator.hasProcess(m.dataType) && (m match {
    case p: ParseInstanceSpec =>
      p.cond.repeat == NoRepeat && p.pos.isDefined && !p.dataType.isInstanceOf[SwitchType] && (ioOf(p).isEmpty || passIo(o, p)) &&
        (!isKept(o, p) || ioOf(p).isEmpty)
    case _ => true
  })

  /**
    * The types that `Write_Root_Instances` does not reach everywhere they are used: a value of the type, or of a type
    * that holds it, is in a member that the pass does not go into (a field with `process`, a repeated parse instance,
    * a member of a type that contains itself). An instance that reads `_root._io` in such a type is not written.
    */
  private lazy val rootBlocked: Set[String] = {
    val out = mutable.Set[String]()
    allClasses.filterNot(_.meta.isOpaque).foreach { o =>
      members(o).foreach(m => if (!rootEdge(o, m)) dataClasses(m.dataType).filter(d => needsRootSet.contains(d.nameAsStr)).foreach(d => out += d.nameAsStr))
    }
    var changed = true
    while (changed) {
      changed = false
      allClasses.filter(o => out.contains(o.nameAsStr)).foreach { o =>
        members(o).foreach(m => dataClasses(m.dataType).foreach(d => if (out.add(d.nameAsStr)) changed = true))
      }
    }
    out.toSet
  }

  /**
    * `Write` of the top-level type writes the parse instance, which reads `_root._io` in a type under the top-level
    * type: after everything else, `Write_Root_Instances` goes over all the values and writes each such instance at
    * its position in the writer of the top-level value, which is the root stream of the output.
    */
  private def rootWritable(cs: ClassSpec, p: ParseInstanceSpec): Boolean = {
    val root = rootOf(cs)
    config.readWrite && passIo(cs, p) && !isKept(cs, p) && !p.pos.exists(mentionsIo) &&
      classFile(cs) == classFile(topClass) && !rootBlocked.contains(cs.nameAsStr) && capable(root) && hasBelongs(root) &&
      !(p.cond.repeat != NoRepeat && dataClasses(p.dataType).exists(needsRoot))
  }

  /** The call of `Write_Root_Instances` of the type of a value */
  private def rootCall(callee: ClassSpec, target: String): String = {
    val top = rootFrom != null && (rootOf(rootFrom) eq rootFrom)
    val wins = rootWins(callee).map(w => (if (top) s"This.${w.component}" else w.param) + ", ").mkString
    s"${qualOf(callee)}Write_Root_Instances ($target, Buffer, ${wins}Target, W${instDepthArg(rootFrom, callee)});"
  }

  /**
    * The type reaches itself through the types of its fields and parse instances: `Write_Instances` and
    * `Write_Root_Instances`, which go into the values of instances that they parse again, call themselves then. They
    * have the parameter `Depth`, which a parse instance reduces by one, and write no instance where it is 0.
    */
  private def instDepth(c: ClassSpec): Boolean = config.readWrite && capable(c) && reachesByContent(c, c)

  private def instDepthPar(c: ClassSpec): String = if (instDepth(c)) "; Depth : Natural" else ""

  /** The call goes into the value of a parse instance that was parsed again, which costs a level */
  private var instCosted = false

  private def instDepthArg(caller: ClassSpec, callee: ClassSpec): String =
    if (!instDepth(callee)) ""
    else if (caller != null && instDepth(caller) && reachesByContent(callee, caller)) (if (instCosted) ", Depth - 1" else ", Depth")
    else ", " + (if (caller == null || classFile(callee) == classFile(caller)) "Max_Depth" else base(classFile(callee)) + ".Max_Depth")

  private def depthTag: List[String] =
    tag("param", "Depth", "How many levels of parse instances may be gone into below This. Where it is 0 and This has an instance whose value holds a value of this type again, W fails with Limit_Exceeded")

  /** The type whose `Write_Root_Instances` is being generated: its calls pass the windows of the root on */
  private var rootFrom: ClassSpec = null

  /** The window of a field that the parse instance reads (`io: x._io`, `io: _root.x._io`), where the model has it */
  private def winOf(cs: ClassSpec, p: ParseInstanceSpec): Option[Window] =
    ioOf(p).filterNot(isRootIoExpr).flatMap(e => windowIo(cs, e, checkLate = true).toOption)

  /** The parse instance reads another stream than that of its type, and one that `Write_Root_Instances` can write from */
  private def passIo(cs: ClassSpec, p: ParseInstanceSpec): Boolean = ioOf(p).exists(isRootIoExpr) || winOf(cs, p).isDefined

  /**
    * The windows of fields of the root that `Write_Root_Instances` of the type takes as arguments: those that its own
    * instances read, and those that the types of its members take. The top-level type has them in its record.
    */
  private lazy val rootWinMap: Map[String, List[Window]] = {
    val local = allClasses.filter(c => !c.meta.isOpaque && classFile(c) == classFile(topClass) && needsRootSet.contains(c.nameAsStr))
    val m = mutable.Map[String, Map[String, Window]]()
    local.foreach { c =>
      m(c.nameAsStr) = c.instances.values.collect { case p: ParseInstanceSpec => p }.flatMap(p => winOf(c, p)).filterNot(_.own)
        .map(w => w.param -> w).toMap
    }
    var changed = true
    while (changed) {
      changed = false
      local.foreach { c =>
        val more = members(c).flatMap(x => dataClasses(x.dataType)).flatMap(d => m.getOrElse(d.nameAsStr, Map.empty[String, Window]))
        val now = m(c.nameAsStr) ++ more
        if (now.size != m(c.nameAsStr).size) { m(c.nameAsStr) = now; changed = true }
      }
    }
    m.map { case (k, v) => k -> v.values.toList.sortBy(_.param) }.toMap
  }

  private def rootWins(c: ClassSpec): List[Window] =
    if (!config.readWrite || (rootOf(c) eq c)) Nil else rootWinMap.getOrElse(c.nameAsStr, Nil)

  /**
    * `Write_Root_Instances` of a type: the statements that go into the fields are there (`genWriteInstancesOf`); here
    * follow the parse instances. One that reads `_root._io` is parsed again from the whole of `Buffer` and the bytes
    * that it covers are written at its position in `W`; one of the stream of the type whose value holds such
    * instances is parsed again (or taken from `This`, if `Parse` keeps it) and its value is gone into.
    */
  private def genWriteRoot(cs: ClassSpec, o: Out): Unit = {
    if (!needsRoot(cs)) return
    rootFrom = cs
    val insts = cs.instances.values.collect { case p: ParseInstanceSpec => p }.toList
    val back = o.wscope3.fresh("Back")
    o.wscope3.decls += s"$back : ${KT}Length;"
    val entry = o.wscope3.fresh("W_Entry")
    val own = insts.flatMap { p =>
      val isRoot = passIo(cs, p)
      val inner = dataClasses(p.dataType).exists(needsRoot)
      val st: List[String] =
        if (isRoot && instanceNotWritten(cs, p).isEmpty) guard(p.path)(writeInstance(cs, p, o, back, pass = 1))
        else if (!isRoot && inner && rootEdge(cs, p) && isKept(cs, p)) {
          wmode = 3
          try guard(p.path)(writeValue(p.dataType, s"This.${plain(idRaw(p.id))}", writeCtx(cs, o.wscope3, p.path))) finally wmode = 0
        } else if (!isRoot && inner && rootEdge(cs, p) && instanceNotWritten(cs, p).isEmpty) guard(p.path)(writeInstance(cs, p, o, back, pass = 2))
        else Nil
      if (st.isEmpty) st
      else st :+ s"pragma Assert (${KW}Is_Valid (W, Target) and then ${KW}Same_Window ($entry, W));"
    }
    if (own.nonEmpty)
      o.wscope3.decls ++= List("pragma Assertion_Policy (Ghost => Ignore, Assert => Ignore);", s"$entry : constant ${KW}Writer := W with Ghost;")
    val before = o.writeRoot.toList
    o.writeRoot.clear()
    o.writeRoot ++= List(s"$back := ${KW}Pos (W);") ++ before ++ own ++ List(s"${KW}Seek (W, $back);")
  }

  /**
    * The statements that write a parse instance. `pass` 0: an instance of the stream of the type, in `Write_Instances`.
    * 1: an instance that reads `_root._io`, in `Write_Root_Instances`. 2: an instance of the stream of the type in
    * `Write_Root_Instances`, which is parsed again only to go into its value.
    */
  private def writeInstance(cs: ClassSpec, p: ParseInstanceSpec, o: Out, back: String, pass: Int = 0): List[String] = {
    instCosted = true
    val stmts = try writeInstance0(cs, p, o, back, pass) finally instCosted = false
    // a call that goes a level down is made only where a level is left
    stmts.flatMap { l =>
      if (l.contains(", Depth - 1)")) {
        val pad = l.takeWhile(_ == ' ')
        List(s"${pad}if Depth = 0 then", s"$pad   ${KW}Fail (W, ${KT}Limit_Exceeded);", s"${pad}else", "   " + l, s"${pad}end if;")
      } else List(l)
    }
  }

  private def writeInstance0(cs: ClassSpec, p: ParseInstanceSpec, o: Out, back: String, pass: Int): List[String] = {
    val wsc = if (pass == 0) o.wscope2 else o.wscope3
    val nm = plain(idRaw(p.id))
    val bs = base(idRaw(p.id))
    val k = idRaw(p.id)
    val dt = p.dataType
    if (p.pos.isEmpty) throw new AdaUnsupported(s"parse instance `$k` without `pos`")
    if (AdaTranslator.hasProcess(dt)) throw new AdaUnsupported(s"`Write` of the parse instance `$k` with `process`")
    dt match {
      case _: SwitchType => throw new AdaUnsupported(s"`Write` of the parse instance `$k`, whose type depends on a value")
      case ut: UserTypeFromBytes if cutKept(ut.bytes) =>
        throw new AdaUnsupported(s"`Write` of the parse instance `$k`, a type that is cut from bytes at a terminator or padding: the bytes of the cut are not kept")
      case _ =>
    }
    val kept = isKept(cs, p)
    val rcw = writeCtx(cs, wsc, p.path)
    // the stream that the procedure of the instance reads
    val win = winOf(cs, p)
    val src = win match {
      case Some(w) => s"${KS}Open (Buffer, ${if (w.own) s"This.${w.component}" else w.param})"
      case None => if (ioOf(p).exists(isRootIoExpr)) s"${KS}Open (Buffer)" else "This.Io"
    }
    val rcPos = rcw.copy(s = src)
    val atKept = kept && keptAt(cs, p)
    val repeated = p.cond.repeat != NoRepeat
    // an instance that `Parse` keeps with the position where it read it is written there; any other lies where its
    // `pos` says
    val seek: List[String] =
      if (atKept) List(s"${KW}Seek_Zeroed (Target, W, This.${nm}_At);")
      // the window of a field lies in the output where it lies in the input, and so does the instance in it: at the
      // place in the buffer where its procedure began to read
      else if (win.isDefined) List(s"${KW}Seek_Zeroed (Target, W, ${KS}Offset (Inst_Start, Buffer));")
      else {
        val posT = T(p.pos.get, rcPos, "Pos")
        if (posT.code.contains("Streams.Pos (") || posT.code.contains("Is_EOF ("))
          throw new AdaUnsupported(s"`Write` of the parse instance `$k` whose `pos` uses `_io.pos` or `_io.eof`")
        // an instance that can read nothing is not looked at by the other targets where `pos` is beyond the data: it
        // lies at the end of the stream (`Seek_Or_End` of its procedure)
        val clamp = !kept && (repeated || mayReadNothing(dt)) && !posObserved(p)
        val posCode =
          if (clamp) s"${KT}Length'Min (${sizeCode(posT)}, ${KS}Size ($src))" else sizeCode(posT)
        guarded(posT.guards, List(s"${KW}Seek_Zeroed (Target, W, $posCode);"), rcw)
      }
    val cond = if (p.cond.ifExpr.isDefined) s" and then ${hasNm(bs)} (This)" else ""
    // a position that is counted from the end of the stream (`_io.size`) is the same in the output only if the stream
    // is as long there: where the instance does not reach the end, zeros follow it up to the size of the input
    val toEnd = if (!atKept && p.pos.exists(mentionsIo)) List(s"${KW}Seek_Zeroed (Target, W, ${KS}Size ($src));") else Nil
    val outcome = wsc.fresh("Outcome")
    val body: List[String] =
      if (kept) {
        val value =
          if (repeated) List(s"${KW}Write_Bytes (Target, W, Buffer (This.$nm.First .. This.$nm.Last));")
          else writeValue(dt, s"This.$nm", rcw)
        seek ++ value
      } else if (repeated) {
        wsc.decls += s"$outcome : ${KT}Status_Kind;"
        opTypes += "Status_Kind"
        return List(s"if ${KW}OK (W)$cond then") ++ ind(writeRepeat(cs, p, nm, bs, rcw, None, Some((outcome, seek))) ++ toEnd) ++ List("end if;")
      } else {
        // the bytes of the input that the parse of the instance passes over, written where the instance lies
        val ir = instReads.getOrElse((cs.nameAsStr, k), throw new AdaUnsupported(s"`Write` of the parse instance `$k`"))
        val (resT, _) = storedType(dt, p.path)
        opTypes += "Status_Kind"
        val inner = dt match {
          case ut: UserType if pass != 0 && needsRoot(ut.classSpec.get) => List(rootCall(ut.classSpec.get, "Result"))
          case _ => Nil
        }
        if (pass == 2)
          return List(s"if ${KW}OK (W)$cond then") ++ ind(
            List("declare", s"   L : ${KS}Stream := $src;", s"   Result : $resT;") ++ ind(ir.decls) ++ List("begin") ++
              ind(ir.seek ++ ir.reads ++ List(s"if ${KS}Status (L) = ${KT}Success then") ++ ind(inner) ++
                List("else", s"   ${KW}Fail (W, ${KS}Status (L));", "end if;")) ++ List("end;")) ++ List("end if;")
        val nested = (dt match {
          case ut: UserTypeInstream if bearing(ut.classSpec.get) => List(writeCall(ut.classSpec.get, "Result", "W", "Write_Instances"))
          case _ => Nil
        }) ++ inner
        List("declare", s"   L : ${KS}Stream := $src;", s"   Inst_Start : ${KS}Stream;", s"   Inst_Span : ${KT}Slice;", s"   Result : $resT;") ++
          ind(ir.decls) ++ (if (nested.isEmpty) List("   pragma Warnings (Off, Result);") else Nil) ++ List("begin") ++
          ind((if (nested.isEmpty) List("""pragma Warnings (Off, "unused assignment");""") else Nil) ++
            ir.seek ++ List("Inst_Start := L;") ++ ir.reads ++
            (if (nested.isEmpty) List("""pragma Warnings (On, "unused assignment");""") else Nil)) ++
          ind(List(s"if ${KS}Status (L) = ${KT}Success then") ++ ind(nested ++ seek ++ List(
            s"Inst_Span := ${KS}Span (Buffer, Inst_Start, L);",
            s"${KW}Write_Bytes (Target, W, Buffer (Inst_Span.First .. Inst_Span.Last));")) ++
            List("else", s"   ${KW}Fail (W, ${KS}Status (L));", "end if;")) ++ List("end;")
      }
    List(s"if ${KW}OK (W)$cond then") ++ ind(body ++ toEnd) ++ List("end if;")
  }

  /** What the procedure of a parse instance does to read it: the move to its position, the reads, and the variables */
  private case class InstRead(seek: List[String], reads: List[String], decls: List[String])

  private val instReads = mutable.Map[(String, String), InstRead]()

  /** The parameters and variables of the operations that write, which a member of the type of the same name would hide */
  private def writeLocalClash(n: String): Boolean = {
    val l = n.toLowerCase
    Set("this", "buffer", "target", "w", "depth", "position", "element", "number", "read_at", "write_at", "cut", "cut_tmp", "cut_start").contains(l) ||
      l.matches("(sub|back|outcome|inst_result|inst_start|inst_span|inst_had|w_entry)(_[0-9]+)?")
  }

  /** The name of a subprogram of the type that the statements of `Write` call: qualified by the package where a variable of `Write` has the name */
  private def selfCall(cs: ClassSpec, n: String): String = if (writeLocalClash(n)) packageOf(cs) + "." + n else n

  /** A branch of a `case` has a statement: a variant of which `Write_Instances` writes nothing has `null` */
  private def nullIfEmpty(stmts: List[String]): List[String] = if (stmts.isEmpty) List("null;") else stmts

  private def writeSwitch(cs: ClassSpec, a: AttrSpec, st: SwitchType, nm: String, bs: String, rc: RC): List[String] = {
    val cases = st.cases.toList
    val elseCase = cases.find(_._1 == SwitchType.ELSE_CONST)
    if (cases.forall(c => isIntCase(c._2))) {
      val complete = completeBool(st)
      if (elseCase.isEmpty && !complete && hasCond(a)) throw new AdaUnsupported("a field with a condition whose type depends on a value and has no else case")
      if (cases.map(_._2).distinct.size != 1) return writeIntSwitch(st, nm, bs, rc)
      val write = writeValue(cases.head._2, s"This.$nm", rc)
      if (elseCase.isEmpty && !complete) List(s"if This.${hasNm(bs)} then") ++ ind(write) ++ List("end if;")
      else write
    } else {
      val variants = switchVariants(st)
      val branches = variants.flatMap { case (dt, n) =>
        List(s"when ${bs}_Is_$n =>") ++ ind(nullIfEmpty(writeValue(dt, s"This.$nm.$n", rc)))
      }
      List(s"case This.$nm.Kind is") ++ ind(branches ++ List(s"when ${bs}_Is_None =>", "   null;")) ++ List("end case;")
    }
  }

  /**
    * A field whose type is an integer of different kinds, chosen by a value: the component holds the widest of them. As
    * the other targets do, the `switch-on` is evaluated again from the values of the type, and the value is written with
    * the width, the sign and the byte order of the case that applies. A value that the case cannot hold is not what
    * `Parse` read, and `Write` fails with `Validation_Expr`.
    */
  private def writeIntSwitch(st: SwitchType, nm: String, bs: String, rc: RC): List[String] = {
    val adaT = KT + switchIntType(st)
    def branch(dt: DataType): List[String] = {
      if (narrowBits(dt).isDefined || dt.isInstanceOf[BitsType])
        throw new AdaUnsupported("a field whose type is an integer of different kinds, chosen by a value, with a bit field as a case")
      val own = intAda(dt)
      if (own == adaT) writeValue(dt, s"This.$nm", rc)
      else
        List(s"if This.$nm in $adaT ($own'First) .. $adaT ($own'Last) then") ++ ind(writeValue(dt, s"$own (This.$nm)", rc)) ++
          List("else", s"   ${KW}Fail (W, ${KT}Validation_Expr);", "end if;")
    }
    val branches: List[(Option[Ast.expr], List[String])] =
      st.cases.toList.map { case (k, dt) => (if (k == SwitchType.ELSE_CONST) None else Some(k), branch(dt)) }
    switchChoose(st, T(st.on, rc, "On"), rc, branches)
  }

  private def writeRepeat(cs: ClassSpec, a: AttrLikeSpec, nm: String, bs: String, rc: RC, dtOverride: Option[DataType] = None, inst: Option[(String, List[String])] = None): List[String] = {
    val dt = dtOverride.getOrElse(a.dataType)
    if (AdaTranslator.fixedElement(dt).isDefined)
      return List(s"${KW}Write_Bytes (Target, W, Buffer (This.$nm.First .. This.$nm.Last));")
    val switchOf: Option[SwitchType] = dt match { case st: SwitchType => Some(st); case _ => None }
    val (elT, elPkg) = dt match {
      case ut: UserType => (userPkg(ut) + ".T", qualOf(ut.classSpec.get))
      case _: SwitchType => (s"${bs}_Element", "")
      case _: BytesType | _: StrType => (KT + "Slice", "")
      case _: BitsType | _: BitsType1 | EnumType(_, _, _: BitsType) => (bitsElementType(bs, dt), "")
      case other => throw new AdaUnsupported(s"repetition of $other")
    }
    val swValid = switchOf.exists(st => switchVariants(st).exists(_._1.isInstanceOf[UserType]))
    val isSlice = !dt.isInstanceOf[UserType] && (switchOf.isEmpty || !swValid)
    val indexed = indexUsers.contains(a.path.mkString("/"))
    tr.indexCode = if (indexed) Some("Number") else None
    // an element that is cut from bytes: its cut is found again where it began, as `Parse` found it
    val cutBt: Option[BytesType] = dt match {
      case ut: UserTypeFromBytes if ut.process.isEmpty && cutKept(ut.bytes) => Some(ut.bytes)
      case _ => None
    }
    val savedMode = wmode
    // the elements of a parse instance are written as a whole from the input; only the instances of their values are written
    if (inst.isDefined) wmode = 2
    val body = try {
      switchOf match {
        case Some(st) =>
          val branches = switchVariants(st).flatMap { case (vt, n) =>
            List(s"when ${bs}_Is_$n =>") ++ ind(nullIfEmpty(writeValue(vt, s"Element.Value.$n", rc)))
          }
          List("case Element.Value.Kind is") ++ ind(branches ++ List(s"when ${bs}_Is_None =>", "   null;")) ++ List("end case;")
        case None =>
          writeCosted = true
          if (cutBt.isDefined) { writeCut = Some("Cut"); writeSpan = Some("Cut") }
          try {
            val call = writeValue(dt, "Element", rc)
            dt match {
              case ut: UserType if sameCycle(cs, ut.classSpec.get) =>
                List("if Depth > 0 then") ++ ind(call) ++ List("else", s"   ${KW}Fail (W, ${KT}Limit_Exceeded);", "end if;")
              case _ => call
            }
          } finally { writeCosted = false; writeCut = None; writeSpan = None }
      }
    } finally { tr.indexCode = None; wmode = savedMode }
    // the instances of the elements are written only where the elements lie in the stream of the type
    if ((wmode == 2 || wmode == 3) && body.isEmpty) return Nil
    // the number is kept only where what is written needs it
    val usesIndex = indexed && body.exists(_.contains("Number"))
    val cur = s"${bs}_Cursor"
    val write =
      if (isSlice) body
      else List(s"if ${elPkg}Valid (Element) then") ++ ind(nullIfEmpty(body)) ++ List("else", "   --  The buffer is not what was parsed",
        s"   ${KW}Fail (W, ${KT}Validation_Expr);", "end if;")
    // As in Parse: an element that neither read nor wrote anything ends the loop, since all that follow do the same.
    val idle = a.cond.repeat.isInstanceOf[RepeatExpr] && mayBeEmpty(dt) && !indexed
    val (idleDecls, idleBefore, idleExit) =
      if (!idle) (Nil, Nil, Nil)
      else (
        List(s"   Read_At  : ${KS}Stream;", s"   Write_At : ${KW}Writer;"),
        List("   Read_At := Position.Io;", "   Write_At := W;"),
        List("   --  An element that read nothing and wrote nothing: so will all that follow",
          s"   exit when ${KS}Pos (Position.Io) = ${KS}Pos (Read_At) and then ${KS}Bits_Left (Position.Io) = ${KS}Bits_Left (Read_At)",
          s"     and then ${KW}Pos (W) = ${KW}Pos (Write_At) and then ${KW}Bits_Free (W) = ${KW}Bits_Free (Write_At);"))
    val cutDecls = if (cutBt.isEmpty) Nil else List(s"   Cut_Start : ${KS}Stream;", s"   Cut_Tmp   : ${KS}Stream;", s"   Cut       : ${KT}Slice;")
    val cutBefore = if (cutBt.isEmpty) Nil else List("   Cut_Start := Position.Io;")
    val cutAfter = cutBt.toList.flatMap { bt =>
      List("   Cut_Tmp := Cut_Start;") ++ ind(readBytes(bt, "Cut", rc.copy(s = "Cut_Tmp"), defaultTarget = true))
    }
    val loop = List(
        "while Has_Element (Position) loop",
        "   pragma Loop_Invariant (Belongs_To (Position, Buffer));",
        s"   pragma Loop_Invariant (${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Loop_Entry, W));",
        "   pragma Loop_Variant (Decreases => Remaining (Position));") ++ idleBefore ++ cutBefore ++ List(
        ) ++ (if (usesIndex) List("   Number := Position.Index;") else Nil) ++ List(
        "   Next (This, Buffer, Position, Element);") ++ cutAfter ++ ind(write) ++ idleExit ++ List("end loop;")
    // the elements of a parse instance: its procedure gives the cursor, or the reason why the elements cannot be read
    val (init, run) = inst match {
      case None => (s" := ${bs}_First (This)", loop)
      case Some((outcome, seek)) =>
        // a repetition without elements writes nothing, and does not move the output to its position; one with
        // elements writes the bytes that they occupy in the input, after the instances of the elements
        ("", List(s"${selfCall(cs, nm)} (This, Buffer, Position, $outcome);", s"if $outcome = ${KT}Success then") ++
          ind(List("Inst_Had := Has_Element (Position);", "Inst_Start := Position.Io;") ++ loop ++
            List("if Inst_Had then") ++ ind(seek ++ List(
              s"Inst_Span := ${KS}Span (Buffer, Inst_Start, Position.Io);",
              s"${KW}Write_Bytes (Target, W, Buffer (Inst_Span.First .. Inst_Span.Last));")) ++ List("end if;")) ++
          List("else", s"   ${KW}Fail (W, $outcome);", "end if;"))
    }
    val instDecls =
      if (inst.isEmpty) Nil else List(s"   Inst_Start : ${KS}Stream;", s"   Inst_Span  : ${KT}Slice;", "   Inst_Had   : Boolean;")
    List("declare", s"   Position : $cur$init;", s"   Element  : $elT;") ++ instDecls ++
      (if (usesIndex) List(s"   Number   : ${KT}Length;") else Nil) ++ idleDecls ++ cutDecls ++
      (if (inst.isDefined && !write.exists(_.contains("Element"))) List("   pragma Warnings (Off, Element);") else Nil) ++ List("begin") ++
      ind(run) ++ List("end;")
  }

  // ----------------------------------------------- W3: setters and `Check` (only with `--read-write`)

  /** What kind of number a field is, if the field can be set */
  private def w3Kind(dt: DataType): Option[String] = dt match {
    case _: BitsType1 => Some("boolean")
    case _: BitsType => Some("bit field")
    case _: BooleanType => Some("boolean")
    case _: EnumType => Some("enumeration")
    case _: FloatMultiType => Some("float")
    case _: Int1Type | _: IntMultiType => Some("integer")
    case _ => None
  }

  /** The names that an expression of any type of the compilation reads from `_parent` or `_root`: the value of a nested type holds a copy */
  private def w3OutsideNames(cs: ClassSpec): Set[String] = w3OutsideMemo.getOrElseUpdate(classFile(cs), {
    val out = mutable.Set[String]()
    def rooted(e: Ast.expr): Boolean = e match {
      case Ast.expr.Name(Ast.identifier(Identifier.PARENT | Identifier.ROOT)) => true
      case Ast.expr.Attribute(v, _) => rooted(v)
      case Ast.expr.Subscript(v, _) => rooted(v)
      case Ast.expr.CastToType(v, _) => rooted(v)
      case _ => false
    }
    def walk(e: Ast.expr): Unit = {
      e match {
        case Ast.expr.Attribute(v, Ast.identifier(n)) if rooted(v) => out += n
        case _ =>
      }
      exprKids(e).foreach(walk)
    }
    allClasses.filter(c => classFile(c) == classFile(cs)).foreach(c => outsideExprs(c).foreach(walk))
    out.toSet
  })

  private val w3OutsideMemo = mutable.Map[String, Set[String]]()

  /**
    * What the other members of the type, and the types that read it, relate to the field: the constructs that read the
    * field, which a change must keep as `Parse` found them. None: nothing reads it, but the `valid` of the field itself.
    */
  private def w3Roles(cs: ClassSpec, a: AttrSpec): List[String] = {
    def names(es: List[Ast.expr]): Boolean = es.nonEmpty && namesField(cs, es, a)
    def sizeOf(dt: DataType): List[Ast.expr] = dt match {
      case BytesLimitType(size, _, _, _, _) => List(size)
      case StrFromBytesType(bt, _, _) => sizeOf(bt)
      case ut: UserTypeFromBytes => sizeOf(ut.bytes)
      case st: SwitchType => st.cases.values.toList.flatMap(sizeOf)
      case _ => Nil
    }
    def argsOf(dt: DataType): List[Ast.expr] = dt match {
      case ut: UserType => ut.args.toList // also those for parameters that are values of a type: a copy of the value is passed
      case st: SwitchType => st.cases.values.toList.flatMap(argsOf)
      case _ => Nil
    }
    val roles = ListBuffer[String]()
    cs.seq.filter(_.id != a.id).foreach { b =>
      val bn = idRaw(b.id)
      if (names(b.cond.ifExpr.toList)) roles += s"`if` of `$bn`"
      b.cond.repeat match {
        case RepeatExpr(e) => if (names(List(e))) roles += s"`repeat-expr` of `$bn`"
        case RepeatUntil(e) => if (names(List(e))) roles += s"`repeat-until` of `$bn`"
        case _ =>
      }
      if (names(sizeOf(b.dataType))) roles += s"`size` of `$bn`"
      b.dataType match {
        case st: SwitchType => if (names(List(st.on))) roles += s"`switch-on` of `$bn`"
        case _ =>
      }
      if (names(argsOf(b.dataType))) roles += s"an argument of `$bn`"
      if (names(processesOf(b.dataType).flatMap(p => procExprs(Some(p))))) roles += s"`process` of `$bn`"
      if (names(validExprs(b.valid))) roles += s"`valid` of `$bn`"
    }
    cs.instances.foreach {
      case (id, p: ParseInstanceSpec) => if (names(attrExprs(p))) roles += s"the parse instance `${idRaw(id)}`"
      case _ =>
    }
    cs.meta.endian match {
      case Some(ce: CalcEndian) => if (names(ce.on :: ce.cases.keys.toList)) roles += "the byte order"
      case _ =>
    }
    def keepsTerminator(dt: DataType): Boolean = dt match {
      case b: BytesTerminatedType => !b.consume
      case StrFromBytesType(bt, _, _) => keepsTerminator(bt)
      case ut: UserTypeFromBytes => keepsTerminator(ut.bytes)
      case st: SwitchType => st.cases.values.exists(keepsTerminator)
      case _ => false
    }
    val before = cs.seq.takeWhile(_.id != a.id)
    before.filter(b => keepsTerminator(b.dataType)).foreach(b => roles += s"the terminator that `${idRaw(b.id)}` leaves in the stream (`consume: false`)")
    if (w3OutsideNames(cs).contains(idRaw(a.id))) roles += "a read through `_parent` or `_root` in a type of the description"
    roles.toList
  }

  /** The key of a type in the memos: the compilation can hold several types of one name (the dump program compiles many descriptions) */
  private def w3Key(cs: ClassSpec): String = System.identityHashCode(cs).toString + ":" + cs.nameAsStr

  private val w3ShapeMemo = mutable.Map[String, Option[String]]()

  /** True if a type that the fields of the type reach, at any depth, has parse instances: they read the stream by position, so they read any field */
  private def w3NestedInstances(cs: ClassSpec): Boolean = {
    val seen = mutable.Set[String](cs.nameAsStr)
    def reaches(c: ClassSpec): Boolean =
      seen.add(c.nameAsStr) && (c.instances.values.exists(_.isInstanceOf[ParseInstanceSpec]) || c.seq.exists { a =>
        def go(dt: DataType): Boolean = dt match {
          case ut: UserType => ut.classSpec.exists(reaches)
          case st: SwitchType => st.cases.values.exists(go)
          case _ => false
        }
        go(a.dataType)
      })
    cs.seq.exists { a =>
      def go(dt: DataType): Boolean = dt match {
        case ut: UserType => ut.classSpec.exists(reaches)
        case st: SwitchType => st.cases.values.exists(go)
        case _ => false
      }
      go(a.dataType)
    }
  }

  /** Why the type gets no setters: what it has that the first version of `Check` does not cover. None: it gets them. */
  private def w3Shape(cs: ClassSpec): Option[String] = w3ShapeMemo.getOrElseUpdate(w3Key(cs), {
    val reason: Option[String] =
      if (!config.readWrite) Some("no --read-write")
      else if (cs.meta.isOpaque) Some("opaque type")
      else if (isRecursive(cs) || deferredWrite(cs)) Some("type in a cycle")
      else if (cs.instances.values.exists(_.isInstanceOf[ParseInstanceSpec])) Some("parse instances")
      else if (w3NestedInstances(cs)) Some("a nested type has parse instances")
      else if (wholeParams(cs).nonEmpty || refsOf(cs).nonEmpty) Some("values from outside")
      else if (storesOrder(cs) || hasOrderParam(cs)) Some("byte order from a value")
      else
        cs.seq.toList.flatMap { a =>
          if (isContents(a)) None
          else if (AdaTranslator.hasProcess(a.dataType)) Some(s"`process` on `${idRaw(a.id)}`")
          else a.dataType match {
            case _: SwitchType => Some(s"`switch-on` field `${idRaw(a.id)}`")
            case ut: UserType if ut.classSpec.exists(c => (c eq cs) || c.meta.isOpaque || isConverted(cs, a)) => Some(s"field `${idRaw(a.id)}` of a type that is late, opaque or the type itself")
            case dt if w3Kind(dt).isDefined || dt.isInstanceOf[BytesType] || dt.isInstanceOf[StrType] || dt.isInstanceOf[UserType] => None
            case dt => Some(s"field `${idRaw(a.id)}` of type $dt")
          }
        }.headOption
    reason
  })

  /** The sentence of the comment of a number that gets no setter (with `--read-write`): why */
  private def w3NoSetter(cs: ClassSpec, a: AttrSpec): List[String] =
    if (!config.readWrite || isContents(a) || w3Kind(a.dataType).isEmpty || w3SettableOf(cs).exists(_.id == a.id)) Nil
    else
      w3Shape(cs) match {
        case Some(why) => List(s"It has no setter: ${w3ShapeText(why)}")
        case None =>
          val roles = w3Roles(cs, a).filterNot(w3Related(cs, _))
          if (roles.nonEmpty) List(s"It has no setter: it is read by ${roles.mkString(", ")}, which Check does not state")
          else List("It has no setter: Check cannot state the `valid` of the field")
      }

  private def w3ShapeText(why: String): String = why match {
    case "opaque type" => "the type is opaque"
    case "type in a cycle" => "the type is part of a cycle"
    case "parse instances" => "the type has parse instances"
    case "a nested type has parse instances" => "a type nested in it has parse instances, which read the bytes of its stream by position"
    case "values from outside" => "the type reads values of other types (parameters or `_parent`, `_root`)"
    case "byte order from a value" => "the byte order of the type depends on a value"
    case other => s"the type has $other"
  }

  /** The fields of the type that get a setter */
  private def w3Settable(cs: ClassSpec): List[AttrSpec] =
    if (w3Shape(cs).isDefined) Nil
    else cs.seq.toList.filter { a => !isContents(a) && a.cond.repeat == NoRepeat && (w3Kind(a.dataType).isDefined || w3NestedChild(cs, a).isDefined) && w3Roles(cs, a).forall(w3Related(cs, _)) }

  /**
    * The number of bytes that a value of the type writes, if it is the same for every value: the fields are numbers or
    * bytes and strings of a literal size, or values of such types, none is conditional or repeated, and there are no bit
    * fields. None otherwise.
    */
  private def w3FixedSize(cs: ClassSpec, depth: Int = 0): Option[Int] =
    if (depth > 8 || cs.instances.values.exists(_.isInstanceOf[ParseInstanceSpec]) || cs.meta.isOpaque) None
    else {
      val sizes = cs.seq.toList.map { a =>
        if (a.cond.repeat != NoRepeat || hasCond(a) || AdaTranslator.hasProcess(a.dataType)) None
        else
          a.dataType match {
            case Int1Type(_) => Some(1)
            case IntMultiType(_, w, _) => Some(w.width)
            case FloatMultiType(w, _) => Some(w.width)
            case et: EnumType => et.basedOn match {
              case Int1Type(_) => Some(1)
              case IntMultiType(_, w, _) => Some(w.width)
              case _ => None
            }
            case BytesLimitType(Ast.expr.IntNum(n), None, false, None, None) if n.isValidInt && n >= 0 => Some(n.toInt)
            case StrFromBytesType(BytesLimitType(Ast.expr.IntNum(n), None, false, None, None), _, _) if n.isValidInt && n >= 0 => Some(n.toInt)
            case ut: UserTypeInstream if ut.args.isEmpty => ut.classSpec.flatMap(c => w3FixedSize(c, depth + 1))
            case _ => None
          }
      }
      if (sizes.forall(_.isDefined)) Some(sizes.flatten.sum) else None
    }

  /**
    * The number of bytes that `Parse` of the type consumes, for a type that is cut from bytes of a plain size by another
    * type: its `Check` says that the cut is large enough, and `Parse` of the other type can show it only if the type says
    * how much it reads. The types of its fields that are read from the same stream have to say it too, for the same
    * reason, and so on down.
    */
  private def w3Consumed(cs: ClassSpec, depth: Int = 0): Option[Int] =
    if (!config.readWrite || depth > 8) None
    else
      w3FixedSize(cs).filter { _ =>
        allClasses.exists(c => c.seq.exists(a => a.cond.repeat == NoRepeat && (a.dataType match {
          case ut: UserTypeFromBytes => ut.classSpec.exists(_ eq cs) && (ut.bytes match { case BytesLimitType(_, None, false, None, None) => true; case _ => false })
          case ut: UserTypeInstream => ut.classSpec.exists(_ eq cs) && !(c eq cs) && w3Consumed(c, depth + 1).isDefined
          case _ => false
        })))
      }

  /**
    * The child type of a field that holds a value of a type of the description that gets setters, if the field can be
    * replaced as a whole (`Set_X (This, Item)`): one value of the type, with no arguments, which is read directly or cut
    * out with a plain size (then the type must write the same number of bytes whatever it holds, since the bytes that it
    * leaves in the cut are not kept).
    */
  private def w3NestedChild(cs: ClassSpec, a: AttrSpec): Option[ClassSpec] =
    if (!config.readWrite || a.cond.repeat != NoRepeat) None
    else
      a.dataType match {
        case ut: UserType =>
          val ok = passedArgs(ut).isEmpty && (ut match {
            case u: UserTypeFromBytes => u.process.isEmpty && (u.bytes match {
              case BytesLimitType(_, None, false, None, None) => ut.classSpec.exists(c => w3FixedSize(c).isDefined)
              case _ => false
            })
            case _ => true
          })
          ut.classSpec.filter(c => ok && !(c eq cs) && !c.meta.isOpaque && !foreignTypes.contains(c.nameAsStr) && keptParams(c).isEmpty && hasSetters(c))
        case _ => None
      }

  /** A role that `Check` states: the `if` of a field, as a relation of the flag that `Parse` kept to the condition */
  private def w3Related(cs: ClassSpec, role: String): Boolean = {
    def of(re: String, term: AttrSpec => Option[String]) =
      re.r.findFirstMatchIn(role).map(m => cs.seq.exists(b => idRaw(b.id) == m.group(1) && term(b).isDefined))
    of("""`if` of `(.*)`""", b => w3IfTerm(cs, b)).orElse(of("""`size` of `(.*)`""", b => w3SizeTerm(cs, b)))
      .orElse(of("""`valid` of `(.*)`""", b => if (w3Kind(b.dataType).isDefined) w3ValidTerm(cs, b, w3Rc(cs)) else None)).getOrElse(false)
  }

  /** Translates an expression of the description for `Check`: the conditions under which it is defined and its code, or None if `Check` cannot state it. The conditions are put in front of a term as `guards and then term` */
  private def w3TranslateG(cs: ClassSpec, e: Ast.expr): Option[(List[String], String)] =
    if (exprHasFloat(e)) None
    else
      try {
        tr.buffer = Some("Buffer")
        tr.io = Some("S")
        tr.thisName = "This"
        tr.knownValid = Set()
        tr.iterator = None
        tr.iteratorTyped = false
        tr.finiteKnown = Set()
        val t = withNow(cs)(tr.translate(e))
        if (t.usesBuffer || (t.code :: t.guards).exists(_.contains("Buffer"))) None else Some((t.guards, t.code))
      } catch { case _: AdaUnsupported | _: io.kaitai.struct.precompile.FieldNotFoundError => None }

  private def w3Guarded(guards: List[String], term: String): String = if (guards.isEmpty) term else s"(${conjoin(guards)} and then $term)"

  private val w3SizeMemo = mutable.Map[String, Option[String]]()

  /** The term of `Check` for the `size` of bytes or a string: the slice that `Parse` kept has the size that the expression gives now */
  private def w3SizeTerm(cs: ClassSpec, b: AttrSpec): Option[String] = w3SizeMemo.getOrElseUpdate(w3Key(cs) + "." + idRaw(b.id), {
    def plain(dt: DataType): Option[Ast.expr] = dt match {
      case BytesLimitType(size, None, _, None, None) => Some(size)
      case StrFromBytesType(bt, _, _) => plain(bt)
      case _ => None
    }
    // a value of a type of the description in a cut of a plain size is written into a window of that size, and the bytes that
    // it leaves are zeros: the window must have room for what the type writes, which is the same for every value
    def windowOf(dt: DataType): Option[(Ast.expr, Int)] = dt match {
      case ut: UserTypeFromBytes if ut.process.isEmpty && passedArgs(ut).isEmpty => ut.bytes match {
        case BytesLimitType(size, None, false, None, None) => ut.classSpec.flatMap(c => w3FixedSize(c)).map(n => (size, n))
        case _ => None
      }
      case _ => None
    }
    if (b.cond.repeat != NoRepeat) None
    else
      windowOf(b.dataType).map { case (size, n) =>
        w3TranslateG(cs, size).map { case (gs, code) =>
          val t = w3Guarded(gs, s"$code >= $n")
          if (hasCond(b)) s"(if ${hasNm(base(idRaw(b.id)))} (This) then $t)" else t
        }
      }.getOrElse(plain(b.dataType).flatMap(w3TranslateG(cs, _)).map { case (gs, code) =>
        val t = w3Guarded(gs, s"${KT}S64 (${KT}Size (This.${this.plain(idRaw(b.id))})) = $code")
        if (hasCond(b)) s"(if ${hasNm(base(idRaw(b.id)))} (This) then $t)" else t
      })
  })

  private val w3IfMemo = mutable.Map[String, Option[String]]()

  /** The term of `Check` for the `if` of a field: the flag that `Parse` kept is what the condition says now */
  private def w3IfTerm(cs: ClassSpec, b: AttrSpec): Option[String] = w3IfMemo.getOrElseUpdate(w3Key(cs) + "." + idRaw(b.id), {
    b.cond.ifExpr.filter(_ => b.cond.repeat == NoRepeat).flatMap { e =>
      w3TranslateG(cs, e).map { case (gs, code) => w3Guarded(gs, s"${hasNm(base(idRaw(b.id)))} (This) = ($code)") }
    }
  })

  private val hasSettersMemo = mutable.Map[String, Boolean]()
  private def hasSetters(cs: ClassSpec): Boolean = config.readWrite && (hasSettersMemo.get(w3Key(cs)) match {
    case Some(v) => v
    case None =>
      val v = w3SettableOf(cs).nonEmpty
      hasSettersMemo(w3Key(cs)) = v
      v
  })

  /**
    * The test of the `valid` of a field as a Boolean expression of `This`, true where `Parse` accepts the value. None if
    * `Check` cannot say it: the expression reads bytes, has a float, or is not one that the translator can state here.
    */
  private def w3ValidTerm(cs: ClassSpec, a: AttrSpec, rc: RC, item: Option[String] = None, bld: Boolean = false): Option[String] = withNow(cs) {
    a.valid.flatMap { v =>
      val dt = a.dataType
      val target = item.getOrElse(s"This.${plain(idRaw(a.id))}")
      def cmp(op: Ast.cmpop, e: Ast.expr) = Ast.expr.Compare(UnderscoreName, op, e)
      def stated(code: String, guards: List[String]): String = if (guards.isEmpty) code else s"${conjoin(guards)} and then $code"
      def pass(e: Ast.expr): Option[String] =
        if (exprHasFloat(e) || dt.isInstanceOf[FloatType]) None
        else
          try {
            tr.buffer = Some("Buffer")
            tr.io = Some(rc.s)
            tr.thisName = if (bld) "B" else "This"
            tr.builderPaths = bld
            tr.knownValid = Set()
            tr.iterator = Some((dt, target))
            tr.iteratorTyped = false
            tr.finiteKnown = Set()
            val t = try tr.translate(e) finally { tr.iterator = None; tr.thisName = "This"; tr.builderPaths = false }
            val kept = builderObs(cs).map(_.name)
            val refs = "\\bB\\.([A-Za-z0-9_]+)".r.findAllMatchIn(t.code).map(_.group(1)).toList
            val rest = "\\bB\\.[A-Za-z0-9_]+".r.replaceAllIn(t.code, "")
            if (t.usesBuffer || (t.code :: t.guards).exists(_.contains("Buffer"))) None
            else if (bld && (t.guards.exists(_.contains("B.")) || "\\bB\\b".r.findFirstIn(rest).isDefined || !refs.forall(kept.contains))) None
            else Some(stated(t.code, t.guards))
          } catch { case _: AdaUnsupported => None }
      v match {
        case ValidationEq(e) => pass(cmp(Ast.cmpop.Eq, e))
        case ValidationMin(e) => pass(cmp(Ast.cmpop.GtE, e))
        case ValidationMax(e) => pass(cmp(Ast.cmpop.LtE, e))
        case ValidationRange(lo, hi) => pass(Ast.expr.BoolOp(Ast.boolop.And, Seq(cmp(Ast.cmpop.GtE, lo), cmp(Ast.cmpop.LtE, hi))))
        case ValidationAnyOf(values) => pass(Ast.expr.BoolOp(Ast.boolop.Or, values.map(x => cmp(Ast.cmpop.Eq, x))))
        case ValidationInEnum() =>
          dt match {
            case et: EnumType if !isWide(et.enumSpec.get) =>
              try {
                val t = fromValueChecked(dt, target, rc)
                val pkg = enumTypeName(et.enumSpec.get).split('.').dropRight(1).mkString(".")
                Some(stated(s"${if (pkg.isEmpty) "" else pkg + "."}Is_${enumTy(et.enumSpec.get)} (${t.code})", t.guards))
              } catch { case _: AdaUnsupported => None }
            case _ => None
          }
        case ValidationExpr(e) => pass(e)
      }
    }
  }

  /** The context for the translation of an expression of `Check` */
  private def w3Rc(cs: ClassSpec): RC = RC("S", "", new Scope, cs.path)

  /** The fields that get a setter: those that nothing reads, and whose `valid` `Check` can state */
  private def w3SettableOf(cs: ClassSpec): List[AttrSpec] = {
    val rc = w3Rc(cs)
    w3Settable(cs).filter(a => a.valid.isEmpty || w3ValidTerm(cs, a, rc).isDefined)
  }

  /**
    * What the harness of `scripts/diff-python.sh --set` needs to know of a setter: the field (its name in the
    * description and in the Python target), the setter without the package, the accessor that gives the value in the
    * form that the setter takes, the type of the value (`Boolean` for a Boolean), its greatest value, whether the field
    * is signed, the numbers of the labels of the enumeration and whether it is there only under a condition.
    */
  case class SetterInfo(field: String, proc: String, accessor: String, itemType: String, hasName: Option[String],
                        lo: BigInt, hi: BigInt, enumNumbers: List[BigInt], compareWithPython: Boolean, id: Identifier,
                        child: Option[ClassSpec] = None)

  /** The setters of the type (`Set_X` of the integer form), in the order of the description; none without `--read-write` */
  def setterInfos(cs: ClassSpec): List[SetterInfo] =
    if (!hasSetters(cs)) Nil
    else withNow(cs)(w3SettableOf(cs).map { a =>
      val bs = base(idRaw(a.id))
      val dt = a.dataType
      val stored = storedType(dt, a.path)._1
      val nested = w3NestedChild(cs, a)
      val name = if (nested.isDefined) "U8" else stored.stripPrefix(KT)
      val (lo, hi) =
        if (stored == "Boolean") (BigInt(0), BigInt(1))
        else {
          val w = name.drop(1).toInt
          val sg = name.startsWith("S")
          val (l, h) = if (sg) (-(BigInt(1) << (w - 1)), (BigInt(1) << (w - 1)) - 1) else (BigInt(0), (BigInt(1) << w) - 1)
          narrowBits(dt) match { case Some(nb) => (BigInt(0), (BigInt(1) << nb) - 1); case None => (l, h) }
        }
      val has = if (hasCond(a)) Some(hasNm(bs)) else None
      dt match {
        case _ if nested.isDefined =>
          SetterInfo(idRaw(a.id), s"Set_$bs", plain(idRaw(a.id)), stored, has, 0, 0, Nil, false, a.id, nested)
        case et: EnumType =>
          SetterInfo(idRaw(a.id), s"Set_${bs}_Value", s"${bs}_Value", stored, has, lo, hi, et.enumSpec.get.map.keys.toList.sorted, false, a.id)
        case _: FloatMultiType =>
          SetterInfo(idRaw(a.id), s"Set_${bs}_Bits", s"${bs}_Bits", stored, has, lo, hi, Nil, false, a.id)
        case _ =>
          SetterInfo(idRaw(a.id), s"Set_$bs", plain(idRaw(a.id)), stored, has, lo, hi, Nil, true, a.id)
      }
    })

  /** For every stored member of the type, the key (the name in the description) and the term that says it is as it was */
  private def w3Frame(cs: ClassSpec): List[(String, String)] = {
    val out = ListBuffer[(String, String)]()
    keptParams(cs).foreach { p =>
      val nm = plain(idRaw(p.id))
      p.dataType match {
        case _: IntType | _: EnumType => opTypes += storedType(p.dataType, p.path)._1.stripPrefix(KT)
        case _ =>
      }
      val acc = p.dataType match { case _: EnumType => s"${base(idRaw(p.id))}_Value"; case _ => nm }
      out += ((idRaw(p.id), s"$acc (This) = $acc (This'Old)"))
    }
    cs.seq.foreach { a =>
      if (!isContents(a)) {
        val nm = plain(idRaw(a.id))
        val bs = base(idRaw(a.id))
        a.dataType match {
          case _: IntType | _: EnumType | _: FloatMultiType if a.cond.repeat == NoRepeat =>
            opTypes += storedType(a.dataType, a.path)._1.stripPrefix(KT)
          case _ =>
        }
        val same = a.dataType match {
          // a repetition: its count is stated, its elements are not (they are read from the buffer by the cursor that is kept)
          case _ if a.cond.repeat != NoRepeat => opTypes += "Length"; s"${bs}_Count (This) = ${bs}_Count (This'Old)"
          case _: EnumType => s"${bs}_Value (This) = ${bs}_Value (This'Old)"
          case _: FloatMultiType => s"${bs}_Bits (This) = ${bs}_Bits (This'Old)"
          case _: BytesType | _: StrType => s"""${KT}"=" ($nm (This), $nm (This'Old))"""
          case ut: UserType => s"""${userPkg(ut)}."=" ($nm (This), $nm (This'Old))"""
          case _ => s"$nm (This) = $nm (This'Old)"
        }
        val full =
          if (hasCond(a)) s"${hasNm(bs)} (This) = ${hasNm(bs)} (This'Old) and then (if ${hasNm(bs)} (This) then $same)" else same
        out += ((idRaw(a.id), full))
      }
    }
    out.toList
  }

  /** The declarations of the setters of the type, their bodies and the terms of `Check` (only where the type gets setters) */
  private def w3Emit(cs: ClassSpec, o: Out, belongsOk: Boolean): Unit = {
    val sets = w3SettableOf(cs)
    if (sets.isEmpty) return
    val rc = w3Rc(cs)
    val frame = w3Frame(cs)
    val setNames = sets.map(_.id).toSet
    cs.seq.foreach { b =>
      if (b.cond.ifExpr.exists(e => sets.exists(a => namesField(cs, List(e), a)))) w3IfTerm(cs, b).foreach(t => o.checkTerms += t)
      if (sets.exists(a => w3Roles(cs, a).exists(_ == s"`size` of `${idRaw(b.id)}`"))) w3SizeTerm(cs, b).foreach { t => opTypes += "S64"; o.checkTerms += t }
      // the `valid` of a field that has no setter of its own, which reads a field that has one
      if (!setNames.contains(b.id) && w3Kind(b.dataType).isDefined && sets.exists(a => w3Roles(cs, a).exists(_ == s"`valid` of `${idRaw(b.id)}`")))
        w3ValidTerm(cs, b, rc).foreach(t => o.checkTerms += validWrap(b, s"($t)"))
    }
    val bufDecl = if (belongsOk) s"Buffer : ${KT}Bytes; " else ""
    val belongs = if (belongsOk) " and then Belongs_To (This, Buffer)" else ""
    sets.foreach { a =>
      val nm = plain(idRaw(a.id))
      val bs = base(idRaw(a.id))
      val k = idRaw(a.id)
      val dt = a.dataType
      val stored = storedType(dt, a.path)._1
      val child = w3NestedChild(cs, a)
      if (stored != "Boolean" && child.isEmpty) opTypes += stored.stripPrefix(KT)
      val pre = s"Valid (This)$belongs" + (if (hasCond(a)) s" and then ${hasNm(bs)} (This)" else "")
      val others = frame.filter(_._1 != k).map(_._2)
      val bits = narrowBits(dt)
      val bitsPre = bits.map(w => s" and then Item < 2 ** $w").getOrElse("")
      val there = if (hasCond(a)) List(s"Requires that it is there (${hasNm(bs)})") else Nil
      def emit(name: String, itemType: String, accessor: String, rhs: String, extraPre: String, valueTerm: String, doc: List[String]): Unit = {
        val params = tag("param", "This", "The value to change. It must be valid; it still is afterwards") ++
          (if (belongsOk) tag("param", "Buffer", "The buffer that This was parsed from, unchanged") else Nil) ++
          tag("param", "Item", "The new value")
        o.setters ++= ind(doc ++ List("--") ++ params, 1)
        o.setters += s"   procedure $name (This : in out T; ${bufDecl}Item : $itemType)"
        o.setters += "   with"
        o.setters += s"     Inline,"
        o.setters += s"     Pre  => $pre$extraPre,"
        o.setters += s"     Post => Valid (This)$belongs and then $valueTerm${others.map(" and then " + _).mkString};"
        o.setters += ""
        o.setBodies += s"procedure $name (This : in out T; ${bufDecl}Item : $itemType) is"
        o.setBodies += "begin"
        o.setBodies += s"   This.$nm := $rhs;"
        o.setBodies += s"end $name;"
        o.setBodies += ""
      }
      val d = a.valid.map(_ => "`Check` says whether the new value is one that the description accepts (`valid`)").toList
      dt match {
        case ut: UserType if child.isDefined =>
          val c = child.get
          val pkg = userPkg(ut)
          val cBelongs = hasBelongs(c)
          val itemPre = s" and then $pkg.Valid (Item)" + (if (cBelongs) s" and then $pkg.Belongs_To (Item, Buffer)" else "")
          emit(s"Set_$bs", stored, nm, "Item", itemPre, s"""$pkg."=" ($nm (This), Item)""",
            describe(List(s"Sets field ${q(k)}, ${whatIs(dt)}, to a value of its type"),
              DocSpec.EMPTY,
              List("The other fields keep their values",
                "Item is valid; it is taken as it is" + (if (cBelongs) " and must refer to Buffer" else ""),
                "`Check` says whether the value that was put in is one that Parse could give with the other fields as they are (its own `Check` and what the other fields say of it)") ++ there))
          if (cBelongs) {
            val pre2 = s"Valid (This) and then Belongs_To (This, Buffer)" + (if (hasCond(a)) s" and then ${hasNm(bs)} (This)" else "")
            accessor(o, nm, stored, pre2, Some(s"$pkg.Valid ($nm'Result) and then $pkg.Belongs_To ($nm'Result, Buffer)"), s"This.$nm",
              params = s"This : T; Buffer : ${KT}Bytes",
              comment = describe(List(s"Field ${q(k)}, ${whatIs(dt)}, as it is in This and that refers to Buffer"), DocSpec.EMPTY,
                List("The value to change it with the setters of its type and to put back with the setter of this field",
                  "Buffer is the buffer that This was parsed from")))
          }
        case et: EnumType =>
          val spec = et.enumSpec.get
          val tyName = enumTypeName(spec)
          val pkgPrefix = tyName.split('.').dropRight(1).mkString(".")
          val qual = if (pkgPrefix.isEmpty) "" else pkgPrefix + "."
          emit(s"Set_${bs}_Value", stored, s"${bs}_Value", "Item", bitsPre, s"${bs}_Value (This) = Item",
            describe(List(s"Sets field ${q(k)} to the integer that is in the data"), DocSpec.EMPTY,
              List("It need not be the number of a label of the enumeration", "The other fields keep their values") ++ d ++ there))
          if (!isWide(spec) && stored != KT + "U64") {
            opTypes += "S64"
            val range = bits match {
              case Some(w) => s"${qual}To_Integer (Item) in 0 .. 2 ** $w - 1"
              case None => s"${qual}To_Integer (Item) in ${KT}S64 ($stored'First) .. ${KT}S64 ($stored'Last)"
            }
            val s64 = stored == KT + "S64"
            // every label number is an S64: the range of a field stored as one is no condition
            emit(s"Set_$bs", tyName, bs, if (s64) s"${qual}To_Integer (Item)" else s"$stored (${qual}To_Integer (Item))",
              if (s64 && bits.isEmpty) "" else s" and then $range",
              if (s64) s"${bs}_Value (This) = ${qual}To_Integer (Item)" else s"${KT}S64 (${bs}_Value (This)) = ${qual}To_Integer (Item)",
              describe(List(s"Sets field ${q(k)} to a label of $tyName"), DocSpec.EMPTY, List("The other fields keep their values") ++ d ++ there))
          }
        case _: FloatMultiType =>
          emit(s"Set_${bs}_Bits", stored, s"${bs}_Bits", "Item", "", s"${bs}_Bits (This) = Item",
            describe(List(s"Sets field ${q(k)} to the unsigned integer of its bits"), DocSpec.EMPTY, List("The other fields keep their values") ++ there))
        case _ =>
          val what = whatIs(dt)
          emit(s"Set_$bs", stored, nm, "Item", bitsPre, s"$nm (This) = Item",
            describe(List(s"Sets field ${q(k)}, $what"), DocSpec.EMPTY, List("The other fields keep their values") ++ d ++ there))
      }
      w3ValidTerm(cs, a, rc).foreach(t => o.checkTerms += validWrap(a, s"($t)"))
    }
  }

  /** The comment of `Check` */
  private def w3CheckDoc(cs: ClassSpec, o: Out): List[String] = {
    val what =
      if (o.checkTerms.isEmpty) "nothing that a setter can change is restricted by the description, so it holds wherever Valid holds"
      else "everything that Check states holds: the `valid` of the fields that have a setter, the relations of the fields that read them (`if`, `size`) and the Check of the values nested in it"
    render(List(
      P(s"True if This is a value that Parse could have given: Valid holds, and $what."),
      Gap,
      P("Parse establishes it, so a value that was parsed and not changed satisfies it. A setter can break it. Write requires it, and so does everything that relies on a value reading back as it was set.")))
  }

  // ----------------------------------------------- W4: builders (only with `--read-write`)

  private val builderMemo = mutable.Map[String, Option[String]]()

  /** The expressions of a field that read the fields before it: the `if`, the count, the size */
  private def builderExprs(b: AttrSpec): List[Ast.expr] = {
    def sizes(dt: DataType): List[Ast.expr] = dt match {
      case BytesLimitType(size, _, _, _, _) => List(size)
      case StrFromBytesType(bt, _, _) => sizes(bt)
      case ut: UserTypeFromBytes => ut.args.toList ++ sizes(ut.bytes)
      case st: SwitchType => st.on :: st.cases.values.toList.flatMap(sizes)
      case ut: UserType => ut.args.toList
      case _ => Nil
    }
    b.cond.ifExpr.toList ++ (b.cond.repeat match { case RepeatExpr(e) => List(e); case _ => Nil }) ++ sizes(b.dataType)
  }

  /** The expressions of the `valid` of a field */
  private def validExprs(a: AttrSpec): List[Ast.expr] = a.valid.toList.flatMap {
    case ValidationEq(e) => List(e)
    case ValidationMin(e) => List(e)
    case ValidationMax(e) => List(e)
    case ValidationRange(lo, hi) => List(lo, hi)
    case ValidationAnyOf(vs) => vs.toList
    case ValidationExpr(e) => List(e)
    case _ => Nil
  }

  /** The chains of names that an expression reads (`hdr.flags.has_opt` is one, `len` another) */
  private def exprPaths(e: Ast.expr): List[List[String]] = {
    def chain(x: Ast.expr): Option[List[String]] = x match {
      case Ast.expr.Name(Ast.identifier(n)) if !n.startsWith("_") => Some(List(n))
      case Ast.expr.Attribute(v, Ast.identifier(a)) => chain(v).map(_ :+ a)
      case _ => None
    }
    chain(e) match {
      case Some(p) => List(p)
      case None => exprKids(e).flatMap(exprPaths)
    }
  }

  /** A value that the builder of a type keeps for the expressions that read it: a field of its own, or a field of a nested value, which it takes from the builder of the nested value when that is ended */
  private case class Obs(name: String, owner: AttrSpec, ada: String, from: Option[(UserType, String)])

  private val obsMemo = mutable.Map[String, List[Obs]]()

  private def isLeafKind(dt: DataType): Boolean = dt match {
    case _: Int1Type | _: IntMultiType | _: BitsType1 | _: BitsType | _: EnumType => true
    case _ => false
  }

  /** The name that the builder of `c` keeps the value at the path under, and its Ada type: a field that is a number or a flag, directly or through nested values without `if` or repetition */
  private def resolvePath(c: ClassSpec, t: List[String]): Option[(String, String)] = withNow(c) {
    memberOpt(c, t.head) match {
      case Some(a: AttrSpec) if !hasCond(a) && a.cond.repeat == NoRepeat && !isContents(a) =>
        t.tail match {
          case Nil => if (isLeafKind(a.dataType)) Some((plain(idRaw(a.id)), storedType(a.dataType, a.path)._1)) else None
          case rest =>
            a.dataType match {
              case ut: UserType if ut.classSpec.isDefined && !ut.classSpec.exists(_ eq c) =>
                resolvePath(ut.classSpec.get, rest).map { case (n, ty) => (plain(idRaw(a.id)) + "_" + n, ty) }
              case _ => None
            }
        }
      case _ => None
    }
  }

  /** What the expressions after a nested value of the type read below it, in the types that use `cs` (and what their users read below them) */
  private def builderDemand(cs: ClassSpec, seen: Set[String] = Set()): Set[List[String]] =
    if (seen.contains(cs.nameAsStr)) Set()
    else
      usersOf(cs).flatMap { u =>
        val useq = u.seq.toList
        useq.zipWithIndex.flatMap { case (a, i) =>
          a.dataType match {
            case ut: UserType if a.cond.repeat == NoRepeat && !hasCond(a) && !isContents(a) && ut.classSpec.exists(_.nameAsStr == cs.nameAsStr) =>
              val reads = (for ((b, j) <- useq.zipWithIndex if j > i; e <- builderExprs(b) ++ validExprs(b); p <- exprPaths(e)) yield p) ++
                builderDemand(u, seen + cs.nameAsStr)
              reads.collect { case h :: t if h == a.id.humanReadable && t.nonEmpty => t }
            case _ => Nil
          }
        }
      }.toSet

  /** The values that the builder of the type keeps: those that a later `if`, size, count or `valid` reads (directly, or below a nested value), and those that the types that use it read of it */
  private def builderObs(cs: ClassSpec): List[Obs] = obsMemo.getOrElseUpdate(w3Key(cs), withNow(cs) {
    val seq = cs.seq.toList
    val demand = builderDemand(cs)
    seq.zipWithIndex.flatMap { case (a, i) =>
      if (hasCond(a) || a.cond.repeat != NoRepeat || isContents(a)) Nil
      else {
        val nm = a.id.humanReadable
        val later = seq.drop(i + 1)
        val reads = (for (b <- later; e <- builderExprs(b) ++ validExprs(b); p <- exprPaths(e)) yield p) ++ demand.toList
        a.dataType match {
          case dt if isLeafKind(dt) =>
            if (later.exists(b => namesField(cs, builderExprs(b) ++ validExprs(b), a)) || demand.contains(List(nm))) List(Obs(plain(idRaw(a.id)), a, storedType(dt, a.path)._1, None))
            else Nil
          case ut: UserType if ut.classSpec.isDefined && !ut.classSpec.exists(_ eq cs) =>
            reads.collect { case h :: t if h == nm && t.nonEmpty => t }.distinct.flatMap { t =>
              resolvePath(ut.classSpec.get, t).map { case (n, ty) => Obs(plain(idRaw(a.id)) + "_" + n, a, ty, Some((ut, n))) }
            }
          case _ => Nil
        }
      }
    }
  })

  /** The expression with the values that the builder keeps as `B.X`, over the observers (`Given_X (B)`) */
  private def builderGiven(code: String): String = "\\bB\\.([A-Za-z0-9_]+)".r.replaceAllIn(code, m => s"Given_${m.group(1)} (B)")

  /**
    * An expression of the description as code over the builder `B`: its fields are `B.X`, only those that the builder
    * keeps. None: it reads something else, or its value is not always defined.
    */
  private def builderTranslate(cs: ClassSpec, e: Ast.expr): Option[String] = builderTr(cs, e).map(_.code)

  /** The code of the argument for the parameter, over `B`, and what must hold for it to fit the parameter; None: the builder cannot state it */
  private def builderArg(cs: ClassSpec, e: Ast.expr, pd: ParamDefSpec): Option[(String, List[String])] =
    builderTr(cs, e).flatMap { t =>
      try Some(convertArg(t, paramAda(pd), pd)) catch { case _: AdaUnsupported => None }
    }

  /** The parameters of the type that the builder takes and keeps: numbers and booleans */
  private def builderParams(cs: ClassSpec): List[ParamDefSpec] =
    keptParams(cs).filter(p => p.dataType match { case _: Int1Type | _: IntMultiType | _: BooleanType => true; case _ => false })

  private def builderTr(cs: ClassSpec, e: Ast.expr): Option[ATr] =
    if (exprHasFloat(e)) None
    else
      try {
        tr.buffer = Some("Buffer")
        tr.io = Some("S")
        tr.thisName = "B"
        tr.builderPaths = true
        tr.knownValid = Set()
        tr.iterator = None
        tr.iteratorTyped = false
        tr.finiteKnown = Set()
        val t = try withNow(cs)(tr.translate(e)) finally { tr.thisName = "This"; tr.builderPaths = false }
        val kept = builderObs(cs).map(_.name) ++ builderParams(cs).map(pd => plain(idRaw(pd.id)))
        val refs = "\\bB\\.([A-Za-z0-9_]+)".r.findAllMatchIn(t.code).map(_.group(1)).toList
        val rest = "\\bB\\.[A-Za-z0-9_]+".r.replaceAllIn(t.code, "")
        if (t.usesBuffer || t.guards.nonEmpty || t.code.contains("Buffer") || "\\bB\\b".r.findFirstIn(rest).isDefined || !refs.forall(kept.contains)) None
        else Some(t)
      } catch { case _: AdaUnsupported | _: io.kaitai.struct.precompile.FieldNotFoundError => None }

  /** A field of bytes or a string that the builder puts: the bytes (without the terminator) and the size that the description gives */
  private case class BForm(bt: BytesType, size: Option[Ast.expr], enc: Option[String])

  private def builderBytes(dt: DataType): Option[BForm] = {
    def ok(bt: BytesType): Option[Option[Ast.expr]] = bt match {
      case BytesLimitType(size, term, _, _, None) if term.forall(_.size == 1) => Some(Some(size))
      case BytesEosType(None, false, None, None) => Some(None)
      case BytesTerminatedType(term, include, consume, _, None) if term.size == 1 && (consume || !include) => Some(None)
      case _ => None
    }
    dt match {
      case bt: BytesType => ok(bt).map(sz => BForm(bt, sz, None))
      case StrFromBytesType(bt, enc, _) => ok(bt).map(sz => BForm(bt, sz, Some(enc)))
      case _ => None
    }
  }

  /** Why a field with a type that depends on a value has no step */
  private def switchWhy(cs: ClassSpec, a: AttrSpec, st: SwitchType): Option[String] = {
    val k = idRaw(a.id)
    def key(x: Ast.expr): Boolean = x == SwitchType.ELSE_CONST || x.isInstanceOf[Ast.expr.IntNum]
    if (a.valid.isDefined) Some(s"`valid` on the `switch-on` field `$k`")
    else if (!st.cases.keys.forall(key)) Some(s"`switch-on` field `$k` with cases that are not integers")
    else if (st.cases.keys.exists(x => x != SwitchType.ELSE_CONST && builderTranslate(cs, Ast.expr.Compare(st.on, Ast.cmpop.Eq, x)).isEmpty))
      Some(s"the `switch-on` of `$k`, which reads more than the integers before it")
    else
      st.cases.values.toList.distinct.flatMap {
        case ut: UserTypeInstream if !ut.classSpec.exists(_ eq cs) => nestedWhy(cs, a, ut)
        case ut: UserTypeFromBytes if !ut.classSpec.exists(_ eq cs) =>
          ut.bytes match {
            case BytesLimitType(size, None, false, None, None) =>
              if (builderTranslate(cs, size).isEmpty) Some(s"the `size` of a case of `$k`, which reads more than the integers before it") else nestedWhy(cs, a, ut)
            case BytesEosType(None, false, None, None) => nestedWhy(cs, a, ut)
            case _ => Some(s"a case of `$k` cut from bytes with a terminator or padding")
          }
        case _ => Some(s"`switch-on` field `$k` with a case that is not a nested value")
      }.headOption
  }

  /** Why a repeated field has no step, apart from its count */
  private def repeatedWhy(cs: ClassSpec, a: AttrSpec): Option[String] = {
    val k = idRaw(a.id)
    a.dataType match {
      case _ if a.valid.isDefined => Some(s"`valid` on the repeated field `$k`")
      case dt if AdaTranslator.fixedElement(dt).isDefined => None
      case ut: UserTypeInstream if !ut.classSpec.exists(_ eq cs) => nestedWhy(cs, a, ut)
      case _: UserTypeInstream => Some(s"field `$k` of the type itself")
      case _ => Some(s"repeated field `$k` whose elements are not numbers of a fixed size or nested values")
    }
  }

  /** Why a field of a user type has no step */
  private def nestedWhy(cs0: ClassSpec, a: AttrSpec, ut: UserType): Option[String] = {
    val cur = cs0
    val k = idRaw(a.id)
    ut.classSpec match {
      case Some(c) if c.meta.isOpaque || foreignTypes.contains(c.nameAsStr) => Some(s"field `$k` of an opaque or foreign type")
      case Some(c) if ut.args.size != c.params.size || ut.args.zip(c.params).exists { case (x, pd) => builderParams(c).contains(pd) && builderArg(cur, x, pd).isEmpty } =>
        Some(s"an argument of field `$k` that reads more than the integers before it, or that does not fit the parameter")
      case Some(_) if a.valid.isDefined => Some(s"`valid` on the nested value `$k`")
      case Some(c) => builderWhy(c).map(r => s"field `$k` of a type that has no builder ($r)")
      case None => Some(s"field `$k` of an unknown type")
    }
  }

  /** Why a field has no step of the builder of its type: what the first version of the builder does not cover. None: it has one. */
  private def builderFieldWhy(cs: ClassSpec, a: AttrSpec): Option[String] = {
    val k = idRaw(a.id)
    val dt = a.dataType
    def itself: Boolean = dt match { case ut: UserType => ut.classSpec.exists(_ eq cs); case _ => false }
    def cond: Option[String] =
      a.cond.ifExpr.flatMap(e => if (builderTranslate(cs, e).isEmpty) Some(s"the `if` of `$k`, which reads more than the integers before it") else None)
    if (isContents(a)) (if (hasCond(a)) Some(s"`contents` with a condition (`$k`)") else None)
    else if (AdaTranslator.hasProcess(dt)) Some(s"`process` on `$k`")
    else if (base(k) == "Done" || base(k).endsWith("_End")) Some(s"a field named `$k`")
    else if (itself && a.cond.repeat == NoRepeat) Some(s"field `$k` of the type itself")
    else
      cond.orElse(a.cond.repeat match {
        case RepeatExpr(e) =>
          repeatedWhy(cs, a).orElse(if (builderTranslate(cs, e).isEmpty) Some(s"the `repeat-expr` of `$k`, which reads more than the integers before it") else None)
        case RepeatEos => repeatedWhy(cs, a)
        case NoRepeat =>
          dt match {
            case st: SwitchType => switchWhy(cs, a, st)
            case _ if w3Kind(dt).isDefined =>
              if (a.valid.isDefined && builderValid(cs, a, "Item").isEmpty) Some(s"`valid` of `$k` that the builder cannot state") else None
            case _ if builderBytes(dt).isDefined =>
              if (a.valid.isDefined) Some(s"`valid` on the bytes or string `$k`")
              else if (builderBytes(dt).get.size.exists(e => builderTranslate(cs, e).isEmpty)) Some(s"the `size` of `$k`, which reads more than the integers before it")
              else None
            case _: BytesType | _: StrType => Some(s"bytes or string `$k` with a terminator of several bytes, or with `size-eos` and a terminator or padding")
            case ut: UserTypeInstream => nestedWhy(cs, a, ut)
            case ut: UserTypeFromBytes =>
              ut.bytes match {
                case BytesLimitType(size, None, false, None, None) =>
                  if (builderTranslate(cs, size).isEmpty) Some(s"the `size` of `$k`, which reads more than the integers before it")
                  else nestedWhy(cs, a, ut)
                case BytesEosType(None, false, None, None) => nestedWhy(cs, a, ut)
                case _ => Some(s"field `$k` of a type cut from bytes with a terminator or padding")
              }
            case other => Some(s"field `$k` of type $other")
          }
        case _ => Some(s"`repeat-until` field `$k`")
      })
  }

  /** Why the type gets no builder; None: it gets one */
  private def builderWhy(cs: ClassSpec): Option[String] = builderMemo.getOrElseUpdate(w3Key(cs), keepOps { withNow(cs) {
    if (!config.readWrite) Some("no --read-write")
    else if (cs.meta.isOpaque) Some("opaque type")
    else if (isRecursive(cs) || deferredWrite(cs)) Some("type in a cycle")
    else if (cs.instances.values.exists(_.isInstanceOf[ParseInstanceSpec])) Some("parse instances")
    else if (wholeParams(cs).nonEmpty || refsOf(cs).nonEmpty) Some("values from outside: a parameter that is used as a whole, or a value of an enclosing type")
    else if (cs.params.exists(pd => !builderParams(cs).contains(pd))) Some("a parameter that is not a number or a boolean")
    else if (storesOrder(cs) || hasOrderParam(cs)) Some("byte order from a value")
    else if (cs.seq.headOption.exists(hasCond)) Some("the first field has an `if`")
    else if (cs.seq.exists(a => builderExprs(a).exists(mentionsIo))) Some("an `if`, size or count uses `_io`, which a builder has no stream for")
    else cs.seq.toList.flatMap(a => builderFieldWhy(cs, a)).headOption
  } })

  /** The operators that the translator noted while `f` ran are dropped, and so are the functions that make values that it
    * asked for: what `f` translated only to find out whether a builder can be made is not in the text of the package,
    * and the numbers of the functions of the types that follow are those that they have without the option */
  private def keepOps[A](f: => A): A = {
    val saved = tr.ops.toSet
    val made = madeFns.keySet.toSet
    try f
    finally {
      tr.ops.clear(); tr.ops ++= saved
      madeFns.keys.filterNot(made.contains).toList.foreach(madeFns.remove)
    }
  }

  /** The test of the `valid` of a number as a Boolean expression of `item`, which must be all that it reads. None: the builder cannot state it. */
  private def builderValid(cs: ClassSpec, a: AttrSpec, item: String): Option[String] =
    if (a.valid.isEmpty) None
    else w3ValidTerm(cs, a, w3Rc(cs), Some(item), bld = true).filterNot(t => "\\bThis\\b".r.findFirstIn(t).isDefined).map(builderGiven)

  /** The size in bytes of a value of the type if it is the same for all values (numbers, fixed bytes, nested such types) */
  private def builderFixed(c: ClassSpec): Option[Long] = {
    val parts = c.seq.toList.map { a =>
      if (hasCond(a) || a.cond.repeat != NoRepeat || isContents(a)) None
      else a.dataType match {
        case dt if AdaTranslator.fixedElement(dt).isDefined => AdaTranslator.fixedElement(dt).map(_.toLong)
        case BytesLimitType(Ast.expr.IntNum(n), None, false, None, None) => Some(n.toLong)
        case StrFromBytesType(BytesLimitType(Ast.expr.IntNum(n), None, false, None, None), _, _) => Some(n.toLong)
        case ut: UserTypeInstream if !(ut.classSpec.exists(_ eq c)) => ut.classSpec.flatMap(builderFixed)
        case _ => None
      }
    }
    if (parts.forall(_.isDefined)) Some(parts.flatten.sum) else None
  }

  /** The arguments that `Start` of the builder of the type takes (its parameters, read from the value `value` of the type) */
  def rebuildStart(cs: ClassSpec, pkg: String, value: String): String = withNow(cs) {
    builderParams(cs).map(pd => s", $pkg.${plain(idRaw(pd.id))} ($value)").mkString
  }

  /** A repetition that the rebuild walks with the cursor of the field; `finish` ends a repetition to the end of the stream */
  case class RebuildLoop(pkg: String, bs: String, finish: Option[String])

  /** A nested value of the rebuild: its class, the statement that begins it, its value, the statement that ends it, the guard, the writer it is built on, the loop */
  case class RebuildNested(cls: ClassSpec, begin: String, value: String, end: String, guard: String, writer: String, loop: Option[RebuildLoop])

  /** Whether the compiler gives the type a builder; the harness of `scripts/diff-python.sh --build` asks */
  def hasBuilder(cs: ClassSpec): Boolean = withNow(cs)(builderWhy(cs).isEmpty)

  /**
    * What the harness of `scripts/diff-python.sh --build` calls to build a value again from its accessors: for each field
    * of the type, in order, either the statements that put it (`B` the builder, `Target`, `W`, `This` the value, `Buffer`)
    * or, for a nested value, the class, the statement that begins it with the builder `Child`, the expression of the value
    * and the statement that ends it. Only for a type that has a builder.
    */
  def rebuildSteps(cs: ClassSpec, pkg: String): List[Either[String, RebuildNested]] = withNow(cs) {
    cs.seq.toList.flatMap { a0 =>
      a0.dataType match {
        case st: SwitchType if a0.cond.repeat == NoRepeat && !isContents(a0) =>
          val bs0 = base(idRaw(a0.id))
          val has = if (hasCond(a0)) s"$pkg.${hasNm(bs0)} (This) and then " else ""
          switchVariants(st).map { case (vdt, vn) =>
            val ut = vdt.asInstanceOf[UserType]
            val g = s"""$has$pkg."=" ($pkg.${bs0}_Case (This), $pkg.${bs0}_Is_$vn)"""
            val acc = s"$pkg.${bs0}_As_$vn (This)"
            ut match {
              case f: UserTypeFromBytes if f.bytes.isInstanceOf[BytesLimitType] =>
                Right(RebuildNested(ut.classSpec.get, s"$pkg.Builder.Begin_${bs0}_As_$vn (B, Target, W, Sub, Child);", acc, s"$pkg.Builder.End_${bs0}_As_$vn (B, W, Sub, Child);", g, "Sub", None))
              case _ =>
                Right(RebuildNested(ut.classSpec.get, s"$pkg.Builder.Begin_${bs0}_As_$vn (B, W, Child);", acc, s"$pkg.Builder.End_${bs0}_As_$vn (B, Child);", g, "W", None))
            }
          }
        case _ => List(rebuildOne(cs, pkg, a0))
      }
    }
  }

  private def rebuildOne(cs: ClassSpec, pkg: String, a: AttrSpec): Either[String, RebuildNested] = {
    {
      val bs = base(idRaw(a.id))
      val nm = plain(idRaw(a.id))
      val args = "B, Target, W"
      val guard = if (hasCond(a)) s"$pkg.${hasNm(bs)} (This)" else ""
      def wrap(st: String): String = if (guard.isEmpty) st else s"if $guard then $st end if;"
      if (isContents(a)) Left(wrap(s"$pkg.Builder.Put_$bs ($args);"))
      else if (a.cond.repeat != NoRepeat && a.dataType.isInstanceOf[UserType])
        Right(RebuildNested(a.dataType.asInstanceOf[UserType].classSpec.get, s"$pkg.Builder.Begin_$bs (B, W, Child);", "E", s"$pkg.Builder.End_$bs (B, Child);", guard, "W",
          Some(RebuildLoop(pkg, bs, if (a.cond.repeat == RepeatEos) Some(s"$pkg.Builder.Finish_$bs (B);") else None))))
      else if (a.cond.repeat == RepeatEos) Left(wrap(s"$pkg.Builder.Put_$bs ($args, Buffer, $pkg.${bs}_Elements (This, Buffer));"))
      else if (a.cond.repeat != NoRepeat) Left(wrap(s"if $pkg.${bs}_Count (This) > 0 then $pkg.Builder.Put_$bs ($args, Buffer, $pkg.${bs}_Elements (This, Buffer)); end if;"))
      else
        a.dataType match {
          case _: EnumType => Left(wrap(s"$pkg.Builder.Put_${bs}_Value ($args, $pkg.${bs}_Value (This));"))
          case _: FloatMultiType => Left(wrap(s"$pkg.Builder.Put_${bs}_Bits ($args, $pkg.${bs}_Bits (This));"))
          case _: BytesType | _: StrType => Left(wrap(s"$pkg.Builder.Put_$bs ($args, Buffer, $pkg.$nm (This));"))
          case ut: UserTypeInstream =>
            Right(RebuildNested(ut.classSpec.get, s"$pkg.Builder.Begin_$bs (B, W, Child);", s"$pkg.$nm (This)", s"$pkg.Builder.End_$bs (B, Child);", guard, "W", None))
          case ut: UserTypeFromBytes =>
            ut.bytes match {
              case BytesLimitType(_, None, false, None, None) =>
                Right(RebuildNested(ut.classSpec.get, s"$pkg.Builder.Begin_$bs (B, Target, W, Sub, Child);", s"$pkg.$nm (This)", s"$pkg.Builder.End_$bs (B, W, Sub, Child);", guard, "Sub", None))
              case _ =>
                Right(RebuildNested(ut.classSpec.get, s"$pkg.Builder.Begin_$bs (B, W, Child);", s"$pkg.$nm (This)", s"$pkg.Builder.End_$bs (B, Child);", guard, "W", None))
            }
          case _ => Left(wrap(s"$pkg.Builder.Put_$bs ($args, $pkg.$nm (This));"))
        }
    }
  }

  /** Whether the builder of the type has a field that is built with the builder of another type */
  private def hasNestedStep(cs: ClassSpec): Boolean = cs.seq.exists { a =>
    a.dataType match {
      case _: UserType => true
      case st: SwitchType => st.cases.values.exists(_.isInstanceOf[UserType])
      case _ => false
    }
  }

  /** The first step of the builder of a type */
  private def firstStep(c: ClassSpec): String = c.seq.headOption.map(a => "Step_" + base(idRaw(a.id))).getOrElse("Step_Done")

  /** The beginning of the comment of the type that has no builder: what the survey of the reasons looks for */
  private val NoBuilder = "There is no Builder:"

  /** The specification and the body of the package `Builder` of a type, or the comment that says why there is none */
  private def genBuilder(cs: ClassSpec): (List[String], List[String]) = {
    val saveLevel = level
    level += 1
    val made = madeFns.keySet.toSet
    try {
      def none(why: String) = (render(List(P(s"$NoBuilder ${why.stripSuffix(".")}.")), 3 * level) ++ List(""), Nil)
      builderWhy(cs) match {
        case Some(why) => none(why)
        case None =>
          try genBuilderOk(cs)
          catch { case e: AdaUnsupported => none(e.getMessage) }
      }
    } finally {
      level = saveLevel
      madeFns.keys.filterNot(made.contains).toList.foreach(madeFns.remove)
    }
  }

  private def genBuilderOk(cs: ClassSpec): (List[String], List[String]) = withNow(cs) {
    val seq = cs.seq.toList
    val steps = seq.map(a => "Step_" + base(idRaw(a.id)))
    val obs = builderObs(cs)
    // the values of nested values that the builder takes when the nested value is ended: by the field
    def nestedObs(a: AttrSpec): List[Obs] = obs.filter(o => o.from.isDefined && o.owner.id == a.id)
    def directObs(a: AttrSpec): Option[Obs] = obs.find(o => o.from.isEmpty && o.owner.id == a.id)
    // the expression over the components of the builder (in the body) and over what its observers give (in a contract)
    def given(code: String): String = builderGiven(code)
    // the step that comes when field j is reached, or `rest` if the field is not there
    def entry(j: Int, rest: String): String = {
      val a = seq(j)
      val count = a.cond.repeat match {
        case RepeatExpr(e) => Some(s"${KT}To_Count (${builderTranslate(cs, e).get}) > 0")
        case _ => None
      }
      val sw = a.dataType match {
        case st: SwitchType if !isContents(a) && !st.cases.contains(SwitchType.ELSE_CONST) =>
          List(st.cases.keys.map(kk => builderTranslate(cs, Ast.expr.Compare(st.on, Ast.cmpop.Eq, kk)).get).mkString("(", " or else ", ")"))
        case _ => Nil
      }
      val conds = a.cond.ifExpr.flatMap(e => builderTranslate(cs, e)).toList ++ sw ++ count.toList
      if (conds.isEmpty) steps(j) else s"(if ${conds.mkString(" and then ")} then ${steps(j)} else $rest)"
    }
    def chain(j: Int): String = if (j >= seq.size) "Step_Done" else entry(j, chain(j + 1))
    def isNested(a: AttrSpec): Boolean = !isContents(a) && a.cond.repeat == NoRepeat && a.dataType.isInstanceOf[UserType]
    def isSwitch(a: AttrSpec): Boolean = !isContents(a) && a.cond.repeat == NoRepeat && a.dataType.isInstanceOf[SwitchType]
    def isRepNested(a: AttrSpec): Boolean = a.cond.repeat != NoRepeat && !isContents(a) && a.dataType.isInstanceOf[UserType]
    def isRepCount(a: AttrSpec): Boolean = isRepNested(a) && a.cond.repeat.isInstanceOf[RepeatExpr]
    // the number of elements put so far of each repeated nested value with a count: the rest of the steps keep it
    def frameFor(i: Int): String =
      (builderParams(cs).map(pd => s" and then Given_${plain(idRaw(pd.id))} (B) = Given_${plain(idRaw(pd.id))} (B'Old)") ++
        seq.zipWithIndex.collect {
          case (b, j) if j != i && isRepCount(b) => s" and then Done_${base(idRaw(b.id))} (B) = Done_${base(idRaw(b.id))} (B'Old)"
        }).mkString + obs.filter(o => seq.indexWhere(_.id == o.owner.id) < i).map(o => s" and then Given_${o.name} (B) = Given_${o.name} (B'Old)").mkString
    val allSteps = seq.zipWithIndex.flatMap { case (a, i) => steps(i) :: (if (isNested(a) || isRepNested(a) || isSwitch(a)) List(steps(i) + "_End") else Nil) } :+ "Step_Done"
    val first = allSteps.head
    val spec = ListBuffer[String]()
    val body = ListBuffer[String]()
    val TgtDecl = s"Target : in out ${KT}Bytes; W : in out ${KW}Writer"
    val common = s"${KW}Is_Valid (W, Target)"
    val keep = s"${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Old, W)"
    def com(head: String, doc: DocSpec = DocSpec.EMPTY, after: List[String] = Nil): List[String] = describe(List(head), doc, after)
    def decl(name: String, params: String, pre0: String, post0: String, doc: List[String]): Unit = {
      val pre = if (params.contains("W : ") && !name.startsWith("Start")) pre0 + s" and then ${KW}Same_Window (Window (B), W)" else pre0
      val post = if (params.startsWith("B : in out T")) post0 + (" and then " + KW + "\"=\" (Window (B), Window (B'Old))") else post0
      val tagged = "(?:^|; )([A-Z][A-Za-z0-9_]*) : ".r.findAllMatchIn(params).map(_.group(1)).toList.flatMap { pn =>
        tag("param", pn, pn match {
          case "B" => "The builder; it must be at this step and is at the next one afterwards"
          case "Target" => "The bytes that W writes to"
          case "W" => "Where the bytes go; it must be a valid writer on Target"
          case "Item" => "The value of the field"
          case "Source" => "The bytes that Item is a part of"
          case "Sub" => "The writer over just the bytes of the value"
          case "Child" => "The builder of the value"
          case other => s"The value of the parameter `${other.toLowerCase}` of the type"
        })
      }
      spec ++= doc ++ ind(List("--") ++ tagged)
      spec += s"   procedure $name ($params)"
      spec += "   with"
      spec += "     Inline,"
      spec += s"     Pre  => $pre,"
      spec += s"     Post => $post;"
      spec += ""
    }
    def defn(name: String, params: String, stmts: List[String], unused: List[String] = Nil): Unit = {
      body += s"procedure $name ($params) is"
      unused.foreach(u => body += s"   pragma Warnings (Off, $u);")
      body += "begin"
      body ++= ind(stmts)
      body += s"end $name;"
      body += ""
    }
    spec ++= com(s"Builds a ${q(cs.nameAsStr)} field by field: the values are given in the order of the description, and the contract of each step says which one comes next",
      DocSpec.EMPTY, List("The bytes go to the writer that the caller passes, as for Write. A step puts the field and moves on, also where the writer has failed (it keeps the first failure)",
        "The value is not made in memory; to read it, parse the bytes that were written"))
    spec += "package Builder is"
    spec += ""
    val childPkgs = seq.flatMap(a => a.dataType match { case ut: UserType if isNested(a) || isRepNested(a) => List(userPkg(ut)); case st: SwitchType if isSwitch(a) => st.cases.values.toList.collect { case ut: UserType => userPkg(ut) }; case _ => Nil }).distinct
    spec ++= ind(com("The field that the builder expects next. Step_Done: the value is complete") ++ List("--") ++
      allSteps.flatMap(st => tag("enum", st,
        if (st == "Step_Done") "The value is complete"
        else if (st.endsWith("_End")) s"The caller has begun the value of the field ${q(st.stripPrefix("Step_").stripSuffix("_End").toLowerCase)} and ends it"
        else s"The field ${q(st.stripPrefix("Step_").toLowerCase)} comes next")))
    spec += s"   type Step is (${allSteps.mkString(", ")});"
    spec += ""
    childPkgs.foreach(p => spec += s"   use type $p.Builder.Step;")
    if (childPkgs.nonEmpty) spec += ""
    spec ++= ind(com(s"The state of a builder of a ${q(cs.nameAsStr)}: which step comes next, and the values that later steps depend on"))
    spec += "   type T is private;"
    spec += ""
    spec ++= ind(com("The step that the next operation must be"))
    spec += "   function Next_Step (B : T) return Step;"
    spec += ""
    spec ++= ind(com("The writer that the builder was started with, as it was then: the window of the target that every step writes to"))
    spec += s"   function Window (B : T) return ${KW}Writer;"
    spec += ""
    if (hasNestedStep(cs)) {
      spec ++= ind(com("The writer of the value that was begun last, as it was then: End_<Field> requires that the builder it is given has the same one, so that it is the builder of this value and not of another"))
      spec += s"   function Element_Start (B : T) return ${KW}Writer;"
      spec += ""
    }
    val bparams = builderParams(cs)
    bparams.foreach { pd =>
      val st = paramAda(pd)
      if (st != "Boolean") opTypes += st.stripPrefix(KT)
      spec ++= ind(com(s"The value that was given for the parameter ${q(idRaw(pd.id))}"))
      spec += s"   function Given_${plain(idRaw(pd.id))} (B : T) return $st;"
      spec += ""
    }
    obs.foreach { o =>
      if (o.ada != "Boolean") opTypes += o.ada.stripPrefix(KT)
      spec ++= ind(com(
        if (o.from.isEmpty) s"The value that was put for the field ${q(idRaw(o.owner.id))}, which a later expression reads. It is ${defaultOf(o.ada)} before"
        else s"The value of ${q(o.name.toLowerCase)} of the value of the field ${q(idRaw(o.owner.id))}, which a later expression reads. It is ${defaultOf(o.ada)} before the value is ended"))
      spec += s"   function Given_${o.name} (B : T) return ${o.ada};"
      spec += ""
    }
    seq.filter(isSwitch).foreach { a =>
      spec ++= ind(com(s"Which case of the field ${q(idRaw(a.id))} was begun: 1, 2, ... in the order of its types, 0 before"))
      spec += s"   function Chosen_${base(idRaw(a.id))} (B : T) return Natural;"
      spec += ""
    }
    seq.filter(isRepCount).foreach { a =>
      opTypes += "Length"
      spec ++= ind(com(s"The number of elements of the repeated field ${q(idRaw(a.id))} that were put so far"))
      spec += s"   function Done_${base(idRaw(a.id))} (B : T) return ${KT}Length;"
      spec += ""
    }
    spec ++= ind(com(s"Starts a value: the first step is $first") ++ List("--") ++ tag("param", "B", "The builder") ++
      tag("param", "W", "The writer that the steps write to; every step must be given a writer that covers the same bytes") ++
      bparams.flatMap(pd => tag("param", plain(idRaw(pd.id)), s"The value of the parameter ${q(idRaw(pd.id))} of the type")))
    val pdecl = bparams.map(pd => s"; ${plain(idRaw(pd.id))} : ${paramAda(pd)}").mkString
    val wdecl = s"; W : ${KW}Writer"
    spec += s"   procedure Start (B : out T$wdecl$pdecl)"
    spec += "   with"
    spec += "     Inline,"
    spec += s"     Post => Next_Step (B) = $first${(" and then " + KW + "\"=\" (Window (B), W)")}${bparams.map(pd => s" and then Given_${plain(idRaw(pd.id))} (B) = ${plain(idRaw(pd.id))}").mkString}${seq.filter(isRepCount).map(a => s" and then Done_${base(idRaw(a.id))} (B) = 0").mkString};"
    spec += ""
    body += s"procedure Start (B : out T$wdecl$pdecl) is"
    body += "begin"
    body += s"   B := (Current => $first${", Window => W"}${if (hasNestedStep(cs)) ", Element_Start => W" else ""}${bparams.map(pd => s", ${plain(idRaw(pd.id))} => ${plain(idRaw(pd.id))}").mkString}${obs.map(o => s", ${o.name} => ${defaultOf(o.ada)}").mkString}${seq.filter(isRepCount).map(a => s", Done_${base(idRaw(a.id))} => 0").mkString}${seq.filter(isSwitch).map(a => s", Chosen_${base(idRaw(a.id))} => 0").mkString});"
    body += "end Start;"
    body += ""
    seq.zipWithIndex.foreach { case (a, i) =>
      val step = steps(i)
      val k = idRaw(a.id)
      val bs = base(k)
      val dt = a.dataType
      val isObs = directObs(a).isDefined
      val nxtB = chain(i + 1)
      val nxtSpec = given(nxtB)
      val pre0 = s"Next_Step (B) = $step and then $common"
      val set = (if (isObs) List(s"B.${plain(k)} := Item;") else Nil) ++ List(s"B.Current := $nxtB;")
      val obsPost = if (isObs) s" and then Given_${plain(k)} (B) = Item" else ""
      val align =
        if (i == 0 && alignedTypes.contains(cs) && (dt match {
              case _: BitsType | _: BitsType1 => true
              case EnumType(_, _, _: BitsType) => true
              case _ => false
            })) List(s"${KW}Align_To_Byte (W);")
        else Nil
      val rcw = writeCtx(cs, new Scope, a.path)
      val frame = frameFor(i)
      val post = s"Next_Step (B) = $nxtSpec$obsPost and then $keep$frame"
      val params = s"B : in out T; $TgtDecl"
      def startArgs(ut: UserType): (String, String) = {
        val c = ut.classSpec.get
        val pairs = ut.args.zip(c.params).filter(ap => builderParams(c).contains(ap._2)).map { case (x, pd) => builderArg(cs, x, pd).get }
        (pairs.map(pr => ", " + pr._1).mkString, pairs.flatMap(_._2).map(g => s" and then (${given(g)})").mkString)
      }
      val wpar = s"W : ${KW}Writer;"
      val wst = ", W"
      def nested(ut: UserType, sfx: String, casePre0: String, chosen: Option[Int]): Unit = {
        val (sa, sx) = startArgs(ut)
        val casePre = casePre0 + sx
        val chosenPre = chosen.map(n => s" and then Chosen_$bs (B) = $n").getOrElse("")
        val chosenPost = chosen.map(n => s" and then Chosen_$bs (B) = $n").getOrElse("")
        val chosenSet = chosen.map(n => s"B.Chosen_$bs := $n;").toList
        val nobs = nestedObs(a)
        val nobsPost = nobs.map(o => s" and then Given_${o.name} (B) = ${userPkg(ut)}.Builder.Given_${o.from.get._2} (Child)").mkString
        val nobsSet = nobs.map(o => s"B.${o.name} := ${userPkg(ut)}.Builder.Given_${o.from.get._2} (Child);")
              val c = ut.classSpec.get
              val pkg = userPkg(ut)
              val endStep = step + "_End"
              val sized = ut match {
                case f: UserTypeFromBytes => f.bytes match { case BytesLimitType(size, None, false, None, None) => Some(size); case _ => None }
                case _ => None
              }
              sized match {
                case None =>
                  decl(s"Begin_$bs$sfx", s"B : in out T; $wpar Child : out $pkg.Builder.T", s"Next_Step (B) = $step$casePre",
                    s"Next_Step (B) = $endStep and then $pkg.Builder.Next_Step (Child) = $pkg.Builder.${firstStep(c)}${(" and then " + KW + "\"=\" (" + pkg + ".Builder.Window (Child), W)")} and then ${KW + "\"=\""} (Element_Start (B), W)${frameFor(i)}$chosenPost",
                    ind(com(s"Begins field ${q(k)}, ${whatIs(dt)}: the caller builds the value with the builder of its type, on the same writer, and then calls End_$bs$sfx", a.doc)))
                  defn(s"Begin_$bs$sfx", s"B : in out T; $wpar Child : out $pkg.Builder.T", List(s"B.Current := $endStep;", "B.Element_Start := W;") ++ chosenSet ++ List(s"$pkg.Builder.Start (Child$wst$sa);"))
                  val ps = s"B : in out T; Child : $pkg.Builder.T"
                  decl(s"End_$bs$sfx", ps, s"Next_Step (B) = $endStep and then $pkg.Builder.Next_Step (Child) = $pkg.Builder.Step_Done and then ${KW + "\"=\""} ($pkg.Builder.Window (Child), Element_Start (B))$chosenPre", s"Next_Step (B) = $nxtSpec$nobsPost${frameFor(i)}",
                    ind(com(s"Ends field ${q(k)}, ${whatIs(dt)}, which the caller built with the builder of its type, started by Begin_$bs$sfx, on the same writer", a.doc,
                      List("It requires that the value is complete"))))
                  defn(s"End_$bs$sfx", ps, nobsSet ++ set, List("Child"))
                case Some(sizeExpr) =>
                  val size = builderTranslate(cs, sizeExpr).get
                  opTypes += "Length"
                  val minSize = builderFixed(c).filter(_ > 0).map(n => s" and then ${KT}To_Size (${given(size)}) >= $n").getOrElse("")
                  val bps = s"B : in out T; $TgtDecl; Sub : out ${KW}Writer; Child : out $pkg.Builder.T"
                  decl(s"Begin_$bs$sfx", bps, s"$pre0$casePre$minSize",
                    s"Next_Step (B) = $endStep and then $pkg.Builder.Next_Step (Child) = $pkg.Builder.${firstStep(c)}${(" and then " + KW + "\"=\" (" + pkg + ".Builder.Window (Child), Sub)")} and then ${KW + "\"=\""} (Element_Start (B), Sub) and then ${KW}Is_Valid (W, Target) and then ${KW}Is_Valid (Sub, Target) and then ${KW}Same_Window (W'Old, W)${frameFor(i)}$chosenPost",
                    ind(com(s"Begins field ${q(k)}, ${whatIs(dt)}, which the description cuts from the stream with a size: moves W past the bytes, which are zero, and makes Sub a writer over just them",
                      a.doc, List("The caller builds the value with the builder of its type on Sub, and then calls End_" + bs,
                        "The size is the value that was given for the field it reads" + (if (minSize.nonEmpty) ", at least as large as the fixed size of the type" else "")))))
                  defn(s"Begin_$bs$sfx", bps, List(s"B.Current := $endStep;") ++ chosenSet ++ List(s"${KW}Subwriter (Target, W, ${KT}To_Size ($size), Sub);", "B.Element_Start := Sub;", s"$pkg.Builder.Start (Child${", Sub"}$sa);"))
                  val eps = s"B : in out T; W : in out ${KW}Writer; Sub : ${KW}Writer; Child : $pkg.Builder.T"
                  decl(s"End_$bs$sfx", eps, s"Next_Step (B) = $endStep and then $pkg.Builder.Next_Step (Child) = $pkg.Builder.Step_Done$chosenPre${s" and then ${KW}Same_Window ($pkg.Builder.Window (Child), Sub)"} and then ${KW + "\"=\""} ($pkg.Builder.Window (Child), Element_Start (B))",
                    s"Next_Step (B) = $nxtSpec$nobsPost and then ${KW}Same_Window (W'Old, W)${frameFor(i)}",
                    ind(com(s"Ends field ${q(k)}, ${whatIs(dt)}, which the caller built with the builder of its type on Sub, begun by Begin_$bs$sfx", a.doc,
                      List("It requires that the value is complete. The bytes that the value did not write stay zero", "If the writer Sub has failed, so has W"))))
                  defn(s"End_$bs$sfx", eps, List(s"${KW}Join (W, Sub);") ++ nobsSet ++ set, List("Child"))
              }
      }
      if (isContents(a)) {
        decl(s"Put_$bs", params, pre0, post, ind(com(s"Puts field ${q(k)}, the fixed bytes of the description")))
        defn(s"Put_$bs", params, align ++ List(s"${KW}Write_Bytes (Target, W, ${bs}_Expected);") ++ set)
      } else if (isRepNested(a)) {
        val ut = dt.asInstanceOf[UserType]
        val c = ut.classSpec.get
        val pkg = userPkg(ut)
        val endStep = step + "_End"
        val done = s"Done_$bs"
        val (sa, sx) = startArgs(ut)
        val count = a.cond.repeat match { case RepeatExpr(e) => builderTranslate(cs, e) ; case _ => None }
        opTypes += "Length"
        val roomSpec = count.map(n => s" and then $done (B) < ${KT}To_Count (${given(n)})").getOrElse("")
        decl(s"Begin_$bs", s"B : in out T; $wpar Child : out $pkg.Builder.T", s"Next_Step (B) = $step$roomSpec$sx",
          s"Next_Step (B) = $endStep and then $pkg.Builder.Next_Step (Child) = $pkg.Builder.${firstStep(c)}${(" and then " + KW + "\"=\" (" + pkg + ".Builder.Window (Child), W)")} and then ${KW + "\"=\""} (Element_Start (B), W)${if (count.isDefined) s" and then $done (B) = $done (B'Old)" else ""}${frameFor(i)}",
          ind(com(s"Begins an element of field ${q(k)}, ${whatIs(dt)} repeated: the caller builds the value with the builder of its type, on the same writer, and then calls End_$bs", a.doc)))
        defn(s"Begin_$bs", s"B : in out T; $wpar Child : out $pkg.Builder.T", List(s"B.Current := $endStep;", "B.Element_Start := W;", s"$pkg.Builder.Start (Child$wst$sa);"))
        val ps = s"B : in out T; Child : $pkg.Builder.T"
        count match {
          case Some(n) =>
            decl(s"End_$bs", ps, s"Next_Step (B) = $endStep and then $pkg.Builder.Next_Step (Child) = $pkg.Builder.Step_Done and then ${KW + "\"=\""} ($pkg.Builder.Window (Child), Element_Start (B))$roomSpec",
              s"$done (B) = $done (B'Old) + 1 and then Next_Step (B) = (if $done (B'Old) + 1 < ${KT}To_Count (${given(n)}) then $step else $nxtSpec)${frameFor(i)}",
              ind(com(s"Ends an element of field ${q(k)}, which the caller built with the builder of its type, begun by Begin_$bs", a.doc,
                List("It requires that the value is complete. The next step is the next element, or, after the last, the field after this one"))))
            defn(s"End_$bs", ps, List(s"B.$done := B.$done + 1;", s"B.Current := (if B.$done < ${KT}To_Count ($n) then $step else $nxtB);"), List("Child"))
          case None =>
            decl(s"End_$bs", ps, s"Next_Step (B) = $endStep and then $pkg.Builder.Next_Step (Child) = $pkg.Builder.Step_Done and then ${KW + "\"=\""} ($pkg.Builder.Window (Child), Element_Start (B))",
              s"Next_Step (B) = $step${frameFor(i)}",
              ind(com(s"Ends an element of field ${q(k)}, which the caller built with the builder of its type, begun by Begin_$bs", a.doc,
                List("It requires that the value is complete. Elements go on until the caller calls Finish_" + bs))))
            defn(s"End_$bs", ps, List(s"B.Current := $step;"), List("Child"))
            decl(s"Finish_$bs", "B : in out T", s"Next_Step (B) = $step", s"Next_Step (B) = $nxtSpec${frameFor(i)}",
              ind(com(s"Ends field ${q(k)}, ${whatIs(dt)} repeated to the end of the stream: the elements are all there")))
            defn(s"Finish_$bs", "B : in out T", set)
        }
      } else if (a.cond.repeat != NoRepeat) {
        val w = AdaTranslator.fixedElement(dt).get
        val count = a.cond.repeat match { case RepeatExpr(e) => builderTranslate(cs, e); case _ => None }
        opTypes += "Length"
        val ps = s"$params; Source : ${KT}Bytes; Item : ${KT}Slice"
        val sizeTerm = count.map(n => s" and then ${KT}Size (Item) / $w = ${KT}To_Count (${given(n)})").getOrElse("")
        decl(s"Put_$bs", ps, s"$pre0 and then ${KT}Within (Item, Source) and then ${KT}Size (Item) mod $w = 0$sizeTerm", post,
          ind(com(s"Puts the elements of field ${q(k)}, ${whatIs(dt)} repeated, from the bytes of Item in Source", a.doc,
            List(if (count.isDefined) s"Item has the bytes of as many elements of $w bytes as the description counts" else s"Item has the bytes of any number of elements of $w bytes"))))
        defn(s"Put_$bs", ps, align ++ List(s"${KW}Write_Bytes (Target, W, Source (Item.First .. Item.Last));") ++ set)
      } else
        dt match {
          case et: EnumType =>
            val spec0 = et.enumSpec.get
            val stored = storedType(dt, a.path)._1
            val bits = narrowBits(dt)
            if (bits.isDefined) opTypes += stored.stripPrefix(KT)
            val bitsPre = bits.map(w => { opTypes += "U64"; s" and then Item < 2 ** $w" }).getOrElse("")
            val vt = builderValid(cs, a, "Item").map(t => { opTypes += "S64"; s" and then ($t)" }).getOrElse("")
            decl(s"Put_${bs}_Value", s"$params; Item : $stored", pre0 + bitsPre + vt, post,
              ind(com(s"Puts field ${q(k)} as the integer that is in the data", a.doc, List("It need not be the number of a label of the enumeration" + (if (a.valid.isDefined) ", unless the description says so (`valid`)" else "")))))
            defn(s"Put_${bs}_Value", s"$params; Item : $stored", align ++ writeInt(dt, "Item", rcw) ++ set)
            if (!isWide(spec0) && stored != KT + "U64") {
              opTypes += "S64"
              val tyName = enumTypeName(spec0)
              val pkgPrefix = tyName.split('.').dropRight(1).mkString(".")
              val qual = if (pkgPrefix.isEmpty) "" else pkgPrefix + "."
              val range = bits match {
                case Some(w) => s"${qual}To_Integer (Item) in 0 .. 2 ** $w - 1"
                case None => s"${qual}To_Integer (Item) in ${KT}S64 ($stored'First) .. ${KT}S64 ($stored'Last)"
              }
              val s64 = stored == KT + "S64"
              val rhs = if (s64) s"${qual}To_Integer (Item)" else s"$stored (${qual}To_Integer (Item))"
              val vt2 = builderValid(cs, a, rhs).map(t => s" and then ($t)").getOrElse("")
              val postL = post.replace(s" and then Given_${plain(k)} (B) = Item", s" and then Given_${plain(k)} (B) = $rhs")
              val setL = set.map(x => if (x == s"B.${plain(k)} := Item;") s"B.${plain(k)} := $rhs;" else x)
              decl(s"Put_$bs", s"$params; Item : $tyName", pre0 + (if (s64 && bits.isEmpty) "" else s" and then $range") + vt2, postL,
                ind(com(s"Puts field ${q(k)} as a label of $tyName", a.doc)))
              defn(s"Put_$bs", s"$params; Item : $tyName", align ++ writeInt(dt, rhs, rcw) ++ setL)
            }
          case _: FloatMultiType =>
            val stored = storedType(dt, a.path)._1
            decl(s"Put_${bs}_Bits", s"$params; Item : $stored", pre0, post, ind(com(s"Puts field ${q(k)}, ${whatIs(dt)}, as the unsigned integer of its bits", a.doc)))
            defn(s"Put_${bs}_Bits", s"$params; Item : $stored", align ++ writeInt(dt, "Item", rcw) ++ set)
          case _ if w3Kind(dt).isDefined =>
            val stored = storedType(dt, a.path)._1
            val bits = narrowBits(dt)
            if (stored != "Boolean" && bits.isDefined) opTypes += stored.stripPrefix(KT)
            val bitsPre = bits.map(w => { opTypes += "U64"; s" and then Item < 2 ** $w" }).getOrElse("")
            val vt = builderValid(cs, a, "Item").map(t => { opTypes += "S64"; s" and then ($t)" }).getOrElse("")
            decl(s"Put_$bs", s"$params; Item : $stored", pre0 + bitsPre + vt, post,
              ind(com(s"Puts field ${q(k)}, ${whatIs(dt)}", a.doc, if (a.valid.isDefined) List("The description restricts the value (`valid`): the precondition says it") else Nil)))
            defn(s"Put_$bs", s"$params; Item : $stored", align ++ writeInt(dt, "Item", rcw) ++ set)
          case _ if builderBytes(dt).isDefined =>
            val f = builderBytes(dt).get
            val sizeB = f.size.map(e => builderTranslate(cs, e).get)
            val sizeS = sizeB.map(given)
            val encPre = f.enc.map(encodingName(_, a.path)).filter(_ != "Kaitai.Strings.Single_Byte").map(e => s" and then ${KStr}Is_Valid (Source, Item, $e)").getOrElse("")
            val src = "Source (Item.First .. Item.Last)"
            val none = "(1 .. 0 => 0)"
            val (sizePre, stmts, what) = f.bt match {
              case BytesLimitType(_, None, _, None, _) =>
                (s" and then ${KT}S64 (${KT}Size (Item)) = ${sizeS.get}", List(s"${KW}Write_Bytes (Target, W, $src);"), "The size of Item is the size that the description gives")
              case BytesLimitType(_, term, include, pad, _) =>
                val t = term.map(x => unsignedByte(x.head))
                val padByte = pad.getOrElse(t.get)
                val sz = s"${KT}To_Size (${sizeB.get})"
                val termPre = t.filter(_ => !include).map(x => s" and then not ${KW}Has_Byte ($src, $x)").getOrElse("")
                val body =
                  if (t.isDefined && pad.isDefined && pad.get != t.get && !include)
                    List(s"${KW}Write_Bytes (Target, W, $src);", s"if ${KT}Size (Item) < $sz then", s"   ${KW}Write_U1 (Target, W, ${t.get});",
                      s"   ${KW}Write_Padded (Target, W, $none, $sz - ${KT}Size (Item) - 1, $padByte);", "end if;")
                  else List(s"${KW}Write_Padded (Target, W, $src, $sz, $padByte);")
                (s" and then ${KT}S64 (${KT}Size (Item)) <= ${sizeS.get}$termPre", body,
                  "Item is at most as large as the size that the description gives, without the terminator, and the rest is filled")
              case BytesEosType(_, _, _, _) =>
                ("", List(s"${KW}Write_Bytes (Target, W, $src);"), "Item is all there is, up to the end of the stream")
              case BytesTerminatedType(term, include, consume, eosError, _) =>
                val t = unsignedByte(term.head)
                if (include) ("", List(s"${KW}Write_Bytes (Target, W, $src);"), "Item is the bytes up to and with the terminator, if there is one")
                else if (consume && eosError) (s" and then not ${KW}Has_Byte ($src, $t)", List(s"${KW}Write_Bytes_Term (Target, W, $src, $t);"), "Item does not hold the terminator, which is written after it")
                else if (consume) {
                  opTypes += "Length"
                  (s" and then not ${KW}Has_Byte ($src, $t)", List(s"${KW}Write_Bytes (Target, W, $src);", s"if ${KW}Remaining (W) > 0 then", s"   ${KW}Write_U1 (Target, W, $t);", "end if;"),
                    "Item does not hold the terminator, which is written after it if there is room (`eos-error: false`)")
                }
                else (s" and then not ${KW}Has_Byte ($src, $t)", List(s"${KW}Write_Bytes (Target, W, $src);") ++ writeTermLeft(t, eosError),
                  "Item does not hold the terminator, which is written after it and left for the next field to read")
            }
            if (sizePre.contains(s"${KT}S64 (")) opTypes += "S64"
            if (stmts.exists(_.contains("Size (Item) <"))) opTypes += "Length"
            val ps = s"$params; Source : ${KT}Bytes; Item : ${KT}Slice"
            decl(s"Put_$bs", ps, s"$pre0 and then ${KT}Within (Item, Source)$sizePre$encPre", post,
              ind(com(s"Puts field ${q(k)}, ${whatIs(dt)}, from the bytes of Item in Source", a.doc,
                List(what + (if (encPre.nonEmpty) ", and the bytes are valid in the encoding" else "")))))
            defn(s"Put_$bs", ps, align ++ stmts ++ set)
          case st: SwitchType =>
            val variants = switchVariants(st)
            val keyOf = (k: Ast.expr) => builderTranslate(cs, Ast.expr.Compare(st.on, Ast.cmpop.Eq, k)).get
            val labeled = st.cases.toList.filter(_._1 != SwitchType.ELSE_CONST).map(_._1)
            variants.zipWithIndex.foreach { case ((vdt, vn), n0) =>
              val keys = st.cases.toList.collect { case (kk, d) if d == vdt => kk }
              val test =
                if (keys.contains(SwitchType.ELSE_CONST)) labeled.filterNot(kk => st.cases(kk) == vdt).map(kk => s"not (${keyOf(kk)})").mkString(" and then ")
                else keys.map(keyOf).mkString(" or else ")
              val casePre = if (test.isEmpty) "" else s" and then (${given(test)})"
              nested(vdt.asInstanceOf[UserType], "_As_" + vn, casePre, Some(n0 + 1))
            }
          case ut: UserType => nested(ut, "", "", None)
          case other => throw new AdaUnsupported(s"type $other")
        }
    }
    spec += "private"
    spec += ""
    spec += "   type T is record"
    spec += s"      Current : Step := $first;"
    spec += s"      Window : ${KW}Writer;"
    if (hasNestedStep(cs)) spec += s"      Element_Start : ${KW}Writer;"
    bparams.foreach(pd => spec += s"      ${plain(idRaw(pd.id))} : ${paramAda(pd)} := ${defaultOf(paramAda(pd))};")
    seq.filter(isRepCount).foreach(a => spec += s"      Done_${base(idRaw(a.id))} : ${KT}Length := 0;")
    seq.filter(isSwitch).foreach(a => spec += s"      Chosen_${base(idRaw(a.id))} : Natural := 0;")
    obs.foreach(o => spec += s"      ${o.name} : ${o.ada} := ${defaultOf(o.ada)};")
    spec += "   end record;"
    spec += ""
    spec += "   function Next_Step (B : T) return Step"
    spec += "   is (B.Current);"
    spec += ""
    spec += s"   function Window (B : T) return ${KW}Writer"
    spec += "   is (B.Window);"
    spec += ""
    if (hasNestedStep(cs)) {
      spec += s"   function Element_Start (B : T) return ${KW}Writer"
      spec += "   is (B.Element_Start);"
      spec += ""
    }
    bparams.foreach { pd =>
      spec += s"   function Given_${plain(idRaw(pd.id))} (B : T) return ${paramAda(pd)}"
      spec += s"   is (B.${plain(idRaw(pd.id))});"
      spec += ""
    }
    seq.filter(isSwitch).foreach { a =>
      spec += s"   function Chosen_${base(idRaw(a.id))} (B : T) return Natural"
      spec += s"   is (B.Chosen_${base(idRaw(a.id))});"
      spec += ""
    }
    seq.filter(isRepCount).foreach { a =>
      spec += s"   function Done_${base(idRaw(a.id))} (B : T) return ${KT}Length"
      spec += s"   is (B.Done_${base(idRaw(a.id))});"
      spec += ""
    }
    obs.foreach { o =>
      spec += s"   function Given_${o.name} (B : T) return ${o.ada}"
      spec += s"   is (B.${o.name});"
      spec += ""
    }
    spec += "end Builder;"
    spec += ""
    val bodyAll = List("package body Builder is", "") ++ ind(body.toList) ++ List("end Builder;", "")
    (spec.toList, bodyAll)
  }

  private def genMembers(cs: ClassSpec, o: Out, sc: Scope): Unit = {
    val rc = RC("S", if (storesOrder(cs)) "Order" else "", sc, cs.path)
    // parameters
    keptParams(cs).foreach { p => guard(p.path)(genParamMember(p, cs, o, rc)) }
    wholeParams(cs).foreach { case (p, c) => genWholeParamMember(p, c, o) }
    certain.clear(); flagged.clear(); plan = Plan()
    // sequence
    cs.seq.zipWithIndex.foreach { case (a, i) =>
      val rcA = rc.copy(path = a.path)
      curSeqIdx = i
      guard(a.path)(planAttr(cs, a, i, rcA))
      preTaken = 0
      loopTaken = false
      guard(a.path)(genSeqAttr(cs, a, i == 0, o, rcA))
      // a generator that does not place the reads would let an expression use an instance that was never read
      if (plan.pre.nonEmpty && preTaken != 1 || plan.loop.nonEmpty && !loopTaken)
        fail(a.path, s"the field `${idRaw(a.id)}` needs a parse instance, and this kind of field has no place to read it")
      if (config.readWrite) {
        val two = bearing(cs)
        wmode = if (two) 1 else 0
        try guard(a.path)(genWriteAttr(cs, a, i == 0, o, writeCtx(cs, o.wscope, a.path)))
        finally wmode = 0
        if (two && streamCallees(a).exists(bearing)) {
          wmode = 2
          try guard(a.path)(genWriteInstancesOf(cs, a, o, writeCtx(cs, o.wscope2, a.path)))
          finally wmode = 0
        }
        if (needsRoot(cs) && !AdaTranslator.hasProcess(a.dataType) && dataClasses(a.dataType).exists(needsRoot)) {
          wmode = 3
          rootFrom = cs
          try guard(a.path)(genWriteInstancesOf(cs, a, o, writeCtx(cs, o.wscope3, a.path), root = true))
          finally wmode = 0
        }
      }
    }
    // instances
    curSeqIdx = Int.MaxValue
    cs.instances.values.foreach { inst =>
      provider.nowClass = cs
      inst match {
        case v: ValueInstanceSpec => guard(v.path)(genValueInstance(cs, v, o))
        case p: ParseInstanceSpec =>
          if (isKept(cs, p)) guard(p.path)(genKeptInstance(cs, p, o)) else guard(p.path)(genParseInstance(cs, p, o))
      }
    }
    plan = Plan()
    provider.nowClass = cs
    if (config.readWrite) genWriteInstances(cs, o)
    if (config.readWrite) genWriteRoot(cs, o)
  }

  private def accessor(
    o: Out,
    name: String,
    ret: String,
    pre: String,
    post: Option[String],
    body: String,
    params: String = "This : T",
    comment: List[String] = Nil
  ): Unit = {
    o.pub ++= ind(comment, 1)
    o.pub += s"   function $name ($params) return $ret"
    o.pub += s"   with Pre => $pre${post.map(p => s", Post => $p").getOrElse("")};"
    o.pub += ""
    o.privFuncs += s"function $name ($params) return $ret"
    o.privFuncs += s"is ($body);"
    o.privFuncs += ""
  }

  /** The accessor of a parameter that is kept as a whole value */
  private def genWholeParamMember(p: ParamDefSpec, c: ClassSpec, o: Out): Unit = {
    val nm = plain(idRaw(p.id))
    val pkg = {
      val u = UserTypeInstream(c.name, None)
      u.classSpec = Some(c)
      userPkg(u)
    }
    accessor(o, nm, wholeType(c), "Valid (This)", Some(s"$pkg.Valid ($nm'Result)"), s"This.$nm",
      comment = describe(List(s"Parameter ${q(idRaw(p.id))} of the type, a value of ${q(c.nameAsStr)} as it was given to Parse"), p.doc))
    o.valid += s"$pkg.Valid (This.$nm)"
    if (hasBelongs(c)) o.belongs += s"$pkg.Belongs_To (This.$nm, Buffer)"
  }

  private def genParamMember(p: ParamDefSpec, cs: ClassSpec, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(p.id))
    val bs = base(idRaw(p.id))
    val ada = guard(p.path)(paramAda(p))
    p.dataType match {
      case et: EnumType =>
        enumAccessors(o, nm, bs, ada, et, "Valid (This)", s"Parameter ${q(idRaw(p.id))}", "as the integer that was given to Parse",
          "The integer", p.doc, Nil)
      case _ =>
        accessor(o, nm, ada, "Valid (This)", None, s"This.$nm",
          comment = describe(List(s"Parameter ${q(idRaw(p.id))} of the type, as it was given to Parse"), p.doc))
    }
  }

  /**
    * The pair of accessors of an enumeration: the integer, `X_Value`, and the label, `X`. `subject` names what it is
    * (Field `kind`), `valueIs` what the integer is, `integer` how the integer is named in the sentence about the label.
    */
  private def enumAccessors(o: Out, nm: String, bs: String, ada: String, et: EnumType, pre: String, subject: String, valueIs: String,
                            integer: String, doc: DocSpec, requires: List[String], compName: Option[String] = None): Unit = {
    val comp = compName.getOrElse(nm)
    val spec = et.enumSpec.get
    val tyName = enumTypeName(spec)
    val pkgPrefix = tyName.split('.').dropRight(1).mkString(".")
    val q = if (pkgPrefix.isEmpty) "" else pkgPrefix + "."
    if (isWide(spec)) {
      // the integer is an unsigned one and goes to the functions as a U64
      if (!Set("U8", "U16", "U32", "U64").contains(ada.stripPrefix(KT)))
        throw new AdaUnsupported(s"enumeration ${spec.name.last} with a value beyond 63 bits on something that is not an unsigned integer")
      def asU64(x: String) = if (ada == KT + "U64") x else s"${KT}U64 ($x)"
      accessor(o, s"${bs}_Value", ada, pre, None, s"This.$comp", comment = describe(List(s"$subject $valueIs"), DocSpec.EMPTY, requires))
      accessor(o, nm, tyName, s"$pre and then ${q}Is_${enumTy(spec)} (${asU64(s"${bs}_Value (This)")})", None,
        s"${q}To_${enumTy(spec)} (${asU64(s"This.$comp")})", comment = labelComment(subject, tyName, q, spec, bs, integer, doc, requires))
      return
    }
    val t = guard(Nil)(tr.fromValue(et, s"${bs}_Value (This)", Nil))
    accessor(o, s"${bs}_Value", ada, pre, None, s"This.$comp", comment = describe(List(s"$subject $valueIs"), DocSpec.EMPTY, requires))
    val enumPre = (List(pre) ++ t.guards ++ List(s"${q}Is_${enumTy(spec)} (${t.code})")).mkString(" and then ")
    accessor(o, nm, tyName, enumPre, None, s"${q}To_${enumTy(spec)} (${t.code.replace(s"${bs}_Value (This)", s"This.$comp")})",
      comment = labelComment(subject, tyName, q, spec, bs, integer, doc, requires))
  }


  private def labelComment(subject: String, tyName: String, q: String, spec: EnumSpec, bs: String, integer: String, doc: DocSpec,
                           requires: List[String]): List[String] =
    describe(List(s"$subject as a label of $tyName"), doc,
      List(s"$integer need not be the number of a label: this function requires ${q}Is_${enumTy(spec)} of ${bs}_Value") ++ requires)

  // ----------------------------------------------------------------- seq attrs

  private def hasCond(a: AttrLikeSpec): Boolean = a.cond.ifExpr.isDefined

  private def wrapCond(a: AttrSpec, hasName: Option[String], stmts: List[String], rc: RC): List[String] = {
    preTaken += 1
    plan.pre ++ wrapCond0(a, hasName, stmts, rc)
  }

  private val UsesStream = "[(,] S[,)]".r

  /** The statements at the top level of `lines`; a compound statement is indented between its first and its last line */
  private def topStatements(lines: List[String]): List[List[String]] = {
    val out = ListBuffer[List[String]]()
    var cur = List[String]()
    def compound(l: String) = List("if ", "for ", "case ", "declare", "loop", "while ", "begin").exists(l.startsWith)
    lines.foreach { l =>
      cur = cur :+ l
      val top = !l.startsWith(" ")
      val done = if (compound(cur.head)) top && l.startsWith("end ") else l.endsWith(";")
      if (done) { out += cur; cur = Nil }
    }
    if (cur.nonEmpty) out += cur
    out.toList
  }

  private def wrapCond0(a: AttrSpec, hasName: Option[String], stmts: List[String], rc: RC): List[String] =
    a.cond.ifExpr match {
      case None => stmts
      case Some(c) =>
        val t = T(c, rc, "If")
        val inner = hasName.map(h => s"This.$h := True;").toList ++ stmts
        if (t.isLiteral && t.vt == VBool && t.code == "True") return inner
        rc.scope.needsInit = true
        if (t.isLiteral && t.vt == VBool) return Nil
        val ifs = List(s"if ${t.code} then") ++ ind(inner) ++ List("end if;")
        if (t.guards.isEmpty) ifs
        else List(s"if ${conjoin(t.guards)} then") ++ ind(ifs) ++ List("else", "   " + failStmt(rc, "Arithmetic_Error"), "end if;")
    }

  private def condParts(cs: ClassSpec, a: AttrSpec, o: Out): (String, String) = {
    val bs = base(idRaw(a.id))
    if (hasCond(a)) {
      o.comps += s"${hasNm(bs)} : Boolean := False;"
      o.pub ++= ind(describe(List(s"True if the field ${q(idRaw(a.id))} is there", "It has a condition (`if`) in the description, which Parse evaluated"),
        DocSpec.EMPTY) ++ List(s"function ${hasNm(bs)} (This : T) return Boolean", "with Pre => Valid (This);", ""))
      o.privFuncs += s"function ${hasNm(bs)} (This : T) return Boolean"
      o.privFuncs += s"is (This.${hasNm(bs)});"
      o.privFuncs += ""
      (s"Valid (This) and then ${hasNm(bs)} (This)", s"${hasNm(bs)}")
    } else ("Valid (This)", "")
  }

  private def validWrap(a: AttrSpec, term: String): String =
    if (hasCond(a)) s"(if This.${hasNm(base(idRaw(a.id)))} then $term)" else term

  private def genSeqAttr(cs: ClassSpec, a: AttrSpec, first: Boolean, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val firstAlign =
      if (first && alignedTypes.contains(cs) && a.cond.repeat == NoRepeat && (a.dataType match {
            case _: BitsType | _: BitsType1 => true
            case EnumType(_, _, _: BitsType) => true
            case _ => false
          }))
        List(s"${KS}Align_To_Byte (S);")
      else Nil
    if (isContents(a)) {
      val bytes = a.valid.get.asInstanceOf[ValidationEq].value.asInstanceOf[Ast.expr.List].elts.map(_.asInstanceOf[Ast.expr.IntNum].n.toInt)
      val cn = s"${bs}_Expected"
      o.bodyConsts += (if (bytes.isEmpty) s"$cn : constant ${KT}Bytes (1 .. 0) := (others => 0);"
                       else s"$cn : constant ${KT}Bytes := ${bytesLiteral(bytes)};")
      o.parse ++= wrapCond(a, None, List(s"${KS}Read_Contents (Buffer, S, $cn);"), rc)
      return
    }
    a.valid.foreach { v =>
      val sliceInts = a.cond.repeat != NoRepeat && (AdaTranslator.fixedElement(a.dataType).isDefined && (a.dataType match {
        case _: FloatMultiType | _: BitsType | _: BitsType1 | EnumType(_, _, _: BitsType) => false
        case _ => true
      }))
      // elements that are read one by one are checked as each is read
      val perElement = a.dataType match {
        case _: BytesType | _: StrType | _: BitsType | _: BitsType1 | EnumType(_, _, _: BitsType) => !AdaTranslator.hasProcess(a.dataType)
        case _ => false
      }
      if (a.cond.repeat != NoRepeat && !sliceInts && !perElement)
        throw new AdaUnsupported("`valid` on a repeated field that is not a repetition of integers of a fixed size, bytes, strings or bit fields")
    }
    if (a.cond.repeat != NoRepeat && AdaTranslator.hasProcess(a.dataType)) {
      genProcessedRepeat(cs, a, a.cond.repeat, o, rc)
      return
    }
    a.cond.repeat match {
      case NoRepeat =>
        a.dataType match {
          case st: SwitchType => genSwitch(cs, a, st, o, rc)
          case dt => genScalar(cs, a, dt, firstAlign, o, rc)
        }
      case rep =>
        genRepeat(cs, a, rep, o, rc)
    }
  }

  // -------------------------------------------------------------- processing

  /**
    * A repeated field with `process`: the elements that `Parse` goes over and the cursor delivers are the bytes of the
    * input, as for a field of bytes, and the procedure `X` of the field undoes the processing of one of them into an
    * array of the caller (and, for a field of a type, parses the value from there).
    */
  /** The bytes of a processed field as they are in the input: what a cursor of the repetition delivers and `Write` writes */
  private def rawTypeOf(dt: DataType): DataType = dt match {
    case ut: UserTypeFromBytes => ut.bytes
    case b: BytesType =>
      b match {
        case x: BytesLimitType => x.copy(process = None)
        case x: BytesEosType => x.copy(process = None)
        case x: BytesTerminatedType => x.copy(process = None)
      }
    case _ => unsupported("`process` on a string")
  }

  private def genProcessedRepeat(cs: ClassSpec, a: AttrSpec, rep: RepeatSpec, o: Out, rc: RC): Unit = {
    val rawT = rawTypeOf(a.dataType)
    val (pre, hasName) = condParts(cs, a, o)
    genRepeatCursor(cs, a, rawT, rep, pre, if (hasName.isEmpty) None else Some(hasName), a.doc, o, rc)
    genProcessed(cs, a, a.dataType, o, rc, repeated = true, preIn = pre, hasNameIn = hasName)
  }

  /**
    * A field with `process`: the bytes of the input are kept, and the accessor `X` undoes the processing into
    * an array of the caller; for a field of a type it parses the value from there.
    */
  private def genProcessed(cs: ClassSpec, a: AttrSpec, dt: DataType, o: Out, rc: RC, repeated: Boolean = false, preIn: String = "", hasNameIn: String = "", late: Boolean = false): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val (proc, bytesT, userT): (ProcessExpr, BytesType, Option[UserType]) = dt match {
      case b: BytesType => (b.process.get, b, None)
      case ut: UserTypeFromBytes => (ut.process.get, ut.bytes, Some(ut))
      case _ => unsupported("`process` on a string")
    }
    if (a.valid.isDefined) unsupported("`valid` on a field with `process`")
    val (pre, hasName) = if (repeated) (preIn, hasNameIn) else condParts(cs, a, o)
    // for a repeated field the bytes are an element that the cursor delivered, and the procedure takes it
    val raw =
      if (late) { if (lateDirect(cs)) s"This.${bs}_Raw" else s"${lateQual(cs)}${bs}_Raw (This)" }
      else if (repeated) "Raw" else s"This.$nm"
    val rawParam = if (repeated) s"Raw : ${KT}Slice; " else ""
    val rawSize = if (repeated) s"${KT}Size (Raw)" else s"${KT}Size (${bs}_Raw (This))"
    val rawName = if (repeated) "the raw element" else s"${bs}_Raw"
    val withinRaw = if (repeated) s" and then ${KT}Within (Raw, Buffer)" else ""
    if (!repeated && !late) {
      o.comps += s"$nm : ${KT}Slice;"
      o.belongs += s"${KT}Within ($raw, Buffer)"
    }
    opTypes += "Length"
    val k = idRaw(a.id)
    val there = if (hasName.isEmpty) Nil else List(s"Requires that it is there ($hasName)")
    val procName = proc match {
      case ProcessXor(_) => "xor"
      case ProcessRotate(true, _) => "rol"
      case ProcessRotate(false, _) => "ror"
      case ProcessCustom(name, _) => name.mkString(".")
      case _ => "zlib"
    }
    if (late) {
      // the bytes are kept as they are in the input; the operation of `Deferred` undoes the processing and parses the value
      o.comps += s"${bs}_Raw : ${KT}Slice;"
      o.belongs += s"${KT}Within (This.${bs}_Raw, Buffer)"
      o.unread += nm
      lateExports(cs, o, bs, pre, "field", sameCycle(cs, userT.get.classSpec.get), cut = true)
      o.parse ++= wrapCond(a, if (hasName.isEmpty) None else Some(hasName), readBytes(bytesT, s"This.${bs}_Raw", rc, defaultTarget = true), rc)
    } else if (!repeated) {
      o.unread += nm
      val rawIs = userT.map(u => s"the bytes of ${whatIs(u)}").getOrElse("bytes")
      accessor(o, s"${bs}_Raw", KT + "Slice", pre, None, raw,
        comment = describe(List(s"Field ${q(k)}, $rawIs as they are in the input, before the processing (`process: $procName`) is undone, " +
          s"as the slice of the buffer that holds them${coverText(bytesT)}"), DocSpec.EMPTY, List(s"$nm undoes the processing") ++ there))
      o.parse ++= wrapCond(a, if (hasName.isEmpty) None else Some(hasName), readBytes(bytesT, raw, rc, defaultTarget = false), rc)
    }

    // the procedure
    val sc = new Scope
    val rcP = RC("Sub", if (storesOrder(cs)) "This.Order" else "", sc, a.path)
    val rcKey = RC("Unavailable_Stream", if (storesOrder(cs)) "This.Order" else "", sc, a.path)
    val src = s"Buffer ($raw.First .. $raw.Last)"
    val isZlib = proc == ProcessZlib
    val isCustom = proc.isInstanceOf[ProcessCustom]
    val procNames = proc match { case ProcessCustom(name, _) => name; case _ => Nil }
    val zlibKinds = "Kaitai.Zlib."
    // The call of Decode of the package that the description names: the bytes, the arguments of the description, and
    // the array, `Last` and `Outcome`; the conditions under which the arguments are defined
    def customCall(dst: String, last: String): (List[String], List[String]) = proc match {
      case ProcessCustom(name, args) =>
        val pkg = processPackage(name)
        val ts = args.toList.zipWithIndex.map { case (e, i) =>
          val t = T(e, rcKey, "Arg", unique = true)
          val code = t.vt match {
            case VInt | VBool => t.code
            case VBytes => s"Buffer (${t.atom}.First .. ${t.atom}.Last)"
            case VBytesLit(_) => t.code
            case other => unsupported(s"argument ${i + 1} of the custom `process: ${name.mkString(".")}`, which is ${kindOf(other)}; only integers, booleans and bytes can be passed")
          }
          (code, t.guards)
        }
        (List(s"$pkg.Decode (${(List(src) ++ ts.map(_._1) ++ List(dst, last, "Outcome")).mkString(", ")});"), ts.flatMap(_._2))
      case _ => (Nil, Nil)
    }
    // the call of the processing from src into dst, and the conditions under which it is defined
    def processCall(dst: String): (List[String], List[String]) = proc match {
      case ProcessXor(key) =>
        val t = T(key, rcKey, "Key", unique = true)
        t.vt match {
          case VInt | VEnum(_) =>
            val (code, extra) = convertArg(t, KT + "U8", ParamDefSpec(a.path, NamedIdentifier("key"), Int1Type(false)))
            (List(s"Kaitai.Processing.Xor_One ($src, $code, $dst);"), t.guards ++ extra)
          case VBytes =>
            (List(s"Kaitai.Processing.Xor_Many ($src, Buffer (${t.atom}.First .. ${t.atom}.Last), $dst);"),
             t.guards ++ List(s"not ${KT}Is_Empty (${t.code})"))
          case VBytesLit(bs0) =>
            if (bs0.isEmpty) unsupported("`xor` with an empty key")
            (List(s"Kaitai.Processing.Xor_Many ($src, ${t.code}, $dst);"), t.guards)
          case other => unsupported(s"`xor` with a key of $other")
        }
      case ProcessRotate(left, amount) =>
        val t = T(amount, rcKey, "Amount", unique = true)
        t.vt match {
          case VInt | VEnum(_) =>
            if (t.isLiteral) {
              val n = (((t.lo % 8) + 8) % 8).toInt
              val k = if (left) n else (8 - n) % 8
              (List(s"Kaitai.Processing.Rotate_Left ($src, $k, $dst);"), Nil)
            } else {
              val m = s"Kaitai.Arithmetic.Modulo (${t.code}, 8)"
              val k = if (left) s"Integer ($m)" else s"Integer (8 - $m)"
              (List(s"Kaitai.Processing.Rotate_Left ($src, $k, $dst);"), t.guards)
            }
          case other => unsupported(s"`rol`/`ror` with an amount of $other")
        }
      case _ => unsupported("`process`")
    }
    val keyGuards: List[String] =
      if (isZlib) Nil else if (isCustom) customCall("Target", "Last")._2 else processCall("Target")._2
    val outcomeOfZlib = List(
      "case Inflated is",
      s"   when ${zlibKinds}Done =>",
      "      Outcome := Kaitai.Types.Success;",
      s"   when ${zlibKinds}Corrupt =>",
      "      Outcome := Kaitai.Types.Illegal_Sequence;",
      s"   when ${zlibKinds}Target_Full =>",
      "      Outcome := Kaitai.Types.Capacity_Exceeded;",
      "end case;"
    )
    userT match {
      case None =>
        val dst = "Target (Target'First .. Last)"
        val params = s"This : T; Buffer : ${KT}Bytes; ${rawParam}Target : in out ${KT}Bytes; Last : out ${KT}Length; Outcome : out ${KT}Status_Kind"
        val post =
          if (isZlib || isCustom)
            s"Last >= Target'First - 1 and then Last - (Target'First - 1) <= ${KT}Length (Target'Length) and then (if Outcome /= ${KT}Success then Last = Target'First - 1)"
          else s"(if Outcome = ${KT}Success then Last = Target'First + $rawSize - 1 else Last = Target'First - 1)"
        opTypes += "Status_Kind"
        val notUsable = if (isZlib) "Illegal_Sequence if the data are not valid zlib data"
                        else if (isCustom) "Arithmetic_Error if an argument of the process is not defined"
                        else if (procName == "xor") "Arithmetic_Error if the key is not defined or not usable (an integer outside 0 .. 255, or no bytes)"
                        else "Arithmetic_Error if the expression of the amount is not defined"
        o.pub ++= ind(describe(List(s"Field ${q(k)}, the bytes of $rawName with the processing (`process: $procName`) undone, written to Target (Target'First .. Last)"),
          a.doc, List(s"Parse does not do this: the procedure does it at every call, and This does not keep the result") ++ there) ++
          tag("param", "This", "The value that has the field") ++
          tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
          (if (repeated) tag("param", "Raw", "An element that Next of the field delivered") else Nil) ++
          tag("param", "Target", "Where the result goes, from Target'First, which must be at least 1. It must have room for " +
            (if (isZlib) "the inflated bytes" else if (isCustom) s"the bytes that Decode of ${processPackage(procNames)} delivers" else s"as many bytes as $rawName has")) ++
          tag("param", "Last", "The index in Target of the last byte of the result: Target'First - 1 if the result is empty or Outcome is not Success") ++
          tag("param", "Outcome", (List("Success", "Capacity_Exceeded if Target is too small") ++
            (if (isZlib || keyGuards.nonEmpty) List(notUsable) else Nil) ++
            (if (isCustom) List(s"or else why Decode of ${processPackage(procNames)} did not accept the bytes") else Nil)).mkString(", ")) ++ List(
          s"procedure $nm ($params)", "with",
          s"  Pre  => $pre and then Belongs_To (This, Buffer)$withinRaw and then Target'First >= 1,",
          s"  Post => $post;", ""))
        val stmts: List[String] =
          if (isZlib)
            List(s"${zlibKinds}Inflate ($src, Target, Last, Inflated);") ++ outcomeOfZlib
          else if (isCustom) {
            val (call, gs) = customCall("Target", "Last")
            if (gs.isEmpty) call
            else List(s"if ${conjoin(gs)} then") ++ ind(call) ++
              List("else", "   Last := Target'First - 1;", s"   Outcome := ${KT}Arithmetic_Error;", "end if;")
          } else {
            val (call, gs) = processCall(dst)
            val work =
              if (gs.isEmpty) call ++ List(s"Outcome := ${KT}Success;")
              else List(s"if ${conjoin(gs)} then") ++ ind(call ++ List(s"Outcome := ${KT}Success;")) ++
                List("else", s"   Last := Target'First - 1;", s"   Outcome := ${KT}Arithmetic_Error;", "end if;")
            List(
              s"if ${KT}Size ($raw) > Target'Length then",
              "   Last := Target'First - 1;",
              s"   Outcome := ${KT}Capacity_Exceeded;",
              s"elsif ${KT}Is_Empty ($raw) then",
              "   Last := Target'First - 1;",
              s"   Outcome := ${KT}Success;",
              "else",
              s"   Last := Target'First + (${KT}Size ($raw) - 1);") ++ ind(work) ++ List("end if;")
          }
        val decls = (if (isZlib) List(s"Inflated : ${zlibKinds}Result_Kind;") else Nil) ++ sc.decls.toList
        val unref = (if (stmts.exists(_.contains("Buffer"))) Nil else List("pragma Warnings (Off, Buffer);")) ++
          (if (repeated && !stmts.exists(_.contains("This"))) List("pragma Warnings (Off, This);") else Nil)
        o.bodyAfter ++= List(s"procedure $nm ($params) is") ++ ind(decls ++ unref) ++ List("begin") ++ ind(stmts) ++ List(s"end $nm;", "")
      case Some(ut) if late =>
        val y = ut.classSpec.get
        val yq = lateQual(y)
        val oq = lateQual(cs)
        val deep = sameCycle(cs, y)
        val belongsOk = hasBelongs(y)
        val name = takeLateName(a.path, if (lateDirect(cs)) nm else latePfx(cs) + bs)
        val depth = if (lateDirect(cs)) "This.Depth" else s"${oq}Depth (This)"
        val preQ = s"${oq}Valid (This)" + (if (hasName.isEmpty) "" else s" and then $oq$hasName (This)") + s" and then ${oq}Belongs_To (This, Buffer)"
        val params = s"This : ${oq}T; Buffer : ${KT}Bytes; Storage : in out ${KT}Bytes; Result : out ${yq}T; Outcome : out ${KT}Status_Kind"
        opTypes += "Status_Kind"
        val notUsable = if (isZlib) "Illegal_Sequence if the data are not valid zlib data"
                        else if (isCustom) "Arithmetic_Error if an argument of the process is not defined"
                        else if (procName == "xor") "Arithmetic_Error if the key is not defined or not usable (an integer outside 0 .. 255, or no bytes)"
                        else "Arithmetic_Error if the expression of the amount is not defined"
        val spec = ind(describe(List(s"Field ${q(k)} of ${q(cs.nameAsStr)}, ${whatIs(ut)}: the bytes of ${bs}_Raw with the processing (`process: $procName`) undone into Storage, and the value parsed from there"),
          a.doc, List("Parse does not do this: the procedure does it at every call, and This does not keep the result", lateWhy(cs, a)) ++ there) ++
          tag("param", "This", "The value that has the field") ++
          tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
          tag("param", "Storage", "Where the processed bytes go, from Storage'First, which must be at least 1. It must have room for " +
            (if (isZlib) "the inflated bytes" else if (isCustom) s"the bytes that Decode of ${processPackage(procNames)} delivers" else s"as many bytes as ${bs}_Raw has")) ++
          tag("param", "Result", "The value. Valid if and only if Outcome is Success" +
            (if (belongsOk) ". It refers to Storage, not to Buffer, so Storage must stay unchanged while Result is used" else "")) ++
          tag("param", "Outcome", "Success, Capacity_Exceeded if Storage is too small, " +
            (if (isZlib) "Illegal_Sequence if the data are not valid zlib data, " else if (keyGuards.nonEmpty) notUsable + ", " else "") +
            (if (isCustom) s"why Decode of ${processPackage(procNames)} did not accept the bytes, or else why" else "or else why") +
            " the value was not accepted") ++ List(
          s"procedure $name ($params)", "with",
          s"  Pre  => $preQ and then Storage'First >= 1,",
          s"  Post => ${yq}Valid (Result) = (Outcome = ${KT}Success)" + (if (belongsOk) s" and then ${yq}Belongs_To (Result, Storage);" else ";"), ""))
        val dst = "Storage (Storage'First .. Last)"
        if (ut.args.nonEmpty || y.params.nonEmpty || refsOf(y).nonEmpty)
          unsupported("a parameter of the type of a field with `process` that is parsed late")
        val callArgsText = List("Result", "Storage", "Sub").mkString(", ")
        val parseCall =
          if (deep) List(s"if $depth > 0 then", s"   ${yq}Parse ($callArgsText, $depth - 1);", "else",
            s"   ${KS}Fail (Sub, ${KT}Limit_Exceeded);", s"   ${yq}Parse ($callArgsText, 0);", "end if;")
          else List(s"${yq}Parse (${(List("Result", "Storage", "Sub") ++ maxDepthArg(cs, y)).mkString(", ")});")
        val parseStmts = List(s"Sub := ${KS}Open (Storage (Storage'First .. Last));") ++ parseCall ++ List(s"Outcome := ${KS}Status (Sub);")
        val stmts: List[String] =
          if (isZlib)
            List(s"${zlibKinds}Inflate ($src, Storage, Last, Inflated);", "case Inflated is", s"   when ${zlibKinds}Done =>") ++ ind(parseStmts, 2) ++
              List(s"   when ${zlibKinds}Corrupt =>", "      Result := None;", s"      Outcome := ${KT}Illegal_Sequence;",
                s"   when ${zlibKinds}Target_Full =>", "      Result := None;", s"      Outcome := ${KT}Capacity_Exceeded;", "end case;")
          else if (isCustom) {
            val (call, gs) = customCall("Storage", "Last")
            val work = call ++ List(s"if Outcome = ${KT}Success then") ++ ind(parseStmts) ++ List("else", "   Result := None;", "end if;")
            if (gs.isEmpty) work
            else List(s"if ${conjoin(gs)} then") ++ ind(work) ++ List("else", "   Result := None;", s"   Outcome := ${KT}Arithmetic_Error;", "end if;")
          } else {
            val (call, gs) = processCall(dst)
            val work = List(s"if not ${KT}Is_Empty ($raw) then") ++ ind(call) ++ List("end if;") ++ parseStmts
            val guardedWork =
              if (gs.isEmpty) work
              else List(s"if ${conjoin(gs)} then") ++ ind(work) ++ List("else", "   Result := None;", s"   Outcome := ${KT}Arithmetic_Error;", "end if;")
            List(s"if ${KT}Size ($raw) > Storage'Length then", "   Result := None;", s"   Outcome := ${KT}Capacity_Exceeded;", "else",
              s"   Last := Storage'First + ${KT}Size ($raw) - 1;") ++ ind(guardedWork) ++ List("end if;")
          }
        val decls = List(s"Last : ${KT}Length;", s"Sub : ${KS}Stream;", s"None : ${yq}T;") ++
          (if (isZlib) List(s"Inflated : ${zlibKinds}Result_Kind;") else Nil) ++ sc.decls.toList
        val unref = if (stmts.exists(_.contains("Buffer"))) Nil else List("pragma Warnings (Off, Buffer);")
        lateParts += LatePart(cs, spec, Nil, List(s"procedure $name ($params) is") ++ ind(decls ++ unref) ++ List("begin") ++ ind(stmts) ++ List(s"end $name;", ""))
      case Some(ut) =>
        val pkg = qualOf(ut.classSpec.get)
        val belongsOk = hasBelongs(ut.classSpec.get)
        val params = s"This : T; Buffer : ${KT}Bytes; ${rawParam}Storage : in out ${KT}Bytes; Result : out ${userPkg(ut)}.T; Outcome : out ${KT}Status_Kind"
        opTypes += "Status_Kind"
        val notUsable = if (isZlib) "Illegal_Sequence if the data are not valid zlib data"
                        else if (isCustom) "Arithmetic_Error if an argument of the process is not defined"
                        else if (procName == "xor") "Arithmetic_Error if the key is not defined or not usable (an integer outside 0 .. 255, or no bytes)"
                        else "Arithmetic_Error if the expression of the amount is not defined"
        o.pub ++= ind(describe(List(s"Field ${q(k)}, ${whatIs(ut)}: the bytes of $rawName with the processing (`process: $procName`) undone into Storage, and the value parsed from there"),
          a.doc, List(s"Parse does not do this: the procedure does it at every call, and This does not keep the result") ++ there) ++
          tag("param", "This", "The value that has the field") ++
          tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
          (if (repeated) tag("param", "Raw", "An element that Next of the field delivered") else Nil) ++
          tag("param", "Storage", "Where the processed bytes go, from Storage'First, which must be at least 1. It must have room for " +
            (if (isZlib) "the inflated bytes" else if (isCustom) s"the bytes that Decode of ${processPackage(procNames)} delivers" else s"as many bytes as $rawName has")) ++
          tag("param", "Result", "The value. Valid if and only if Outcome is Success" +
            (if (belongsOk) ". It refers to Storage, not to Buffer, so Storage must stay unchanged while Result is used" else "")) ++
          tag("param", "Outcome", "Success, Capacity_Exceeded if Storage is too small, " +
            (if (isZlib) "Illegal_Sequence if the data are not valid zlib data, " else if (keyGuards.nonEmpty) notUsable + ", " else "") +
            (if (isCustom) s"why Decode of ${processPackage(procNames)} did not accept the bytes, or else why" else "or else why") +
            " the value was not accepted") ++ List(
          s"procedure $nm ($params)", "with",
          s"  Pre  => $pre and then Belongs_To (This, Buffer)$withinRaw and then Storage'First >= 1,",
          s"  Post => $pkg" + s"Valid (Result) = (Outcome = ${KT}Success)" + (if (belongsOk) s" and then ${pkg}Belongs_To (Result, Storage);" else ";"), ""))
        val dst = "Storage (Storage'First .. Last)"
        val (pcs, args) = callArgs(ut, rcP)
        // a value of a type of the cycle is parsed with Depth - 1, which the type refuses where Depth is 0
        val costed = args.contains("This.Depth - 1")
        val parseCall = s"${pkg}Parse (${(List("Result", "Storage", "Sub") ++ args).mkString(", ")});"
        val parseAtZero = s"${pkg}Parse (${(List("Result", "Storage", "Sub") ++ args.map(x => if (x == "This.Depth - 1") "0" else x)).mkString(", ")});"
        val parseStmts = List(s"Sub := ${KS}Open (Storage (Storage'First .. Last));") ++ pcs ++
          (if (costed) List("if This.Depth > 0 then", "   " + parseCall, "else", s"   ${KS}Fail (Sub, ${KT}Limit_Exceeded);", "   " + parseAtZero, "end if;")
           else List(parseCall)) ++ List(s"Outcome := ${KS}Status (Sub);")
        val stmts: List[String] =
          if (isZlib)
            List(s"${zlibKinds}Inflate ($src, Storage, Last, Inflated);", "case Inflated is", s"   when ${zlibKinds}Done =>") ++ ind(parseStmts, 2) ++
              List(s"   when ${zlibKinds}Corrupt =>", "      Result := None;", s"      Outcome := ${KT}Illegal_Sequence;",
                s"   when ${zlibKinds}Target_Full =>", "      Result := None;", s"      Outcome := ${KT}Capacity_Exceeded;", "end case;")
          else if (isCustom) {
            val (call, gs) = customCall("Storage", "Last")
            val work = call ++ List(s"if Outcome = ${KT}Success then") ++ ind(parseStmts) ++ List("else", "   Result := None;", "end if;")
            if (gs.isEmpty) work
            else List(s"if ${conjoin(gs)} then") ++ ind(work) ++ List("else", "   Result := None;", s"   Outcome := ${KT}Arithmetic_Error;", "end if;")
          } else {
            val (call, gs) = processCall(dst)
            val work = List(s"if not ${KT}Is_Empty ($raw) then") ++ ind(call) ++ List("end if;") ++ parseStmts
            val guardedWork =
              if (gs.isEmpty) work
              else List(s"if ${conjoin(gs)} then") ++ ind(work) ++ List("else", "   Result := None;", s"   Outcome := ${KT}Arithmetic_Error;", "end if;")
            List(s"if ${KT}Size ($raw) > Storage'Length then", "   Result := None;", s"   Outcome := ${KT}Capacity_Exceeded;", "else",
              s"   Last := Storage'First + ${KT}Size ($raw) - 1;") ++ ind(guardedWork) ++ List("end if;")
          }
        val decls = List(s"Last : ${KT}Length;", s"Sub : ${KS}Stream;", s"None : ${userPkg(ut)}.T;") ++
          (if (isZlib) List(s"Inflated : ${zlibKinds}Result_Kind;") else Nil) ++ sc.decls.toList ++
          (if (repeated && !stmts.exists(_.contains("This"))) List("pragma Warnings (Off, This);") else Nil)
        o.bodyAfter ++= List(s"procedure $nm ($params) is") ++ ind(decls) ++ List("begin") ++ ind(stmts) ++ List(s"end $nm;", "")
    }
    if (o.bodyAfter.exists(_.contains("Unavailable_Stream"))) unsupported("`_io` in an argument of a processed field")
  }

  /** A field of the type of the record itself: not kept, parsed again when asked for. */
  private def genSelfField(cs: ClassSpec, a: AttrSpec, ut: UserType, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val (pre, hasName) = condParts(cs, a, o)
    if (a.valid.isDefined) unsupported("`valid` on a field of its own type")
    opTypes += "Status_Kind"
    o.comps += s"${bs}_Io : ${KS}Stream;"
    o.belongs += s"${KS}Is_Valid (This.${bs}_Io, Buffer)"
    // `Write` needs the bytes of the cut, with which it writes what the type does not read (only a terminator: a field
    // that is cut with a size and a terminator or padding is not written where the types contain each other)
    val selfCut: Option[BytesTerminatedType] = ut match {
      case u: UserTypeFromBytes if config.readWrite && u.process.isEmpty =>
        u.bytes match { case t: BytesTerminatedType if t.terminator.size == 1 => Some(t); case _ => None }
      case _ => None
    }
    selfCut.foreach { _ =>
      o.comps += s"${bs}_Raw : ${KT}Slice;"
      o.belongs += s"${KT}Within (This.${bs}_Raw, Buffer)"
      if (cs.name.size > 1) lateExports(cs, o, bs, pre, "field", false, cut = true)
    }
    val k = idRaw(a.id)
    val there = if (hasName.isEmpty) Nil else List(s"Requires that it is there ($hasName)")
    o.rereads += nm
    o.pub ++= ind(describe(List(s"Field ${q(k)}, ${whatIs(ut)} (the type itself)"), a.doc,
      List("It is not kept in This: Parse has gone over it once, and this procedure parses it again at every call") ++ there) ++
      tag("param", "This", "The value that has the field") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "Result", "The field. Valid if and only if Outcome is Success") ++
      tag("param", "Outcome", "Success, or why the value was not accepted") ++ List(
      s"procedure $nm (This : T; Buffer : ${KT}Bytes; Result : out T; Outcome : out ${KT}Status_Kind)",
      "with",
      s"  Pre  => $pre and then Belongs_To (This, Buffer),",
      s"  Post => Valid (Result) = (Outcome = ${KT}Success) and then Belongs_To (Result, Buffer);", ""))
    val helper = s"Parse_${bs}_Element"
    val elScope = new Scope
    val inHelperRc = RC("S", if (storesOrder(cs)) "This.Order" else "", elScope, a.path)
    val elemStmts = readValue(ut, "Element", inHelperRc, defaultTarget = true)
    val helperSpec = s"procedure $helper (Buffer : ${KT}Bytes; S : in out ${KS}Stream; This : T; Element : out T)"
    o.bodyBefore ++= List(s"--  Parse the field $nm", helperSpec, "with", s"  Pre  => ${KS}Is_Valid (S, Buffer),",
      s"  Post => ${KS}Is_Valid (S, Buffer) and then ${KS}Advanced (S'Old, S) and then Valid (Element) = ${KS}OK (S) and then Belongs_To (Element, Buffer),",
      "  Subprogram_Variant => (Decreases => This.Depth, Decreases => 0);", "")
    o.bodyBefore ++= List(s"$helperSpec is") ++ ind(elScope.decls.toList) ++ List("begin") ++ ind(elemStmts) ++ List(s"end $helper;", "")
    o.bodyAfter ++= List(
      s"procedure $nm (This : T; Buffer : ${KT}Bytes; Result : out T; Outcome : out ${KT}Status_Kind) is",
      s"   L : ${KS}Stream := This.${bs}_Io;",
      "begin",
      s"   $helper (Buffer, L, This, Result);",
      s"   Outcome := ${KS}Status (L);",
      s"end $nm;", "")
    val el = rc.scope.fresh("Element")
    rc.scope.decls += s"$el : T;"
    rc.scope.passesThis = true
    o.parse ++= wrapCond(a, if (hasName.isEmpty) None else Some(hasName),
      List(s"This.${bs}_Io := S;", s"$helper (Buffer, S, This, $el);") ++
      // what was consumed is the cut, and the terminator after it if there was one (the cut has none in it)
      selfCut.toList.flatMap { t =>
        opTypes += "U8"
        opTypes += "Length"
        List(s"This.${bs}_Raw := ${KS}Between (This.${bs}_Io, S);") ++
          (if (t.consume && !t.include)
             List(s"if ${KT}Size (This.${bs}_Raw) > 0 and then Buffer (This.${bs}_Raw.Last) = ${unsignedByte(t.terminator.head)} then",
               s"   This.${bs}_Raw.Last := This.${bs}_Raw.Last - 1;", "end if;")
           else Nil)
      } ++
      List(s"if not Valid ($el) then", "   " + failStmt(rc, "Limit_Exceeded"), "end if;"), rc)
  }

  // ---------------------------------------------------------------- late parts

  /** The late parts of the description of the type are in a child package of the description, not in a nested package */
  private def lateInChildOf(cs: ClassSpec): Boolean = cycles.homeChild.contains(classFile(cs))

  /** The late parts of the description are in a child package of the description, not in a nested package */
  private def lateInChild: Boolean = lateInChildOf(topClass)

  /** The operations of a late part read the private part of the type: it is the top-level type, and they are in a child */
  private def lateDirect(cs: ClassSpec): Boolean = cs.name.size == 1 && lateInChildOf(cs)

  /** How the package `Deferred` names the package of a type: a type of this description by its package, one of another by its full name */
  private def lateQual(c: ClassSpec): String =
    if (lateInChild || classFile(c) != classFile(topClass)) fullPackageOf(c) + "."
    else if (c eq topClass) ""
    else packageOf(c) + "."

  /** The prefix of the names in `Deferred` for the parts of a type: its package name, none for the top-level type in a child package */
  private def latePfx(cs: ClassSpec): String =
    if (cs.name.size > 1) cs.name.tail.map(base).mkString("_") + "_"
    else if (lateInChildOf(cs)) ""
    else base(cs.name.head) + "_"

  /** The type has the parameter `Depth` (it contains itself, or is one of a group of types that contain each other) */
  def hasDepth(cs: ClassSpec): Boolean = isRecursive(cs)

  /** The names of the operations of the package `Deferred` that parse a field, or the elements of a repeated field, late */
  case class LateNames(pkg: String, isLibraryUnit: Boolean, accessor: String, cursor: String, first: String, hasElement: String, next: String, belongsTo: String)

  /** For the dump programs of the tests: where a field or repeated field is parsed late, and what the operations are called */
  def lateNames(cs: ClassSpec, a: AttrLikeSpec): Option[LateNames] =
    if (!(isConverted(cs, a) || isLate(cs, a))) None
    else {
      val bs = base(idRaw(a.id))
      val pfx = latePfx(cs)
      val p = pfx + bs
      Some(LateNames(base(classFile(cs)) + ".Deferred", lateInChildOf(cs), if (lateDirect(cs)) plainIn(cs, idRaw(a.id)) else p, s"${p}_Cursor", s"${p}_First",
        s"${p}_Has_Element", s"${p}_Next", s"${p}_Belongs_To"))
    }

  /** The text of the visible part, the private part and the body that the late parts of the types contribute */
  private case class LatePart(owner: ClassSpec, spec: List[String], priv: List[String], body: List[String])
  private val lateParts = ListBuffer[LatePart]()

  /** The names that the operations of the late parts took, to see that none is taken twice */
  private val lateNames = mutable.Set[String]()

  private def takeLateName(path: List[String], n: String): String = {
    if (!lateNames.add(n.toLowerCase)) fail(path, s"the name `$n` of an operation of the package Deferred is taken twice (a type and a field whose names run together)")
    n
  }

  /** The argument for `Depth` of a parser whose type is not in the group of types that parse each other with the caller */
  private def maxDepthArg(caller: ClassSpec, callee: ClassSpec): List[String] =
    if (!isRecursive(callee)) Nil
    else List(if (classFile(callee) == classFile(caller)) "Max_Depth" else base(classFile(callee)) + ".Max_Depth")

  // ------------------------------------------------- Write where the types contain each other

  /** `Write` of the type has the parameter `Depth`, as `Parse` has it where it recurses */
  private def writeHasDepth(cs: ClassSpec): Boolean = parseRecurses(cs)

  /** The argument for `Depth` of `Write` of `callee` where `Write` of `caller` calls it; `costed`: the use costs a level */
  private def writeDepthArg(caller: ClassSpec, callee: ClassSpec, costed: Boolean): List[String] =
    if (!writeHasDepth(callee)) Nil
    else if (sameCycle(caller, callee)) List(if (costed) "Depth - 1" else "Depth")
    else List(if (classFile(callee) == classFile(caller)) "Max_Depth" else base(classFile(callee)) + ".Max_Depth")

  /** The user types of a field, of the elements of a repeated field, and of the cases of a switch */
  private def calleesOf(a: AttrLikeSpec): List[ClassSpec] = {
    def ofType(dt: DataType): List[ClassSpec] = dt match {
      case ut: UserType => ut.classSpec.toList
      case st: SwitchType => st.cases.values.toList.flatMap(ofType)
      case _ => Nil
    }
    ofType(a.dataType)
  }

  /** The field, or the repeated field, is parsed late: its operations are in the package `Deferred` */
  private def lateAttr(cs: ClassSpec, a: AttrLikeSpec): Boolean = isLate(cs, a) || isConverted(cs, a)

  private val deferredWriteMemo = mutable.Map[String, Boolean]()
  private val deferredWriteBusy = mutable.Set[String]()

  /**
    * `Write` of the type needs an operation of the package `Deferred` of its description: a field that is parsed late, or
    * the `Write` of a type of the description for which that holds. It is then made in `Deferred` too, since a package
    * cannot call what is declared after it.
    */
  private def deferredWrite(cs: ClassSpec): Boolean = deferredWriteMemo.get(cs.nameAsStr) match {
    case Some(v) => v
    case None if deferredWriteBusy.contains(cs.nameAsStr) => false
    case None =>
      deferredWriteBusy += cs.nameAsStr
      val v = try cs.seq.exists(a => deferredAttr(cs, a)) finally deferredWriteBusy -= cs.nameAsStr
      if (v || deferredWriteBusy.isEmpty) deferredWriteMemo(cs.nameAsStr) = v
      v
  }

  /** `Write` of the field needs an operation of `Deferred`: it is parsed late, or its type is written there */
  private def deferredAttr(cs: ClassSpec, a: AttrLikeSpec): Boolean =
    lateAttr(cs, a) || calleesOf(a).exists(c => classFile(c) == classFile(cs) && deferredWrite(c))

  /** For the dump programs of the tests: the child package of the description that has `Write` of the top-level type, if there is one, and whether `Write` has `Depth` */
  def writeOfTop(cs: ClassSpec): (Option[String], Boolean) =
    (if (deferredWrite(cs) && lateInChildOf(cs)) Some(base(classFile(cs)) + ".Deferred") else None, writeHasDepth(cs))

  /** The call of `Write` of `c` where the statements of a late write are: the name of the procedure, qualified as far as needed */
  private def writeCalleeName(c: ClassSpec, inDeferred: Boolean): String =
    if (deferredWrite(c) && c.name.size > 1)
      (if (classFile(c) != classFile(topClass)) base(classFile(c)) + ".Deferred."
       else if (inDeferred) "" else "Deferred.") + latePfx(c) + "Write"
    else if (deferredWrite(c) && lateInChildOf(c))
      (if (classFile(c) != classFile(topClass)) base(classFile(c)) + ".Deferred." else "") + "Write"
    else lateQual(c) + "Write"

  /** The call of `Write` of the type of a field of a type that contains itself or is part of a cycle */
  private def writeCallLate(cs: ClassSpec, y: ClassSpec, value: String, costed: Boolean, inDeferred: Boolean, wr: String = "W"): String = {
    val buf = if (hasBelongs(y)) "Buffer, " else ""
    val d = writeDepthArg(cs, y, costed)
    s"${writeCalleeName(y, inDeferred)} ($value, ${buf}Target, $wr${d.map(", " + _).mkString});"
  }

  /**
    * The statements of `Write` for a field of a type that contains itself or is part of a cycle: the field is parsed
    * again to be written (a field that is not kept, a repetition whose elements are not kept), or its type is written in
    * the package `Deferred`. Where `Write` of the type is made in `Deferred` (`composed`), the statements are not those
    * of `Write`: they are kept apart, and `Write` of the type is put together from the procedures of the type that
    * write the fields before and after them and these statements.
    */
  private def genWriteLate(cs: ClassSpec, a: AttrSpec, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val k = idRaw(a.id)
    val deferred = deferredAttr(cs, a)
    val composed = deferred && cs.name.size > 1
    val inDeferred = composed || (deferred && lateInChildOf(cs))
    // the operations of the type, and the operations of Deferred, as the statements name them
    val oq = if (composed) lateQual(cs) else ""
    val dq = if (composed || !deferred || lateInChild) "" else "Deferred."
    val reject = (what: String) => throw new AdaUnsupported(s"`--read-write` for the field `$k`, $what")
    if (AdaTranslator.hasProcess(a.dataType)) reject("which has `process`, where the types contain each other or contain themselves")
    val ut: UserType = a.dataType match {
      case u: UserTypeInstream => u
      case u: UserTypeFromBytes if a.cond.repeat == NoRepeat => u
      case _: UserTypeFromBytes => reject("which is a repetition of a type that is cut from bytes (`size`, `size-eos` or `terminator`), where the types contain each other or contain themselves")
      case _ => reject("whose type depends on a value, where the types contain each other or contain themselves")
    }
    val cut: Option[BytesType] = ut match { case u: UserTypeFromBytes => Some(u.bytes); case _ => None }
    val y = ut.classSpec.get
    val yq = lateQual(y)
    def guardedCall(call: String, costed: Boolean, wr: String = "W"): List[String] =
      if (costed && sameCycle(cs, y))
        List("if Depth > 0 then", "   " + call, "else", s"   ${KW}Fail ($wr, ${KT}Limit_Exceeded);", "end if;")
      else List(call)
    // The value, written as the field says: for a field cut from bytes with a `size`, into a writer over just its bytes
    // (the number of them is `count` if the record keeps the slice, else the expression of the size, which a procedure
    // of the type evaluates where the statements are not in the package of the type); with a terminator, followed by it
    def written(value: String, costed: Boolean, count: Option[String]): List[String] = {
      def body(wr: String) = guardedCall(writeCallLate(cs, y, value, costed, inDeferred, wr), costed, wr)
      def sub(open: List[String]): List[String] =
        List("declare", s"   Sub : ${KW}Writer;", "begin") ++ ind(open ++ body("Sub") ++ List(s"${KW}Join (W, Sub);")) ++ List("end;")
      cut match {
        case None => body("W")
        case Some(BytesLimitType(size, None, false, None, None)) =>
          count match {
            case Some(n) => sub(List(s"${KW}Subwriter (Target, W, $n, Sub);"))
            case None if composed =>
              if (!o.windows.exists(_._1 == bs)) {
                val t = T(size, rc, "Size")
                val open = guarded(t.guards, List(s"${KW}Subwriter (Target, W, ${sizeCode(t)}, Sub);"), rc, List(s"${KW}Subwriter (Target, W, 0, Sub);"))
                if (open.exists(_.contains("Unavailable_Stream"))) throw new AdaUnsupported("`_io` in an expression of a field that is written")
                o.windows += ((bs, open))
              }
              sub(List(s"${oq}Write_Open_$bs (This, ${if (hasBelongs(cs)) "Buffer, " else ""}Target, W, Sub);"))
            case None =>
              val t = T(size, rc, "Size")
              val open = guarded(t.guards, List(s"${KW}Subwriter (Target, W, ${sizeCode(t)}, Sub);") ++ body("Sub") ++ List(s"${KW}Join (W, Sub);"), rc)
              if (open.exists(_.contains("Unavailable_Stream"))) throw new AdaUnsupported("`_io` in an expression of a field that is written")
              List("declare", s"   Sub : ${KW}Writer;", "begin") ++ ind(open) ++ List("end;")
          }
        case Some(BytesEosType(None, false, None, None)) => body("W")
        case Some(BytesTerminatedType(term, include, consume, eosError, _)) =>
          if (term.size != 1) throw new AdaUnsupported("a terminator of more than one byte")
          if (include && !consume) throw new AdaUnsupported("a terminator that is included but not consumed")
          val tb = unsignedByte(term.head)
          // the type is written into a writer over the bytes of the cut, and what it does not read of them follows
          val raw = if (composed) s"$oq${bs}_Raw (This)" else s"This.${bs}_Raw"
          opTypes += "Length"
          List("declare", s"   Sub : ${KW}Writer;", "begin") ++
            ind(List(s"${KW}Subwriter (Target, W, ${KT}Size ($raw), Sub);") ++ body("Sub") ++
              List(s"${KW}Write_Bytes (Target, Sub, Buffer ($raw.First + ${KW}Pos (Sub) .. $raw.Last));", s"${KW}Join (W, Sub);")) ++
            List("end;") ++
            (if (!include && consume && eosError) List(s"${KW}Write_U1 (Target, W, $tb);")
             else if (!include && consume) {
               opTypes += "Length"
               List(s"if ${KW}Remaining (W) > 0 then", s"   ${KW}Write_U1 (Target, W, $tb);", "end if;")
             } else if (!include) writeTermLeft(tb, eosError)
             else Nil)
        case Some(_) => throw new AdaUnsupported("a value cut from bytes with a size and a terminator or padding, where the types contain each other or contain themselves")
      }
    }
    val has = if (composed) s"$oq${hasNm(bs)} (This)" else s"This.${hasNm(bs)}"
    val held = if (composed) s"$oq$nm (This)" else s"This.$nm"
    // a late field that is cut from bytes keeps them, and so the number of bytes of a `size`
    val rawCount: Option[String] =
      if (isConverted(cs, a) && cut.isDefined) Some(s"${KT}Size (${if (composed) s"$oq${bs}_Raw (This)" else s"This.${bs}_Raw"})") else None
    opTypes += "Status_Kind"
    val stmts: List[String] = a.cond.repeat match {
      case NoRepeat if isConverted(cs, a) || (y eq cs) =>
        val acc = if (isConverted(cs, a)) dq + (if (lateDirect(cs)) nm else latePfx(cs) + bs) else oq + nm
        List("declare", s"   Result  : ${yq}T;", s"   Outcome : ${KT}Status_Kind;", "begin",
          s"   $acc (This, Buffer, Result, Outcome);", "   case Outcome is", s"      when ${KT}Success =>") ++
          ind(written("Result", true, rawCount), 3) ++ List(
          "      when others =>", "         --  The buffer is not what was parsed", s"         ${KW}Fail (W, ${KT}Validation_Expr);",
          "   end case;", "end;")
      case NoRepeat => written(held, false, None)
      case _ =>
        if (indexUsers.contains(a.path.mkString("/"))) reject("whose elements are written with `_index`, where the types contain each other or contain themselves")
        if (deferred && mayBeEmpty(ut)) reject("whose elements can read nothing, where the types contain each other (the loop that writes them could not stop at the first one that reads nothing)")
        val late = isLate(cs, a)
        val p = latePfx(cs) + bs
        val (curT, first, hasEl, rem, belongs, next) =
          if (late) (s"$dq${p}_Cursor", s"$dq${p}_First", s"$dq${p}_Has_Element", s"$dq${p}_Remaining", s"$dq${p}_Belongs_To", s"$dq${p}_Next")
          else (s"$oq${bs}_Cursor", s"$oq${bs}_First", s"${oq}Has_Element", s"${oq}Remaining", s"${oq}Belongs_To", s"${oq}Next")
        opTypes += "Length"
        List("declare", s"   Position : $curT := $first (This);", s"   Element  : ${yq}T;", "begin",
          s"   while $hasEl (Position) loop",
          s"      pragma Loop_Invariant ($belongs (Position, Buffer));",
          s"      pragma Loop_Invariant (${KW}Is_Valid (W, Target) and then ${KW}Same_Window (W'Loop_Entry, W));",
          s"      pragma Loop_Variant (Decreases => $rem (Position));",
          s"      $next (This, Buffer, Position, Element);",
          s"      if ${yq}Valid (Element) then") ++
          ind(guardedCall(writeCallLate(cs, y, "Element", true, inDeferred), true), 3) ++ List(
          "      else", "         --  The buffer is not what was parsed", s"         ${KW}Fail (W, ${KT}Validation_Expr);",
          "      end if;", "   end loop;", "end;")
    }
    val all = if (hasCond(a)) List(s"if $has then") ++ ind(stmts) ++ List("end if;") else stmts
    if (composed) o.cuts += ((o.write.size, all)) else o.write ++= all
  }

  /** `X_Start` and `Depth` of a type that has a late part: what the operations of `Deferred` need of it, where they cannot see the private part */
  private def lateExports(cs: ClassSpec, o: Out, bs: String, pre: String, what: String, deep: Boolean, cut: Boolean = false): Unit = {
    if (!lateDirect(cs)) {
      val (fn, ty, comp, text) =
        if (cut) (s"${bs}_Raw", s"${KT}Slice", s"This.${bs}_Raw", s"The bytes of the $what ${q(bs.toLowerCase)}, cut out of the input. The operations of the package Deferred need them, since they cannot see the private part of this package")
        else (s"${bs}_Start", s"${KS}Stream", s"This.${bs}_Io", s"Where the $what ${q(bs.toLowerCase)} starts. The operations of the package Deferred need it, since they cannot see the private part of this package")
      o.pub ++= ind(render(List(P(text))) ++ List(
        s"function $fn (This : T) return $ty", s"with Pre => $pre;", ""))
      o.privFuncs += s"function $fn (This : T) return $ty"
      o.privFuncs += s"is ($comp);"
      o.privFuncs += ""
      if (deep && !o.depthExported) {
        o.depthExported = true
        o.pub ++= ind(render(List(P("How many levels of nesting are left below This. The operations of the package Deferred pass it on, reduced by one, to the parsers that they call"))) ++ List(
          "function Depth (This : T) return Natural", "with Pre => Valid (This);", ""))
        o.privFuncs += "function Depth (This : T) return Natural"
        o.privFuncs += "is (This.Depth);"
        o.privFuncs += ""
      }
    }
  }

  /**
    * A field with `if` of another type that is not kept: the types contain each other, and this is the use that is
    * made when it is asked for (see `cycles`). `T` keeps the stream as it was before the field, and a procedure of the
    * package `Deferred` parses the field. `Parse` parses it once, so that a value that is not valid is not accepted.
    */
  private def genLateField(cs: ClassSpec, a: AttrSpec, ut: UserType, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val k = idRaw(a.id)
    val y = ut.classSpec.get
    val (pre, hasName) = condParts(cs, a, o)
    // a field cut from bytes (`size`, `size-eos`, `terminator`, padding): the record keeps the bytes as a slice of the
    // input, from which the accessor opens the same substream again, and not the stream before the field
    val cutBytes: Option[BytesType] = ut match { case u: UserTypeFromBytes => Some(u.bytes); case _ => None }
    val cut = cutBytes.isDefined
    opTypes += "Status_Kind"
    if (cut) {
      o.comps += s"${bs}_Raw : ${KT}Slice;"
      o.belongs += s"${KT}Within (This.${bs}_Raw, Buffer)"
    } else {
      o.comps += s"${bs}_Io : ${KS}Stream;"
      o.belongs += s"${KS}Is_Valid (This.${bs}_Io, Buffer)"
    }
    o.rereads += nm
    val name = takeLateName(a.path, if (lateDirect(cs)) nm else latePfx(cs) + bs)
    val deep = sameCycle(cs, y)
    val yArgs = if (deep) Nil else maxDepthArg(cs, y)
    lateExports(cs, o, bs, pre, "field", deep, cut)
    val oq = lateQual(cs)
    val yq = lateQual(y)
    val there = if (hasName.isEmpty) Nil else List(s"Requires that it is there (${hasName})")
    val start =
      if (cut) { if (lateDirect(cs)) s"This.${bs}_Raw" else s"$oq${bs}_Raw (This)" }
      else if (lateDirect(cs)) "This." + bs + "_Io" else s"$oq${bs}_Start (This)"
    val depth = if (lateDirect(cs)) "This.Depth" else s"${oq}Depth (This)"
    val preQ = s"${oq}Valid (This)" + (if (hasName.isEmpty) "" else s" and then $oq$hasName (This)") + s" and then ${oq}Belongs_To (This, Buffer)"
    val postQ = s"${yq}Valid (Result) = (Outcome = ${KT}Success)" + (if (hasBelongs(y)) s" and then ${yq}Belongs_To (Result, Buffer)" else "")
    val sig = s"procedure $name (This : ${oq}T; Buffer : ${KT}Bytes; Result : out ${yq}T; Outcome : out ${KT}Status_Kind)"
    val reopens = if (cut) List("The bytes of the field are cut out of the input again and the value is parsed from them") else Nil
    val spec = ind(describe(List(s"Field ${q(k)} of ${q(cs.nameAsStr)}, ${whatIs(ut)}"), a.doc,
      List("It is not kept in This: Parse has gone over it once, and this procedure parses it again at every call") ++ reopens ++ List(lateWhy(cs, a)) ++ there) ++
      tag("param", "This", "The value that has the field") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "Result", "The field. Valid if and only if Outcome is Success") ++
      tag("param", "Outcome", "Success, or why the value was not accepted") ++ List(
      sig, "with", s"  Pre  => $preQ,", s"  Post => $postQ;", ""))
    val open = if (cut) s"${KS}Open (Buffer, $start)" else start
    val body = List(
      s"$sig is",
      s"   L : ${KS}Stream := $open;",
      "begin") ++ (if (deep) List(
      s"   if $depth > 0 then",
      s"      ${yq}Parse (Result, Buffer, L, $depth - 1);",
      "   else",
      s"      ${KS}Fail (L, ${KT}Limit_Exceeded);",
      s"      ${yq}Parse (Result, Buffer, L, 0);",
      "   end if;")
      else List(s"   ${yq}Parse (${(List("Result", "Buffer", "L") ++ yArgs).mkString(", ")});")) ++ List(
      s"   Outcome := ${KS}Status (L);",
      s"end $name;", "")
    lateParts += LatePart(cs, spec, Nil, body)
    val el = rc.scope.fresh("Element")
    rc.scope.decls += s"$el : ${userPkg(ut)}.T;"
    rc.scope.passesThis = true
    val fail1 = failStmt(rc, "Limit_Exceeded")
    val checkEl = List(s"if not ${userPkg(ut)}.Valid ($el) then", "   " + fail1, "end if;")
    val callY = (sub: String, d: Option[String]) =>
      s"${qualOf(y)}Parse (${(List(el, "Buffer", sub) ++ d.toList ++ yArgs).mkString(", ")});"
    val parseStmts = cutBytes match {
      case Some(bt) =>
        // the bytes are cut out, the value is parsed from a stream over them, and the stream of the owner fails if it does
        val sub = rc.scope.fresh("Sub")
        rc.scope.decls += s"$sub : ${KS}Stream;"
        readBytes(bt, s"This.${bs}_Raw", rc, defaultTarget = true) ++ (if (deep)
          List("if Depth > 0 then", s"   $sub := ${KS}Open (Buffer, This.${bs}_Raw);", "   " + callY(sub, Some("Depth - 1")),
            s"   ${KS}Join (${rc.s}, $sub);") ++ ind(checkEl) ++ List("else", "   " + fail1, "end if;")
        else List(s"$sub := ${KS}Open (Buffer, This.${bs}_Raw);", callY(sub, None), s"${KS}Join (${rc.s}, $sub);") ++ checkEl)
      case None =>
        List(s"This.${bs}_Io := S;") ++ (if (deep)
          List("if Depth > 0 then", "   " + callY("S", Some("Depth - 1"))) ++ ind(checkEl) ++ List("else", "   " + fail1, "end if;")
        else List(callY("S", None)) ++ checkEl)
    }
    o.parse ++= wrapCond(a, if (hasName.isEmpty) None else Some(hasName), parseStmts, rc)
  }

  private def genScalar(cs: ClassSpec, a: AttrSpec, dt: DataType, firstAlign: List[String], o: Out, rc: RC): Unit = {
    dt match {
      case ut: UserType if ut.classSpec.get eq cs => return genSelfField(cs, a, ut, o, rc)
      case ut: UserType if isConverted(cs, a) =>
        return if (AdaTranslator.hasProcess(dt)) genProcessed(cs, a, dt, o, rc, late = true) else genLateField(cs, a, ut, o, rc)
      case _ =>
    }
    if (AdaTranslator.hasProcess(dt)) return genProcessed(cs, a, dt, o, rc)
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val (stored, default) = storedType(dt, a.path)
    val (pre, hasName) = condParts(cs, a, o)
    val k = idRaw(a.id)
    val there = (if (hasName.isEmpty) Nil else List(s"Requires that it is there ($hasName)")) ++ w3NoSetter(cs, a)
    o.comps += s"$nm : $stored${default.map(d => s" := $d").getOrElse("")};"
    stateBits(o, dt, nm)
    val target = s"This.$nm"
    val windowed = windowFields(cs).contains(k) && windowField(cs, a, checkLate = true).isEmpty
    if (windowed) {
      o.comps += s"${bs}_Window : ${KT}Slice;"
      accessor(o, s"${bs}_Window", KT + "Slice", pre, None, s"This.${bs}_Window",
        comment = describe(List(s"The bytes that the field ${q(k)} was parsed from, the stream of the field (`${k}._io`)"), DocSpec.EMPTY,
          List("Parse keeps it for the instances that have `io` of this field: they take it as an argument",
            "It is inside Buffer if Belongs_To (This, Buffer)") ++ there))
      o.belongs += s"${KT}Within (This.${bs}_Window, Buffer)"
    }
    dt match {
      case et: EnumType =>
        enumAccessors(o, nm, bs, stored, et, pre, s"Field ${q(k)}", "as the integer that is in the data", "The integer in the data", a.doc, there)
      case FloatMultiType(w, _) =>
        val fl = if (w.width == 4) "Kaitai.Floats.F32" else "Kaitai.Floats.F64"
        accessor(o, s"${bs}_Bits", stored, pre, None, s"This.$nm",
          comment = describe(List(s"Field ${q(k)}, ${whatIs(dt)}, as the unsigned integer of its bits that is in the data"), DocSpec.EMPTY, there))
        accessor(o, nm, fl, s"$pre and then Kaitai.Floats.Is_Finite (${bs}_Bits (This))", None,
          s"Kaitai.Floats.To_${if (w.width == 4) "F32" else "F64"} (This.$nm)",
          comment = describe(List(s"Field ${q(k)} as a float"), a.doc,
            List(s"Requires that it is neither infinity nor not-a-number: Kaitai.Floats.Is_Finite (${bs}_Bits (This))") ++ there))
      case ut: UserType =>
        val pkg = userPkg(ut)
        val opaque = if (ut.classSpec.get.meta.isOpaque)
          List(s"The description does not define this type; $pkg.Parse reads it, and the package $pkg is written by hand") else Nil
        accessor(o, nm, stored, pre, Some(s"$pkg.Valid ($nm'Result)"), s"This.$nm",
          comment = describe(List(s"Field ${q(k)}, ${whatIs(dt)}"), a.doc, opaque ++ there))
        // a type that has setters of its own states the Check of the value in its Check, so that a value that fails it can be put in
        val childChecked = hasSetters(ut.classSpec.get)
        o.valid += validWrap(a, s"$pkg.Valid (This.$nm)" + (if (childChecked && !hasSetters(cs)) s" and then $pkg.Check (This.$nm)" else ""))
        if (childChecked && hasSetters(cs)) o.checkTerms += validWrap(a, s"$pkg.Check (This.$nm)")
        if (hasBelongs(ut.classSpec.get)) o.belongs += s"$pkg.Belongs_To (This.$nm, Buffer)"
      case _: BytesType | _: StrType =>
        accessor(o, nm, stored, pre, None, s"This.$nm", comment = describe(sliceHead(s"Field ${q(k)}", dt), a.doc, there))
        o.belongs += s"${KT}Within (This.$nm, Buffer)"
      case _ =>
        accessor(o, nm, stored, pre, None, s"This.$nm", comment = describe(List(s"Field ${q(k)}, ${whatIs(dt)}"), a.doc, there))
    }
    // an opaque type is written again from the bytes it was parsed from: Parse keeps where they are
    val span = dt match {
      case ut: UserType if config.readWrite && ut.classSpec.get.meta.isOpaque => Some(s"This.${bs}_Span")
      case _ => None
    }
    span.foreach { _ =>
      o.comps += s"${bs}_Span : ${KT}Slice;"
      o.belongs += s"${KT}Within (This.${bs}_Span, Buffer)"
    }
    // a value of a type of the description keeps the bytes of the cut that it does not read; an opaque type, which has
    // no `Write`, keeps all the bytes of the cut as its span
    val cutOf: Option[BytesType] = dt match { case ut: UserTypeFromBytes if config.readWrite && ut.process.isEmpty => Some(ut.bytes); case _ => None }
    val opaqueDt = dt match { case ut: UserType => ut.classSpec.get.meta.isOpaque; case _ => false }
    val cut: Option[String] = cutOf.filter(bt => cutKept(bt) || (opaqueDt && bt.isInstanceOf[BytesEosType])).map { _ =>
      if (opaqueDt) s"This.${bs}_Span"
      else {
        o.comps += s"${bs}_Raw : ${KT}Slice;"
        o.belongs += s"${KT}Within (This.${bs}_Raw, Buffer)"
        // the operations of the package `Deferred` cannot see the private part
        if (deferredAttr(cs, a) && cs.name.size > 1) lateExports(cs, o, bs, pre, "field", false, cut = true)
        s"This.${bs}_Raw"
      }
    }
    heldCall = dt.isInstanceOf[UserType]
    windowTarget = if (windowed) Some(s"This.${bs}_Window") else None
    spanTarget = if (cut.isDefined) None else span
    cutTarget = cut
    val reads = try readValue(dt, target, rc) ++ a.valid.toList.flatMap(v => validate(v, dt, target, rc)) finally { heldCall = false; windowTarget = None; spanTarget = None; cutTarget = None }
    o.parse ++= firstAlign
    o.parse ++= wrapCond(a, if (hasName.isEmpty) None else Some(hasName), reads, rc)
  }

  // ---------------------------------------------------------------- switches

  /** What a key of a case of a switch is, if it is a plain literal or the label of an enumeration */
  private def caseKey(e: Ast.expr): Option[String] = e match {
    case k if k == SwitchType.ELSE_CONST => Some(q("_"))
    case Ast.expr.IntNum(n) => Some(n.toString)
    case Ast.expr.UnaryOp(Ast.unaryop.Minus, Ast.expr.IntNum(n)) => Some((-n).toString)
    case Ast.expr.Bool(v) => Some(v.toString)
    case Ast.expr.Str(t) => Some("\"" + sanitize(t) + "\"")
    case Ast.expr.EnumByLabel(en, lb, _) => Some(q(s"${en.name}::${lb.name}"))
    case _ => None
  }

  private def orderText(e: Option[FixedEndian]): String = e match {
    case Some(LittleEndian) => ", little endian"
    case Some(BigEndian) => ", big endian"
    case _ => ", in the byte order that is decided when the data are parsed"
  }

  /** What a value of the type is, in a few words: "an unsigned integer of 2 bytes, little endian" */
  private def whatIs(dt: DataType): String = dt match {
    case Int1Type(sg) => s"${if (sg) "a signed" else "an unsigned"} integer of 1 byte"
    case IntMultiType(sg, w, e) => s"${if (sg) "a signed" else "an unsigned"} integer of ${w.width} bytes${orderText(e)}"
    case FloatMultiType(w, e) => s"a float of ${w.width} bytes${orderText(e)}"
    case _: BitsType1 => "a single bit"
    case BitsType(w, _) => s"a bit field of $w bits"
    case EnumType(_, _, b) => whatIs(b)
    case _: BooleanType => "a boolean"
    case StrFromBytesType(_, enc, _) => s"a string in $enc"
    case _: StrType => "a string"
    case _: BytesType => "bytes"
    case ut: UserType =>
      val c = ut.classSpec.get
      val n = if (classFile(c) == classFile(topClass)) c.name.last else c.nameAsStr
      s"${if ("aeiouAEIOU".contains(n.head)) "an" else "a"} ${q(n)}"
    case _ => "a value"
  }

  /** What the slice that holds a byte array covers: the bytes that `Parse` found, as the description cuts them */
  private def coverText(bt: BytesType): String = {
    def padPart(term: Option[Seq[Byte]], pad: Option[Int]): List[String] =
      pad.filter(p => term.forall(t => p != unsignedByte(t.last))).toList.map(_ => "without the padding at its end")
    def termPart(term: Option[Seq[Byte]], include: Boolean): List[String] =
      term.toList.map(_ => if (include) "cut after the first terminator, which it includes" else "cut before the first terminator")
    val parts: List[String] = bt match {
      case BytesLimitType(_, term, include, pad, _) => padPart(term, pad) ++ termPart(term, include)
      case BytesEosType(term, include, pad, _) => "taken to the end of the stream" :: (padPart(term, pad) ++ termPart(term, include))
      case BytesTerminatedType(_, include, consume, eos, _) =>
        List(s"up to the first terminator, which it ${if (include) "includes" else "does not include"}; the terminator is " +
          (if (consume) "consumed" else "left in the stream") +
          (if (eos) "; Parse fails if there is none" else "; without one it ends at the end of the stream"))
      case _ => Nil
    }
    if (parts.isEmpty) "" else parts.mkString(", ", ", ", "")
  }

  /** The phrases about a field of bytes or a string, which is a slice of the buffer */
  private def sliceHead(subject: String, dt: DataType): List[String] = dt match {
    case StrFromBytesType(bt, enc, _) =>
      val checked = scala.util.Try(encodingName(enc, Nil)).toOption.exists(_ != "Kaitai.Strings.Single_Byte")
      List(s"$subject, a string in $enc, as the slice of the buffer that holds it${coverText(bt)}") ++
        (if (checked) List("Parse has checked that it is valid in that encoding") else Nil)
    case bt: BytesType => List(s"$subject, bytes, as the slice of the buffer that holds them${coverText(bt)}")
    case _ => List(subject)
  }

  private def isIntCase(dt: DataType): Boolean = dt match {
    case _: IntType | _: EnumType => true
    case _ => false
  }

  /** The switch is on a Boolean and has a case for `true` and one for `false`: one of them applies, whatever the value is */
  def completeBool(st: SwitchType): Boolean = {
    val keys = st.cases.keys.toList
    keys.contains(Ast.expr.Bool(true)) && keys.contains(Ast.expr.Bool(false))
  }

  /**
    * The statements that select the case of `st` by the value of `onT` and run the branches (in order; None is the else
    * branch).
    */
  private def switchChoose(st: SwitchType, onT: ATr, rc: RC, branches0: List[(Option[Ast.expr], List[String])]): List[String] = {
    val labeled = st.cases.toList.filter(_._1 != SwitchType.ELSE_CONST)
    def labelCode(e: Ast.expr): String = {
      val t = T(e, rc)
      if (!t.isLiteral) throw new AdaUnsupported("case of a switch that is not a literal")
      t.code
    }
    def choose(branches: List[(Option[Ast.expr], List[String])]): List[String] = {
      // branches in order; None is the else branch
      val elseB = branches.find(_._1.isEmpty).map(_._2).filter(_.nonEmpty).getOrElse(List("null;"))
      val others = branches.filter(_._1.isDefined)
      onT.vt match {
        case VInt | VEnum(_) | VBool if !(onT.vt == VBool && false) =>
          val useNative = onT.native.isDefined && onT.guards.isEmpty && onT.vt == VInt &&
            labeled.forall { case (k, _) =>
              val t = T(k, rc)
              val (_, plo, phi) = AdaTranslator.intInfo(Int1Type(false)).get
              val nat = onT.native.get._2
              val range = nat match {
                case "U8" => (BigInt(0), BigInt(255)); case "S8" => (BigInt(-128), BigInt(127))
                case "U16" => (BigInt(0), BigInt(65535)); case "S16" => (BigInt(-32768), BigInt(32767))
                case "U32" => (BigInt(0), (BigInt(1) << 32) - 1); case "S32" => (-(BigInt(1) << 31), (BigInt(1) << 31) - 1)
                case _ => (AdaTranslator.S64Min, AdaTranslator.S64Max)
              }
              t.lo >= range._1 && t.hi <= range._2
            }
          val sel = if (useNative) onT.native.get._1 else onT.code
          val lines = ListBuffer[String]()
          if (others.exists { case (Some(k), _) => labelCode(k).startsWith("-"); case _ => false }) {
            // GNAT is very slow on a case with a negative choice over a 64-bit type
            others.zipWithIndex.foreach { case ((Some(k), stmts), i) =>
              lines += s"${if (i == 0) "if" else "elsif"} $sel = ${labelCode(k)} then"
              lines ++= ind(stmts)
              case _ =>
            }
            lines += "else"
            lines ++= ind(elseB)
            lines += "end if;"
            return guarded(if (useNative) Nil else onT.guards, lines.toList, rc)
          }
          lines += s"case $sel is"
          others.foreach { case (Some(k), stmts) => lines += s"   when ${labelCode(k)} =>"; lines ++= ind(stmts, 2); lines += "" ; case _ => }
          // a case on a Boolean that has both `true` and `false` is complete: GNAT warns of an `others` choice
          if (completeBool(st)) lines.remove(lines.size - 1)
          else {
            lines += "   when others =>"
            lines ++= ind(elseB, 2)
          }
          lines += "end case;"
          guarded(if (useNative) Nil else onT.guards, lines.toList, rc)
        case VStr(_) | VStrLit(_) | VBytes | VBytesLit(_) =>
          // strings and bytes are compared one case after the other; a switch that has only `_` does not compare
          val lines = ListBuffer[String]()
          others.zipWithIndex.foreach { case ((Some(k), stmts), i) =>
            val c = T(Ast.expr.Compare(st.on, Ast.cmpop.Eq, k), rc)
            lines += s"${if (i == 0) "if" else "elsif"} ${c.code} then"
            lines ++= ind(stmts)
            case _ =>
          }
          if (others.isEmpty) guarded(onT.guards, elseB, rc) else {
            lines += "else"
            lines ++= ind(elseB)
            lines += "end if;"
            guarded(onT.guards, lines.toList, rc)
          }
        case other => throw new AdaUnsupported(s"switch on $other")
      }
    }

    choose(branches0)
  }

  private def genSwitch(cs: ClassSpec, a: AttrSpec, st: SwitchType, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val cases = st.cases.toList
    a.valid.foreach { v =>
      if (!cases.forall(c => isIntCase(c._2)))
        unsupported("`valid` on a field whose type depends on a value and has cases that are not integers")
      if (!cases.exists(_._1 == SwitchType.ELSE_CONST))
        unsupported("`valid` on a field whose type depends on a value and has no `_` case: the value does not exist where no case matches")
      if (v.isInstanceOf[ValidationInEnum])
        unsupported("`valid: in-enum` on a field whose type depends on a value")
    }
    if (cases.exists(c => AdaTranslator.hasProcess(c._2))) unsupported("`process` in a field whose type depends on a value")
    if (cases.exists { case (_, ut: UserType) => ut.classSpec.get eq cs; case _ => false })
      unsupported("a field whose type depends on a value and can be the type itself")
    val elseCase = cases.find(_._1 == SwitchType.ELSE_CONST).map(_._2)
    val labeled = cases.filter(_._1 != SwitchType.ELSE_CONST)
    val allInt = cases.forall(c => isIntCase(c._2))
    val onT = T(st.on, rc, "On")
    val (pre, hasName) = condParts(cs, a, o)
    val k = idRaw(a.id)
    val there = if (hasName.isEmpty) Nil else List(s"Requires that it is there ($hasName)")

    // the way the cases are selected
    def choose(branches: List[(Option[Ast.expr], List[String])]): List[String] = switchChoose(st, onT, rc, branches)

    if (allInt) {
      // one component of the widest type
      val adaPlain = switchIntType(st)
      val adaT = KT + adaPlain
      val needHas = elseCase.isEmpty && !completeBool(st) && !hasCond(a)
      val hasN = if (hasCond(a)) hasName else if (needHas) s"${hasNm(bs)}" else ""
      var pre2 = pre
      if (needHas) {
        o.comps += s"${hasNm(bs)} : Boolean := False;"
        o.pub ++= ind(describe(List(s"True if one of the cases of the `switch-on` of the field ${q(k)} applies",
          "The description has no `_` case, so it may be that none applies"), DocSpec.EMPTY) ++
          List(s"function ${hasNm(bs)} (This : T) return Boolean", "with Pre => Valid (This);", ""))
        o.privFuncs += s"function ${hasNm(bs)} (This : T) return Boolean"
        o.privFuncs += s"is (This.${hasNm(bs)});"
        o.privFuncs += ""
        pre2 = s"Valid (This) and then ${hasNm(bs)} (This)"
      }
      o.comps += s"$nm : $adaT := 0;"
      val kinds = cases.map(c => whatIs(c._2)).distinct
      val intIs = if (kinds.size == 1) kinds.head else s"an integer that the cases of its `switch-on` read in different forms, held as $adaT"
      accessor(o, nm, adaT, pre2, None, s"This.$nm",
        comment = describe(List(s"Field ${q(k)}, $intIs"), a.doc,
          if (needHas) List(s"Requires that a case applies (${hasNm(bs)})") else there))
      val branches: List[(Option[Ast.expr], List[String])] =
        labeled.map { case (k, dt) => (Some(k), intBranch(dt, nm, adaT, adaPlain, hasN, rc, a)) } ++
          elseCase.toList.map(dt => (None, intBranch(dt, nm, adaT, adaPlain, hasN, rc, a)))
      if (elseCase.isEmpty && !completeBool(st)) rc.scope.needsInit = true
      // the value is checked as it is held, whichever case read it
      val valueType: DataType = adaPlain match {
        case "U8" => Int1Type(false)
        case "S8" => Int1Type(true)
        case other => IntMultiType(other.head == 'S', other.drop(1).toInt match { case 16 => Width2; case 32 => Width4; case _ => Width8 }, None)
      }
      val checks = a.valid.toList.flatMap(v => validate(v, valueType, s"This.$nm", rc))
      o.parse ++= wrapCond(a, if (hasCond(a)) Some(hasName) else None, choose(branches) ++ checks, rc)
      return
    }

    // variants
    val variants = switchVariants(st)
    def variantOf(dt: DataType): String = variants.find(_._1 == dt).get._2
    val kindT = s"${bs}_Kind"
    val varT = s"${bs}_Variant"
    val none = s"${bs}_Is_None"
    val lits = variants.toList.map { case (_, n) => s"${bs}_Is_$n" } :+ none
    val kindTags = variants.toList.flatMap { case (dt, n) =>
      val keys = st.cases.toList.filter(_._2 == dt).map(c => caseKey(c._1))
      val cased = if (keys.nonEmpty && keys.forall(_.isDefined)) s", ${if (keys.size == 1) "case" else "cases"} ${keys.flatten.mkString(", ")}" else ""
      tag("enum", s"${bs}_Is_$n", s"${whatIs(dt)}$cased")
    } ++ tag("enum", none,
      if (elseCase.isEmpty) "no case applies to the value that is switched on, and nothing is read for the field"
      else if (hasCond(a)) "only if the field is not there, since the `_` case applies where no other does"
      else "never in a valid value, since the `_` case applies where no other does")
    o.pub ++= ind(render(List(P(s"What the field ${q(k)} is in a value"))) ++ kindTags ++ List(s"type $kindT is (${lits.mkString(", ")});", ""))
    accessor(o, s"${bs}_Case", kindT, pre, None, s"This.$nm.Kind", comment = describe(List(s"What the field ${q(k)} is in This"), a.doc, there))
    variants.foreach { case (dt, n) =>
      val (ty, post, extra) = dt match {
        case ut: UserType => (userPkg(ut) + ".T", Some(s"${userPkg(ut)}.Valid (${bs}_As_$n'Result)"), "")
        case _ => (KT + "Slice", None, "")
      }
      val asWhat = dt match {
        case _: UserType => whatIs(dt)
        case _ => s"${whatIs(dt)}, as a slice of the buffer"
      }
      accessor(o, s"${bs}_As_$n", ty, s"$pre and then ${bs}_Case (This) = ${bs}_Is_$n", post, s"This.$nm.$n",
        comment = describe(List(s"The field ${q(k)} as $asWhat"), DocSpec.EMPTY,
          List(s"Requires that ${bs}_Case (This) = ${bs}_Is_$n" + (if (hasName.isEmpty) "" else s" and that it is there ($hasName)"))))
    }
    val rec = ListBuffer[String]()
    rec += s"type $varT (Kind : $kindT := $none) is record"
    rec += "   case Kind is"
    variants.foreach { case (dt, n) =>
      val ty = dt match { case ut: UserType => userPkg(ut) + ".T"; case _ => KT + "Slice" }
      rec += s"      when ${bs}_Is_$n =>"
      rec += s"         $n : $ty;"
      rec += ""
    }
    rec += s"      when $none =>"
    rec += "         null;"
    rec += "   end case;"
    rec += "end record;"
    rec += ""
    o.privTypes ++= rec
    o.comps += s"$nm : $varT;"
    val validCases = variants.toList.collect { case (ut: UserType, n) => s"when ${bs}_Is_$n => ${userPkg(ut)}.Valid (This.$nm.$n)" }
    if (validCases.nonEmpty)
      o.valid += validWrap(a, s"(case This.$nm.Kind is ${(validCases :+ "when others => True").mkString(", ")})")
    val belongCases = variants.toList.collect {
      case (ut: UserType, n) if hasBelongs(ut.classSpec.get) => s"when ${bs}_Is_$n => ${userPkg(ut)}.Belongs_To (This.$nm.$n, Buffer)"
      case (_: BytesType | _: StrType, n) => s"when ${bs}_Is_$n => ${KT}Within (This.$nm.$n, Buffer)"
    }
    if (belongCases.nonEmpty)
      o.belongs += s"(case This.$nm.Kind is ${(belongCases :+ "when others => True").mkString(", ")})"
    // a case of a type of the description that is cut at a terminator or padding: the bytes of the cut that it does not
    // read are kept for `Write`
    val cutS: Option[String] =
      if (config.readWrite && variants.exists {
          case (ut: UserTypeFromBytes, _) => !ut.classSpec.get.meta.isOpaque && ut.process.isEmpty && cutKept(ut.bytes)
          case _ => false
        }) {
        o.comps += s"${bs}_Raw : ${KT}Slice;"
        o.belongs += s"${KT}Within (This.${bs}_Raw, Buffer)"
        Some(s"This.${bs}_Raw")
      } else None
    val noCut = cutS.map(c => s"$c := (First => 1, Last => 0);").toList
    def branchOf(dt: DataType): List[String] = {
      val reads = dt match { case ut: UserTypeFromBytes => ut.process.isEmpty && cutKept(ut.bytes); case _ => false }
      cutTarget = if (reads) cutS else None
      try { val r = variantBranch(dt, nm, bs, variantOf(dt), rc); if (reads) r else noCut ++ r } finally cutTarget = None
    }
    val branches: List[(Option[Ast.expr], List[String])] =
      labeled.map { case (k, dt) => (Some(k), branchOf(dt)) } ++
        elseCase.toList.map(dt => (None, branchOf(dt))) ++
        (if (elseCase.isEmpty) List((None, noCut ++ List(s"This.$nm := (Kind => $none);"))) else Nil)
    o.parse ++= wrapCond(a, if (hasCond(a)) Some(hasName) else None, choose(branches), rc)
  }

  /**
    * The name that the variant of a switch gets for a case of the type `c`: its own name, with `_T` after it where the
    * type is a package of its own (the top-level type of another description, an opaque type). The component of the
    * variant would otherwise have the name of that package, which it must not have.
    */
  private def variantBase(c: ClassSpec): String =
    if (c.name.size == 1 && (c.meta.isOpaque || classFile(c) != classFile(topClass))) base(c.name.last) + "_T"
    else base(c.name.last)

  /** The variants of a switch that is not all integers, in order: the type of the case and the name `Is_<Name>` is built from. */
  def switchVariants(st: SwitchType): List[(DataType, String)] = {
    val variants = ListBuffer[(DataType, String)]()
    val usedNames = mutable.Set[String]()
    st.cases.toList.foreach { case (_, dt) =>
      if (!variants.exists(_._1 == dt)) {
        val baseName = dt match {
          case ut: UserType => variantBase(ut.classSpec.get)
          case _: BytesType => "Bytes"
          case _: StrType => "Str"
          case other => throw new AdaUnsupported(s"switch with case of type $other mixed with other types")
        }
        // the name is that of a component: a type that is named as a reserved word of Ada (`entry`, `record`) gets another
        val free = if (Reserved.contains(baseName.toLowerCase)) baseName + "_Value" else baseName
        var n = free
        var i = 2
        while (usedNames.contains(n) || n == "Kind") { n = s"${free}_$i"; i += 1 }
        usedNames += n
        variants += ((dt, n))
      }
    }
    variants.toList
  }

  override def switchVariant(st: SwitchType, target: ClassSpec): Either[String, String] =
    if (st.cases.values.forall(isIntCase)) Left("all its cases are integers")
    else try {
      switchVariants(st).filter { case (dt, _) => dt match { case ut: UserType => ut.classSpec.exists(_ eq target); case _ => false } } match {
        case List((_, n)) => Right(n)
        case Nil => Left("none of its cases has that type")
        case _ => Left("several of its cases have that type and are read differently (with and without `size`, or with other arguments)")
      }
    } catch { case u: AdaUnsupported => Left(u.getMessage) }

  /** The Ada type, without package, of the component that holds a switch whose cases are all integers: the widest one. */
  def switchIntType(st: SwitchType): String = {
    val infos = st.cases.toList.map(c => AdaTranslator.intInfo(c._2 match { case EnumType(_, _, b) => b; case x => x }).get)
    val signed = infos.exists(_._2 < 0)
    val bitsOf = infos.map(i => i._1.drop(1).toInt)
    val hasU64 = infos.exists(i => i._1 == "U64" && i._3 > AdaTranslator.S64Max)
    val adaPlain =
      if (!signed) s"U${bitsOf.max}"
      else if (infos.forall(_._2 < 0)) s"S${bitsOf.max}"
      else if (infos.filter(_._2 >= 0).forall(i => i._3 < (BigInt(1) << 32))) "S64"
      else throw new AdaUnsupported("switch mixing signed and unsigned integers")
    if (signed && infos.exists(_._2 >= 0) && hasU64) throw new AdaUnsupported("switch mixing signed and unsigned integers")
    adaPlain
  }

  private def intBranch(dt: DataType, nm: String, adaT: String, adaPlain: String, hasName: String, rc: RC, a: AttrSpec): List[String] = {
    val own = intAda(dt)
    val setHas = if (hasName.isEmpty || hasCond(a)) Nil else List(s"This.$hasName := True;")
    if (own == adaT) readValue(dt, s"This.$nm", rc) ++ setHas
    else {
      val v = rc.scope.fresh("Value")
      List("declare", s"   $v : $own;", "begin") ++ ind(readValue(dt, v, rc) ++ List(s"This.$nm := $adaT ($v);") ++ setHas) ++ List("end;")
    }
  }

  private def variantBranch(dt: DataType, nm: String, bs: String, vn: String, rc: RC, into: String = ""): List[String] = {
    val ty = dt match { case ut: UserType => userPkg(ut) + ".T"; case _ => KT + "Slice" }
    val v = "Value"
    val reads = readValue(dt, v, rc, defaultTarget = true)
    val target = if (into.isEmpty) s"This.$nm" else into
    List("declare", s"   $v : $ty;", "begin") ++ ind(reads ++ List(s"$target := (Kind => ${bs}_Is_$vn, $vn => $v);")) ++ List("end;")
  }

  /**
    * The statements that read one element of a repetition whose type depends on a value into `target`, a variant record
    * of the type `<bs>_Element`: the case is chosen by the value of `switch-on` (in which `_index` is the number of the
    * element) and the element holds what that case read, or nothing where no case applies.
    */
  private def readSwitchElement(st: SwitchType, bs: String, target: String, rc: RC): List[String] = {
    val cases = st.cases.toList
    val elseCase = cases.find(_._1 == SwitchType.ELSE_CONST).map(_._2)
    val labeled = cases.filter(_._1 != SwitchType.ELSE_CONST)
    val variants = switchVariants(st)
    def variantOf(dt: DataType): String = variants.find(_._1 == dt).get._2
    val onT = T(st.on, rc, "On")
    val branches: List[(Option[Ast.expr], List[String])] =
      labeled.map { case (k, dt) => (Some(k), variantBranch(dt, "", bs, variantOf(dt), rc, target)) } ++
        elseCase.toList.map(dt => (None, variantBranch(dt, "", bs, variantOf(dt), rc, target))) ++
        (if (elseCase.isEmpty) List((None, List(s"$target := (Kind => ${bs}_Is_None);"))) else Nil)
    switchChoose(st, onT, rc, branches)
  }

  // ------------------------------------------------------------------ repeats

  /** The repeated field of `cs` that `e` names, directly or through a value instance that is just that name */
  private def repeatedOf(cs: ClassSpec, e: Ast.expr, depth: Int = 0): Option[AttrSpec] = e match {
    case Ast.expr.Name(Ast.identifier(n)) if !n.startsWith("_") =>
      memberOpt(cs, n) match {
        case Some(a: AttrSpec) if a.cond.repeat != NoRepeat => Some(a)
        case Some(v: ValueInstanceSpec) if depth < 8 && v.ifExpr.isEmpty => repeatedOf(cs, v.value, depth + 1)
        case _ => None
      }
    case _ => None
  }

  private val keptElemMemo = mutable.Map[String, Map[String, List[Int]]]()

  /**
    * The elements of the repetitions of `cs` whose elements are parsed one by one that an expression needs, by the
    * name of the field: -1 is the last (`x.last`), 0 the first (`x.first`, `x[0]`), k the one with the number k (`x[k]`).
    */
  private def keptElems(cs: ClassSpec): Map[String, List[Int]] = keptElemMemo.getOrElseUpdate(cs.nameAsStr, {
    val acc = mutable.Map[String, Set[Int]]()
    def note(a: AttrSpec, key: Int): Unit =
      if (AdaTranslator.fixedElement(a.dataType).isEmpty) {
        val b = base(idRaw(a.id))
        acc(b) = acc.getOrElse(b, Set()) + key
      }
    def walk(e: Ast.expr): Unit = {
      e match {
        case Ast.expr.Attribute(r, Ast.identifier("first")) => repeatedOf(cs, r).foreach(note(_, 0))
        case Ast.expr.Attribute(r, Ast.identifier("last")) => repeatedOf(cs, r).foreach(note(_, -1))
        case Ast.expr.Attribute(r, Ast.identifier("min")) => repeatedOf(cs, r).filter(_.dataType.isInstanceOf[StrFromBytesType]).foreach(note(_, -2))
        case Ast.expr.Attribute(r, Ast.identifier("max")) => repeatedOf(cs, r).filter(_.dataType.isInstanceOf[StrFromBytesType]).foreach(note(_, -3))
        case Ast.expr.Subscript(r, Ast.expr.IntNum(k)) if k >= 0 && k < (BigInt(1) << 20) => repeatedOf(cs, r).foreach(note(_, k.toInt))
        case _ =>
      }
      exprKids(e).foreach(walk)
    }
    outsideExprs(cs).foreach(walk)
    acc.map { case (k, v) => k -> v.toList.sorted }.toMap
  })

  override def keptElement(cs: ClassSpec, a: AttrSpec, key: Int): Option[String] =
    if (!keptElems(cs).getOrElse(base(idRaw(a.id)), Nil).contains(key)) Some("it is not one that the description uses")
    else a.dataType match {
      // ordered as their bytes are only if the bytes are in the order of the characters
      case StrFromBytesType(_, enc, _) if key < -1 && !AdaTranslator.byteOrderIsCharOrder(enc) =>
        Some(s"ordering of a string in $enc, whose byte order is not the order of its characters")
      case ut: UserType if ut.classSpec.exists(c => (c eq cs) || reaches(c, cs)) =>
        Some("its type contains the type that has the repetition, so the record could not hold one")
      case EnumType(_, _, _: BitsType) => Some("the elements are enumerations over bit fields")
      case _: SwitchType => Some("the type of the elements depends on a value")
      case _ => None
    }

  private def genRepeat(cs: ClassSpec, a: AttrSpec, rep: RepeatSpec, o: Out, rc: RC): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    // the other targets check an element when the field holds the elements up to it; here the field is whole or empty then
    if (namesField(cs, validExprs(a.valid), a))
      fail(a.path, s"`valid` of the repeated field `${idRaw(a.id)}` that uses the field itself (its size or one of its elements)")
    val dt = a.dataType
    val (pre, hasName) = condParts(cs, a, o)
    val comment = a.doc
    val hasOpt = if (hasName.isEmpty) None else Some(hasName)
    AdaTranslator.fixedElement(dt) match {
      case Some(size) => genRepeatSlice(cs, a, dt, size, rep, pre, hasOpt, comment, o, rc)
      case None =>
        dt match {
          case _: UserType => genRepeatCursor(cs, a, dt, rep, pre, hasOpt, comment, o, rc)
          case _: BytesType | _: StrType => genRepeatCursor(cs, a, dt, rep, pre, hasOpt, comment, o, rc)
          case _: BitsType | _: BitsType1 | EnumType(_, _, _: BitsType) => genRepeatCursor(cs, a, dt, rep, pre, hasOpt, comment, o, rc)
          case _: SwitchType => genRepeatCursor(cs, a, dt, rep, pre, hasOpt, comment, o, rc)
          case other => throw new AdaUnsupported(s"repetition of $other")
        }
    }
  }

  private def genRepeatSlice(cs: ClassSpec, a: AttrSpec, dt: DataType, size: Int, rep: RepeatSpec, pre: String, hasOpt: Option[String], doc: DocSpec, o: Out, rc: RC): Unit = {
    genSliceMembers(cs, a, dt, size, rep, pre, hasOpt, doc, o)
    o.parse ++= wrapCond(a, hasOpt, sliceReadStatements(cs, a, dt, size, rep, rc), rc)
  }

  private def genSliceMembers(cs: ClassSpec, a: AttrLikeSpec, dt: DataType, size: Int, rep: RepeatSpec, pre: String, hasOpt: Option[String], doc: DocSpec, o: Out): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val k = idRaw(a.id)
    val there = hasOpt.toList.map(h => s"Requires that it is there ($h)")
    val base0 = dt match { case EnumType(_, _, b) => b; case x => x }
    base0 match {
      case _: BitsType | _: BitsType1 => throw new AdaUnsupported("repetition of bit fields")
      case _ =>
    }
    o.comps += s"$nm : ${KT}Slice;"
    if (!rep.isInstanceOf[RepeatUntil] && size > 1) o.valid += s"${KT}Size (This.$nm) mod $size = 0"
    o.belongs += s"${KT}Within (This.$nm, Buffer)"
    accessor(o, s"${bs}_Count", KT + "Length", pre, None, s"${KT}Size (This.$nm) / $size",
      comment = describe(List(s"Number of elements of the repeated field ${q(k)}"), DocSpec.EMPTY, there))
    opTypes += "Length"
    if (config.readWrite && hasBuilder(cs))
      accessor(o, s"${bs}_Elements", KT + "Slice", s"$pre and then Belongs_To (This, Buffer)", Some(s"${KT}Within (${bs}_Elements'Result, Buffer)"), s"This.$nm", s"This : T; Buffer : ${KT}Bytes",
        comment = describe(List(s"The bytes of all elements of the repeated field ${q(k)}, in Buffer"), DocSpec.EMPTY, there))
    val full = s"$pre and then ${KT}Within (This.$nm, Buffer)".replace(s"$pre and then ${KT}Within (This.$nm, Buffer)", s"$pre and then Belongs_To (This, Buffer) and then Index < ${bs}_Count (This)")
    val at = s"This.$nm.First + Index * $size"
    val dec = "Kaitai.Decoding."
    def raw(width: Int, fe: Option[FixedEndian]): String = {
      val w = width * 8
      def le = s"${dec}U${w}_LE (Buffer, $at)"
      def be = s"${dec}U${w}_BE (Buffer, $at)"
      if (width == 1) s"${dec}U8_At (Buffer, $at)"
      else fe match {
        case Some(LittleEndian) => le
        case Some(BigEndian) => be
        case _ => { opTypes += "Byte_Order"; s"(if This.Order = ${KT}Little_Endian then $le else $be)" }
      }
    }
    val params = s"This : T; Buffer : ${KT}Bytes; Index : ${KT}Length"
    val elemIs = dt match {
      case et: EnumType => s"${whatIs(base0)}, the number of a label of the enumeration ${q(et.enumSpec.get.name.last)}"
      case _ => whatIs(base0)
    }
    val elemAfter = List("Buffer is the buffer that This was parsed from", s"Requires Index < ${bs}_Count (This)") ++ there
    val elemHead = s"Element Index of the repeated field ${q(k)}, counted from 0"
    base0 match {
      case Int1Type(sg) =>
        accessor(o, nm, intAda(base0), full, None, if (sg) s"${dec}To_S8 (${raw(1, None)})" else raw(1, None), params,
          describe(List(s"$elemHead, $elemIs, decoded from Buffer"), doc, elemAfter))
      case IntMultiType(sg, w, fe) =>
        val r = raw(w.width, fe)
        accessor(o, nm, intAda(base0), full, None, if (sg) s"${dec}To_S${w.width * 8} ($r)" else r, params,
          describe(List(s"$elemHead, $elemIs, decoded from Buffer"), doc, elemAfter))
      case FloatMultiType(w, fe) =>
        val r = raw(w.width, fe)
        val bits = floatBits(w)
        val sfx = if (w.width == 4) "F32" else "F64"
        accessor(o, s"${bs}_Bits", bits, full, None, r, params,
          describe(List(s"$elemHead, $elemIs, as the unsigned integer of its bits, decoded from Buffer"), DocSpec.EMPTY, elemAfter))
        accessor(o, nm, s"Kaitai.Floats.$sfx", s"$full and then Kaitai.Floats.Is_Finite (${bs}_Bits (This, Buffer, Index))", None,
          s"Kaitai.Floats.To_$sfx (${bs}_Bits (This, Buffer, Index))", params,
          describe(List(s"$elemHead, as a float, decoded from Buffer"), doc,
            elemAfter ++ List(s"Requires that it is neither infinity nor not-a-number: Kaitai.Floats.Is_Finite (${bs}_Bits (This, Buffer, Index))")))
      case other => throw new AdaUnsupported(s"repetition of $other")
    }
  }

  /** The statements that read a repetition of integers or floats of a fixed size from the stream of `rc` into the slice `This.<a>` */
  private def sliceReadStatements(cs: ClassSpec, a: AttrLikeSpec, dt: DataType, size: Int, rep: RepeatSpec, rc: RC): List[String] = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val base0 = dt match { case EnumType(_, _, b) => b; case x => x }
    val dec = "Kaitai.Decoding."
    val target = s"This.$nm"
    val stmts: List[String] = rep match {
      case RepeatExpr(e) =>
        val t = T(e, rc, "Count")
        guarded(t.guards, List(s"${KS}Read_Elements (${rc.s}, ${countCode(t)}, $size, $target);"), rc)
      case RepeatEos => List(s"${KS}Read_Elements_Full (${rc.s}, $size, $target);")
      case RepeatUntil(cond) =>
        val start = rc.scope.fresh("Start")
        val done = rc.scope.fresh("Done")
        opTypes += "Length"
        val value = rc.scope.fresh("Value")
        rc.scope.decls += s"$start : ${KS}Stream;"
        rc.scope.decls += s"$done : Boolean;"
        val (valT, _) = storedType(base0 match { case _: FloatMultiType => base0; case _ => base0 }, a.path)
        rc.scope.decls += s"$value : $valT;"
        tr.buffer = Some("Buffer"); tr.io = Some(rc.s); tr.thisName = "This"; tr.knownValid = Set()
        tr.iterator = Some((dt, value))
        tr.iteratorTyped = false
        val ct = try floatStep(cond, guard(a.path)(tr.translate(cond)), rc, "Until", false) finally tr.iterator = None
        val check = guarded(ct.guards, List(s"$done := ${ct.code};"), rc, List(s"$done := True;"), init = false)
        List(s"$start := ${rc.s};", s"$done := False;", s"for I in 1 .. ${KS}Remaining (${rc.s}) + 1 loop") ++
          ind(readValue(base0, value, rc) ++ List(s"exit when not ${KS}OK (${rc.s});") ++ planLoop ++ a.valid.toList.flatMap(v => validate(v, dt, value, rc)) ++ check ++ List(
            s"exit when $done;",
            s"pragma Loop_Invariant (${KS}Is_Valid (${rc.s}, Buffer) and then ${KS}Advanced ($start, ${rc.s}) and then not $done${planInvariant});"
          )) ++ List(
          "end loop;",
          s"if ${KS}OK (${rc.s}) and then not $done then",
          "   " + failStmt(rc, "Limit_Exceeded"),
          "end if;",
          s"$target := ${KS}Between ($start, ${rc.s});"
        )
    }
    // `valid` of a repetition holds for every element: the elements are decoded again and checked
    val validStmts: List[String] = a.valid match {
      case Some(v) if !rep.isInstanceOf[RepeatUntil] =>
        val value = rc.scope.fresh("Value")
        val (valT, _) = storedType(base0, a.path)
        rc.scope.decls += s"$value : $valT;"
        opTypes += "Length"
        val atJ = s"This.$nm.First + (J - 1) * $size"
        val decoded = base0 match {
          case Int1Type(sg) =>
            val r = s"${dec}U8_At (Buffer, $atJ)"
            if (sg) s"${dec}To_S8 ($r)" else r
          case IntMultiType(sg, w, fe) =>
            val bits = w.width * 8
            val le = s"${dec}U${bits}_LE (Buffer, $atJ)"
            val be = s"${dec}U${bits}_BE (Buffer, $atJ)"
            val r = fe match {
              case Some(LittleEndian) => le
              case Some(BigEndian) => be
              case _ => { opTypes += "Byte_Order"; s"(if This.Order = ${KT}Little_Endian then $le else $be)" }
            }
            if (sg) s"${dec}To_S$bits ($r)" else r
          case other => throw new AdaUnsupported(s"`valid` on a repetition of $other")
        }
        List(s"if ${KS}OK (${rc.s}) then", s"   for J in 1 .. ${KT}Size ($target) / $size loop", s"      $value := $decoded;") ++
          ind(validate(v, dt, value, rc), 2) ++
          List(s"      pragma Loop_Invariant (${KS}Is_Valid (${rc.s}, Buffer) and then ${KS}Advanced (${rc.s}'Loop_Entry, ${rc.s}));", "   end loop;", "end if;")
      case _ => Nil
    }
    stmts ++ validStmts
  }

  /**
    * The least number of whole bytes that a successful read of a value of the type takes from the stream, as far as
    * the description alone tells: 0 where a value may read nothing.
    */
  /** An element that may read nothing: it is not a bit field, which reads at least a bit, and no field of it reads a byte */
  /**
    * The size of an element is `x[_index]`, where `x` is a repetition of integers of a fixed size of the same type: the
    * element with the number that `x` has no element for fails the stream, so the elements that can be parsed are as
    * many as `x` has, and that is bounded by the data.
    */
  private def sizeFromIndex(cs: ClassSpec, dt: DataType): Boolean = {
    val size: Option[Ast.expr] = dt match {
      case BytesLimitType(size, _, _, _, _) => Some(size)
      case StrFromBytesType(BytesLimitType(size, _, _, _, _), _, _) => Some(size)
      case ut: UserTypeFromBytes => ut.bytes match { case BytesLimitType(size, _, _, _, _) => Some(size); case _ => None }
      case _ => None
    }
    size.exists {
      case Ast.expr.Subscript(Ast.expr.Name(x), Ast.expr.Name(i)) if i.name == io.kaitai.struct.format.Identifier.INDEX =>
        cs.seq.exists(m => m.id.humanReadable == x.name && m.cond.repeat != NoRepeat && m.cond.repeat.isInstanceOf[RepeatExpr] &&
          AdaTranslator.fixedElement(m.dataType).isDefined && !AdaTranslator.hasProcess(m.dataType))
      case _ => false
    }
  }

  /** The least number of bytes that a case of a switch reads: a size that is a number counts, as for a field of its own */
  private def caseMinBytes(dt: DataType): Int = {
    def sized(bt: BytesType): Option[Int] = bt match {
      case BytesLimitType(Ast.expr.IntNum(n), _, _, _, _) => Some(n.min(1 << 20).toInt)
      case _ => None
    }
    dt match {
      case bt: BytesType => sized(bt).getOrElse(0)
      case StrFromBytesType(bt, _, _) => sized(bt).getOrElse(0)
      case ut: UserTypeFromBytes => sized(ut.bytes).getOrElse(0)
      case other => minBytes(other)
    }
  }

  private def mayBeEmpty(dt: DataType): Boolean = dt match {
    case _: BitsType | _: BitsType1 | EnumType(_, _, _: BitsType) => false
    // every case reads at least a byte, and there is one for each value
    case st: SwitchType => !(st.cases.contains(SwitchType.ELSE_CONST) && st.cases.values.forall(caseMinBytes(_) >= 1))
    case _ => minBytes(dt) == 0
  }

  private def minBytes(dt: DataType, seen: List[ClassSpec] = Nil): Int = dt match {
    case Int1Type(_) => 1
    case IntMultiType(_, w, _) => w.width
    case FloatMultiType(w, _) => w.width
    case EnumType(_, _, b) => minBytes(b, seen)
    case ut: UserTypeInstream =>
      ut.classSpec match {
        case Some(c) if !seen.exists(_ eq c) =>
          c.seq.filter(a => a.cond.ifExpr.isEmpty && a.cond.repeat == NoRepeat)
            .foldLeft(0)((n, a) => (n + minBytes(a.dataType, c :: seen)).min(1 << 20))
        case _ => 0
      }
    case _ => 0
  }

  private def genRepeatCursor(cs: ClassSpec, a: AttrLikeSpec, dt: DataType, rep: RepeatSpec, pre: String, hasOpt: Option[String], doc: DocSpec, o: Out, rc: RC, inst: Boolean = false, rootIo: Boolean = false): Unit = {
    val nm = plain(idRaw(a.id))
    val bs = base(idRaw(a.id))
    val k = idRaw(a.id)
    val there = hasOpt.toList.map(h => s"Requires that it is there ($h)")
    // a type that depends on a value: the element is a variant record, `X_Element`, of the case that the value chose
    val switchOf: Option[SwitchType] = dt match { case st: SwitchType => Some(st); case _ => None }
    switchOf.foreach { st =>
      val cases = st.cases.toList
      if (cases.forall(c => isIntCase(c._2)))
        unsupported("repetition of a field whose type depends on a value and has only integer cases: the elements would have no type of their own")
      if (!cases.exists(_._1 == SwitchType.ELSE_CONST))
        unsupported("repetition of a field whose type depends on a value, with no `_` case and no size: the other targets leave out an element that no case names, so the elements would not be numbered as the loop counts them")
      if (cases.exists(c => AdaTranslator.hasProcess(c._2))) unsupported("`process` in a repetition of a field whose type depends on a value")
      if (cases.exists { case (_, ut: UserType) => ut.classSpec.get eq cs; case _ => false })
        unsupported("a repetition of a field whose type depends on a value and can be the type itself")
      if (exprHasFloat(st.on)) unsupported("a float in the `switch-on` of a repetition")
      // the other targets evaluate it with the elements up to the current one in the field; here the field is whole or empty then
      if (namesField(cs, st.on :: cases.flatMap(c => dtExprs(c._2)), a))
        unsupported(s"`switch-on` or an argument of a case of the repeated field `${idRaw(a.id)}` that uses the field itself (its size or one of its elements)")
    }
    val variants: List[(DataType, String)] = switchOf.map(switchVariants).getOrElse(Nil)
    val isSwitch = switchOf.isDefined
    val swBelongCases = variants.collect {
      case (ut: UserType, n) if hasBelongs(ut.classSpec.get) => s"when ${bs}_Is_$n => ${userPkg(ut)}.Belongs_To (Element.Value.$n, Buffer)"
      case (_: BytesType | _: StrType, n) => s"when ${bs}_Is_$n => ${KT}Within (Element.Value.$n, Buffer)"
    }
    val swBelongs = swBelongCases.nonEmpty
    val swValid = variants.collect { case (ut: UserType, n) => (userPkg(ut), n) }
    val isSlice = !dt.isInstanceOf[UserType] && !isSwitch
    val late = isLate(cs, a)
    if (late) dt match {
      case _: UserTypeInstream =>
        val y = dt.asInstanceOf[UserType].classSpec.get
        if (needsFromOutside(y) || dt.asInstanceOf[UserType].args.nonEmpty)
          throw new AdaUnsupported(s"the repeated field is parsed late, since the types contain each other, and its type ${y.nameAsStr} needs arguments or values from `_parent` or `_root`")
      case _ => throw new AdaUnsupported("the repeated field is parsed late, since the types contain each other, and its elements are cut out of the stream (`size`, `terminator` or `process`)")
    }
    // a bit field: the element is an integer or a boolean, and the stream of the cursor carries the bit position
    val isScalar = dt match { case _: BitsType | _: BitsType1 | EnumType(_, _, _: BitsType) => true; case _ => false }
    opTypes += "Length"
    val selfElem = dt match { case ut: UserType => ut.classSpec.get eq cs; case _ => false }
    val (elT, elPkg, elBelongs) = dt match {
      case _: SwitchType => (s"${bs}_Element", "", swBelongs)
      case ut: UserType if selfElem => ("T", "", true)
      case ut: UserType => (userPkg(ut) + ".T", userPkg(ut) + ".", hasBelongs(ut.classSpec.get))
      case _ if isScalar => (bitsElementType(bs, dt), "", false)
      case _ => (KT + "Slice", "", true)
    }
    def valid(x: String) =
      if (isSlice || (isSwitch && swValid.isEmpty)) s"${KS}OK (S)"
      else if (isSwitch) s"(${KS}OK (S) and then Valid ($x))"
      else s"${elPkg}Valid ($x)"
    val cur = s"${bs}_Cursor"
    // an instance is not part of the record: the procedure that parses it checks the elements and gives the cursor
    if (inst) o.unread += nm
    else {
      o.comps += s"${bs}_Io : ${KS}Stream;"
      o.comps += s"${bs}_Count : ${KT}Length := 0;"
      o.belongs += s"${KS}Is_Valid (This.${bs}_Io, Buffer)"
      o.rereads += (if (late) s"$bs (see Deferred.${latePfx(cs)}${bs}_First)" else s"$bs (see ${bs}_First)")
    }
    // the elements that expressions use are kept in the record
    val keptKeys = if (inst) Nil else if (keptElems(cs).getOrElse(bs, Nil).forall(k => keptElement(cs, a.asInstanceOf[AttrSpec], k).isEmpty)) keptElems(cs).getOrElse(bs, Nil) else Nil
    def keptComp(key: Int) = key match { case 0 => s"${bs}_First_Element"; case -1 => s"${bs}_Last_Element"; case -2 => s"${bs}_Min_Element"; case -3 => s"${bs}_Max_Element"; case k => s"${bs}_Element_$k" }
    def keptAbsent(key: Int) = if (key <= 0) s"This.${bs}_Count = 0" else s"This.${bs}_Count <= $key"
    def keptOk(comp: String): List[String] =
      if (isScalar) Nil
      else if (isSlice) List(s"${KT}Within ($comp, Buffer)")
      else s"${elPkg}Valid ($comp)" :: (if (elBelongs) List(s"${elPkg}Belongs_To ($comp, Buffer)") else Nil)
    // the components of the record are all set at the start of Parse, so that those not reached are too
    if (keptKeys.nonEmpty) rc.scope.needsInit = true
    keptKeys.foreach { key =>
      val comp = keptComp(key)
      o.comps += s"$comp : $elT${if (isScalar) " := " + defaultOf(elT) else ""};"
      if (!isScalar && !isSlice) o.valid += s"(${keptAbsent(key)} or else ${elPkg}Valid (This.$comp))"
      if (isSlice && !isScalar) o.belongs += s"${KT}Within (This.$comp, Buffer)"
      else if (!isScalar && elBelongs) o.belongs += s"(${keptAbsent(key)} or else ${elPkg}Belongs_To (This.$comp, Buffer))"
    }
    // by the count (a loop whose count is set in it) or by the turn (a loop whose count is set before it)
    def keptInv(byCount: Boolean): String = (if (byCount && keptKeys.nonEmpty && !isScalar) List(s" and then This.${bs}_Count = I") else Nil).mkString + keptKeys.flatMap { key =>
      val ok = keptOk(s"This.${keptComp(key)}")
      if (ok.isEmpty) Nil
      else {
        // the turn I is at least 1: `I <= 1` is `I = 1`, which the compiler would otherwise say is a comparison that can only be an equality
        val gate = if (byCount) keptAbsent(key) else if (key == 1) "I = 1" else s"I <= $key"
        val plainOk = ok.mkString(" and then ")
        // a slice that was not set is empty and lies in any buffer; what is set in the first turn holds in all
        if (isSlice || (!byCount && key <= 0)) List(" and then " + plainOk) else List(s" and then ($gate or else ($plainOk))")
      }
    }.mkString
    // the statements that read one element, and whether they use `_index`
    val elScope = new Scope
    val inHelperRc = RC("S", if (storesOrder(cs)) "This.Order" else "", elScope, a.path)
    tr.iterator = None
    tr.indexCode = Some("Index"); tr.usedIndex = false; tr.sliceUses.clear()
    val elemStmts0 = try {
      switchOf match {
        case Some(st) => readSwitchElement(st, bs, "Element.Value", inHelperRc)
        case None => readValue(dt, "Element", inHelperRc, defaultTarget = true)
      }
    } finally tr.indexCode = None
    // the slices of This that the element decodes from: they must lie in the buffer
    val elemSlices = tr.sliceUses.toList.sorted
    tr.sliceUses.clear()
    val usesIndex = tr.usedIndex
    tr.usedIndex = false
    if (usesIndex) indexUsers += a.path.mkString("/")
    if (late && usesIndex) throw new AdaUnsupported("the repeated field is parsed late, since the types contain each other, and its elements use `_index`")
    if (!late) o.privTypes ++= List(s"type $cur is record", s"   Io   : ${KS}Stream;", s"   Left : ${KT}Length := 0;") ++
      (if (usesIndex) List(s"   Index : ${KT}Length := 0;") else Nil) ++ List("end record;", "")
    // the elements of an index-dependent repetition cannot all be taken to be the same after an empty one
    rep match {
      case RepeatExpr(Ast.expr.IntNum(_)) =>
      case RepeatExpr(_) if usesIndex && mayBeEmpty(dt) && sizeFromIndex(cs, dt) =>
      case RepeatExpr(_) if usesIndex && mayBeEmpty(dt) =>
        throw new AdaUnsupported("repetition whose count comes from the data, whose elements may read nothing, and whose parse depends on `_index`: the data do not bound the number of elements")
      case _ =>
    }
    val elemValid = if (selfElem) "Valid" else s"${elPkg}Valid"
    val noValid = isSlice || (isSwitch && swValid.isEmpty)
    val elemTag =
      if (isScalar) "The element. If it could not be read, Has_Element (Position) is False afterwards"
      else if (isSlice) "The element, a slice of Buffer. If it could not be read, Has_Element (Position) is False afterwards"
      else if (isSwitch) "The element, of the case that its value chose. If it could not be parsed, Has_Element (Position) is False afterwards"
      else "The element. If it could not be parsed it is not valid, and Has_Element (Position) is False afterwards"
    // an element may read nothing: the count can be far larger than the data
    val emptyElems = rep.isInstanceOf[RepeatExpr] && mayBeEmpty(dt) && !usesIndex
    val nextDoc = render(List(P("Parses the element at Position and moves Position to the next one:"), Gap)) ++
      List(if (inst) s"$nm (V, Buffer, Position, Outcome);" else s"Position := ${bs}_First (V);", "while Has_Element (Position) loop", "   Next (V, Buffer, Position, Element);") .map("--     " + _) ++
      (if (noValid) Nil else List(s"   exit when not $elemValid (Element);").map("--     " + _)) ++
      List("   ...", "end loop;").map("--     " + _) ++
      render(List(Gap, P(
        if (noValid) s"${if (inst) nm else "Parse"} has accepted every element, and an element is read again as long as the buffer has not changed"
        else s"${if (inst) nm else "Parse"} has accepted every element, and an element is accepted again as long as the buffer has not changed. That is not proven, so check that Element is valid."))) ++
      (if (emptyElems) render(List(Gap, P(s"An element may read nothing, and the count is the one in the data, so the loop runs as often as ${bs}_Count (This) says, which can be far more often than the data are long."))) else Nil) ++
      tag("param", "This", "The value that has the repetition") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "Position", "Where to parse; moved to the next element") ++
      tag("param", "Element", elemTag)
    val getDoc = render(List(P(s"Parses the element with the number Index, counted from 0. The elements before it are parsed on the way, so going through all elements with this procedure takes time that grows with the square of their number; use Next for that." +
      (if (emptyElems) " An element that reads nothing ends the search, as it ends Parse: all that follow are the same, so it is the one that is delivered." else "")))) ++
      tag("param", "This", "The value that has the repetition") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "Index", s"The number of the element, less than ${bs}_Count (This)") ++
      tag("param", "Element", if (isScalar) "The element" else if (isSlice) "The element, a slice of Buffer" else if (isSwitch) "The element, of the case that its value chose" else "The element. If it could not be parsed it is not valid")
    def one(text: String*): List[String] = render(List(P(sentences(text.toList))))
    // an element whose type depends on a value is a record with variants, as the field would be
    switchOf.foreach { st =>
      val none = s"${bs}_Is_None"
      val kindT = s"${bs}_Kind"
      val kindTags = variants.flatMap { case (vt, n) =>
        val keys = st.cases.toList.filter(_._2 == vt).map(c => caseKey(c._1))
        val cased = if (keys.nonEmpty && keys.forall(_.isDefined)) s", ${if (keys.size == 1) "case" else "cases"} ${keys.flatten.mkString(", ")}" else ""
        tag("enum", s"${bs}_Is_$n", s"${whatIs(vt)}$cased")
      } ++ tag("enum", none,
        if (st.cases.toList.exists(_._1 == SwitchType.ELSE_CONST)) "never in a valid value, since the `_` case applies where no other does"
        else "no case applies to the value that is switched on, and nothing is read for the element")
      o.pub ++= ind(render(List(P(s"What an element of the repeated field ${q(k)} is"))) ++ kindTags ++
        List(s"type $kindT is (${(variants.map { case (_, n) => s"${bs}_Is_$n" } :+ none).mkString(", ")});", ""))
      o.pub ++= ind(render(List(P(s"An element of the repeated field ${q(k)}, whose type depends on a value: what the case that applies to it read"))) ++
        List(s"type $elT is private;", ""))
      val validPre = if (swValid.isEmpty) "" else s"Valid (Element) and then "
      if (swValid.nonEmpty) {
        o.pub ++= ind(render(List(P("True if the element holds no structure that is not valid"))) ++
          List(s"function Valid (Element : $elT) return Boolean;", ""))
        o.privFuncs ++= List(s"function Valid (Element : $elT) return Boolean",
          s"is (case Element.Value.Kind is ${(swValid.map { case (pkg, n) => s"when ${bs}_Is_$n => $pkg.Valid (Element.Value.$n)" } :+ "when others => True").mkString(", ")});", "")
      }
      if (swBelongs) {
        o.pub ++= ind(render(List(P("True if everything in the element that refers to the buffer lies within Buffer"))) ++
          List(s"function Belongs_To (Element : $elT; Buffer : ${KT}Bytes) return Boolean;", ""))
        o.privFuncs ++= List(s"function Belongs_To (Element : $elT; Buffer : ${KT}Bytes) return Boolean",
          s"is (case Element.Value.Kind is ${(swBelongCases :+ "when others => True").mkString(", ")});", "")
      }
      o.pub ++= ind(render(List(P(s"What the element is"))) ++
        List(s"function ${bs}_Case (Element : $elT) return $kindT;", ""))
      o.privFuncs ++= List(s"function ${bs}_Case (Element : $elT) return $kindT", "is (Element.Value.Kind);", "")
      variants.foreach { case (vt, n) =>
        val (ty, post) = vt match {
          case ut: UserType => (userPkg(ut) + ".T", s", Post => ${userPkg(ut)}.Valid (${bs}_As_$n'Result)")
          case _ => (KT + "Slice", "")
        }
        val asWhat = vt match {
          case _: UserType => whatIs(vt)
          case _ => s"${whatIs(vt)}, as a slice of the buffer"
        }
        o.pub ++= ind(render(List(P(s"The element as $asWhat. Requires that ${bs}_Case (Element) = ${bs}_Is_$n"))) ++
          List(s"function ${bs}_As_$n (Element : $elT) return $ty", s"with Pre => ${validPre}${bs}_Case (Element) = ${bs}_Is_$n$post;", ""))
        o.privFuncs ++= List(s"function ${bs}_As_$n (Element : $elT) return $ty", s"is (Element.Value.$n);", "")
      }
      val rec = ListBuffer[String]()
      val varT = s"${bs}_Variant"
      rec += s"type $varT (Kind : $kindT := $none) is record"
      rec += "   case Kind is"
      variants.foreach { case (vt, n) =>
        rec += s"      when ${bs}_Is_$n =>"
        rec += s"         $n : ${vt match { case ut: UserType => userPkg(ut) + ".T"; case _ => KT + "Slice" }};"
        rec += ""
      }
      rec += s"      when $none =>"
      rec += "         null;"
      rec += "   end case;"
      rec += "end record;"
      rec += ""
      // a record without a discriminant holds it, so that the procedures that deliver an element may assign any case
      rec += s"type $elT is record"
      rec += s"   Value : $varT;"
      rec += "end record;"
      rec += ""
      o.privTypes ++= rec
    }
    // an instance: the procedure that parses it and gives the position of the first element
    val instSpec = s"procedure $nm (This : T; Buffer : ${KT}Bytes; Position : out $cur; Outcome : out ${KT}Status_Kind)"
    val instPub: List[String] = if (!inst) Nil else {
      val instAfter = List("It has a position of its own in the data (`pos`), which Parse does not read: this procedure parses all its elements at every call, and This does not keep them. Next parses them again, one at a time, and Remaining (Position) is the number of elements") ++
        (if (rootIo) List("It is read from the whole of Buffer (`io: _root._io`)") else Nil) ++
        hasOpt.toList.map(h => s"Requires $h")
      describe(List(s"Instance ${q(k)}, a repetition"), doc, instAfter) ++
        tag("param", "This", "The value that has the instance") ++
        tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
        tag("param", "Position", "The position of the first element. If Outcome is not Success it has no element") ++
        tag("param", "Outcome", "Success, or why the elements could not be parsed: the same as for each element that Parse reads") ++
        List(instSpec, s"with Pre => $pre, Post => Belongs_To (Position, Buffer) and then (if Outcome /= ${KT}Success then not Has_Element (Position));", "")
    }
    if (inst) opTypes += "Status_Kind"
    if (late) o.pub ++= ind(
      describe(List(s"Number of elements of the repeated field ${q(k)}"), doc,
        List(s"The elements are not kept in This: Parse has gone over them once, and the operations of the package Deferred, ${latePfx(cs)}${bs}_First with ${latePfx(cs)}${bs}_Next, or ${latePfx(cs)}Get_$bs, parse them again from the buffer") ++ there) ++
      List(s"function ${bs}_Count (This : T) return ${KT}Length", s"with Pre => $pre;", ""))
    else o.pub ++= ind(
      (if (inst) Nil else describe(List(s"Number of elements of the repeated field ${q(k)}"), doc,
        List(s"The elements are not kept in This: Parse has gone over them once, and ${bs}_First with Next, or Get_$bs, parse them again from the buffer") ++ there) ++
      List(s"function ${bs}_Count (This : T) return ${KT}Length", s"with Pre => $pre;", "")) ++
      narrowBits(dt).toList.flatMap(w =>
        one(s"The value of an element of the repeated field ${q(k)}, a bit field of $w bits") ++ List(
        s"subtype ${bs}_Element is ${KT}U64 range 0 .. ${(BigInt(1) << w) - 1};", "")) ++
      one(s"A position in the repeated field ${q(k)}, for going through its elements in order") ++ List(
      s"type $cur is private;", "") ++
      one("True if Position lies within Buffer", "It holds for the buffer of the value that Position was taken from") ++ List(
      s"function Belongs_To (Position : $cur; Buffer : ${KT}Bytes) return Boolean;", "") ++
      (if (inst) Nil else describe(List(s"The position of the first element of the repeated field ${q(k)}"), DocSpec.EMPTY, there) ++ List(
      s"function ${bs}_First (This : T) return $cur", s"with Pre => $pre;", "")) ++
      one("Number of elements from Position to the end") ++ List(
      s"function Remaining (Position : $cur) return ${KT}Length;", "") ++
      one("True if there is an element at Position") ++ List(
      s"function Has_Element (Position : $cur) return Boolean", "is (Remaining (Position) > 0);", "") ++
      (if (inst) instPub else Nil) ++
      nextDoc ++ List(
      s"procedure Next (This : T; Buffer : ${KT}Bytes; Position : in out $cur; Element : out $elT)",
      "with", "  Pre  => Valid (This) and then Belongs_To (Position, Buffer) and then Has_Element (Position)" +
        (if (elemSlices.nonEmpty) " and then Belongs_To (This, Buffer)," else ","),
      "  Post =>", "    Belongs_To (Position, Buffer) and then Remaining (Position) < Remaining (Position'Old)" +
        (if (elBelongs) s"\n    and then ${if (isSlice) KT + "Within" else elPkg + "Belongs_To"} (Element, Buffer);" else ";"), "",
      ) ++ (if (inst) Nil else getDoc ++ List(
      s"procedure Get_$bs (This : T; Buffer : ${KT}Bytes; Index : ${KT}Length; Element : out $elT)",
      s"with Pre => $pre and then Belongs_To (This, Buffer) and then Index < ${bs}_Count (This)" +
        (if (elBelongs) s", Post => ${if (isSlice) KT + "Within" else elPkg + "Belongs_To"} (Element, Buffer);" else ";"), ""
    )))
    if (!inst) {
      o.privFuncs += s"function ${bs}_Count (This : T) return ${KT}Length"
      o.privFuncs += s"is (This.${bs}_Count);"
      o.privFuncs += ""
    }
    if (!late) {
      o.privFuncs += s"function Belongs_To (Position : $cur; Buffer : ${KT}Bytes) return Boolean"
      o.privFuncs += s"is (${KS}Is_Valid (Position.Io, Buffer));"
      o.privFuncs += ""
    }
    if (!inst && !late) {
      o.privFuncs += s"function ${bs}_First (This : T) return $cur"
      o.privFuncs += s"is (Io => This.${bs}_Io, Left => This.${bs}_Count${if (usesIndex) ", Index => 0" else ""});"
      o.privFuncs += ""
    }
    if (!late) {
      o.privFuncs += s"function Remaining (Position : $cur) return ${KT}Length"
      o.privFuncs += "is (Position.Left);"
      o.privFuncs += ""
    }

    // reading one element
    val usesThis = elemStmts0.exists(_.contains("This"))
    val elemStmtsText = elemStmts0
    // an argument that asks the stream (`_io.pos`, `_io.size`, `_io.eof`) names S, which Next does not have: the
    // helper has it as its parameter
    val asksStream = elemStmts0.size == 1 && "\\bS\\b".r.findFirstIn(elemStmts0.head.replace("(Element, Buffer, S", "")).nonEmpty
    val needsHelper = isSlice || usesIndex || elemStmts0.size != 1 || elScope.decls.nonEmpty || asksStream
    val helper = s"Parse_${bs}_Element"
    val helperParams = s"Buffer : ${KT}Bytes; S : in out ${KS}Stream; " + (if (usesThis) "This : T; " else "") +
      (if (usesIndex) s"Index : ${KT}Length; " else "") + s"Element : out $elT"
    val callThis = if (usesThis) "This, " else ""
    def callIndex(code: String) = if (usesIndex) s"$code, " else ""
    val postElem = s"${KS}Is_Valid (S, Buffer) and then ${KS}Advanced (S'Old, S)" + (if (isSlice || isSwitch) "" else s" and then (if ${valid("Element")} then ${KS}OK (S))") +
      (if (elBelongs) s" and then ${if (isSlice) KT + "Within" else elPkg + "Belongs_To"} (Element, Buffer)" else "")
    def elemCall(stream: String, index: String): String =
      if (needsHelper) s"$helper (Buffer, $stream, ${callThis}${callIndex(index)}Element);"
      else s"${elemStmts0.head.replace("(Element, Buffer, S", s"(Element, Buffer, $stream")}"
    if (needsHelper) {
      o.bodyBefore ++= List(s"--  Parse one element of $nm", s"procedure $helper ($helperParams)", "with", s"  Pre  => ${KS}Is_Valid (S, Buffer)" + elemSlices.map(x => s" and then ${KT}Within ($x, Buffer)").mkString + ",") ++
        (if (selfElem || (dt.isInstanceOf[UserType] && sameCycle(cs, dt.asInstanceOf[UserType].classSpec.get))) List(s"  Post => $postElem,", "  Subprogram_Variant => (Decreases => This.Depth, Decreases => 0);", "") else List(s"  Post => $postElem;", ""))
      val declLines = elScope.decls.toList ++ (if (elScope.bit) List(s"Bit : ${KT}U64;") else Nil)
      // where the value that is switched on may be undefined the element is set before, so that it is defined whatever happens
      val body = (if (isSwitch && elScope.needsInit) List("Element := (others => <>);") else Nil) ++ elemStmts0
      val unref = if (body.exists(_.contains("Buffer"))) Nil else List("pragma Warnings (Off, Buffer);")
      o.bodyBefore ++= List(s"procedure $helper ($helperParams) is") ++ ind(declLines ++ unref) ++ List("begin") ++ ind(body) ++ List(s"end $helper;", "")
    }
    if (isSlice && elemStmts0.isEmpty) throw new AdaUnsupported("empty element")

    // Next and Get_
    val nextBody = List(
      s"procedure Next (This : T; Buffer : ${KT}Bytes; Position : in out $cur; Element : out $elT) is"
    ) ++ (if (usesThis) Nil else List("   pragma Warnings (Off, This);")) ++ List(
      "begin",
      "   " + elemCall("Position.Io", "Position.Index"),
      s"   Position.Left := (if ${valid("Element").replace("OK (S)", "OK (Position.Io)")} then Position.Left - 1 else 0);") ++
      (if (usesIndex) List(s"   Position.Index := (if Position.Index < ${KT}Length'Last then Position.Index + 1 else Position.Index);") else Nil) ++ List(
      "end Next;", ""
    )
    val within = if (isScalar) "" else if (isSlice) s"${KT}Within (Result, Buffer)" else if (elBelongs) s"${elPkg}Belongs_To (Result, Buffer)" else ""
    val getBody = List(
      s"procedure Get_$bs (This : T; Buffer : ${KT}Bytes; Index : ${KT}Length; Element : out $elT) is",
      s"   Position : $cur := ${bs}_First (This);",
      s"   Result   : $elT${if (isScalar) " := " + defaultOf(elT) else ""};") ++ (if (emptyElems) List(s"   Before   : ${KS}Stream;") else Nil) ++ List(
      "begin",
      s"   for I in 0 .. Index loop",
      s"      pragma Loop_Invariant (Belongs_To (Position, Buffer)${if (within.nonEmpty) " and then " + within else ""});",
      "      exit when not Has_Element (Position);") ++
      (if (emptyElems) List("      Before := Position.Io;") else Nil) ++ List(
      "      Next (This, Buffer, Position, Result);") ++
      (if (emptyElems) List("      --  An element that read nothing: so will all that follow",
        s"      exit when ${KS}Pos (Position.Io) = ${KS}Pos (Before) and then ${KS}Bits_Left (Position.Io) = ${KS}Bits_Left (Before);") else Nil) ++ List(
      "   end loop;",
      "   Element := Result;",
      s"end Get_$bs;", ""
    )
    if (!late) {
      o.bodyAfter ++= nextBody
      if (!inst) o.bodyAfter ++= getBody
    }
    // a repeated field that is parsed late: its cursor and the operations on it are in the package Deferred
    if (late) {
      val y = dt.asInstanceOf[UserType].classSpec.get
      val oq = lateQual(cs)
      val yq = lateQual(y)
      val pfx = latePfx(cs)
      val p = takeLateName(a.path, pfx + bs)
      val curL = s"${p}_Cursor"
      val validO = s"${oq}Valid (This)" + hasOpt.map(h => s" and then $oq$h (This)").getOrElse("")
      val start = if (lateDirect(cs)) s"This.${bs}_Io" else s"$oq${bs}_Start (This)"
      val depth = if (lateDirect(cs)) "This.Depth" else s"${oq}Depth (This)"
      val yBelongs = hasBelongs(y)
      val deep = sameCycle(cs, y)
      val yArgs = if (deep) Nil else maxDepthArg(cs, y)
      val getName = takeLateName(a.path, s"${pfx}Get_$bs")
      val why = lateWhy(cs, a)
      def one2(text: String*): List[String] = render(List(P(sentences(text.toList))))
      val spec = ind(
        one2(s"A position in the repeated field ${q(k)} of ${q(cs.nameAsStr)}, for going through its elements in order",
          "The repetition is parsed late", why) ++ List(
        s"type $curL is private;", "") ++
        one2("True if Position lies within Buffer", "It holds for the buffer of the value that Position was taken from") ++ List(
        s"function ${p}_Belongs_To (Position : $curL; Buffer : ${KT}Bytes) return Boolean;", "") ++
        describe(List(s"The position of the first element of the repeated field ${q(k)}"), DocSpec.EMPTY, there) ++ List(
        s"function ${p}_First (This : ${oq}T) return $curL", s"with Pre => $validO;", "") ++
        one2("Number of elements from Position to the end") ++ List(
        s"function ${p}_Remaining (Position : $curL) return ${KT}Length;", "") ++
        one2("True if there is an element at Position") ++ List(
        s"function ${p}_Has_Element (Position : $curL) return Boolean", s"is (${p}_Remaining (Position) > 0);", "") ++
        render(List(P("Parses the element at Position and moves Position to the next one:"), Gap)) ++
        List(s"Position := ${p}_First (V);", s"while ${p}_Has_Element (Position) loop", s"   ${p}_Next (V, Buffer, Position, Element);",
          s"   exit when not ${yq}Valid (Element);", "   ...", "end loop;").map("--     " + _) ++
        render(List(Gap, P("Parse has accepted every element, and an element is accepted again as long as the buffer has not changed. That is not proven, so check that Element is valid."))) ++
        (if (emptyElems) render(List(Gap, P(s"An element may read nothing, and the count is the one in the data, so the loop runs as often as ${bs}_Count (This) says, which can be far more often than the data are long."))) else Nil) ++
        tag("param", "This", "The value that has the repetition") ++
        tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
        tag("param", "Position", "Where to parse; moved to the next element") ++
        tag("param", "Element", "The element. If it could not be parsed it is not valid, and Has_Element (Position) is False afterwards") ++ List(
        s"procedure ${p}_Next (This : ${oq}T; Buffer : ${KT}Bytes; Position : in out $curL; Element : out ${yq}T)",
        "with", s"  Pre  => ${oq}Valid (This) and then ${p}_Belongs_To (Position, Buffer) and then ${p}_Has_Element (Position),",
        s"  Post => ${p}_Belongs_To (Position, Buffer) and then ${p}_Remaining (Position) < ${p}_Remaining (Position'Old)" +
          (if (yBelongs) s"\n    and then ${yq}Belongs_To (Element, Buffer);" else ";"), "") ++
        render(List(P(s"Parses the element with the number Index, counted from 0. The elements before it are parsed on the way, so going through all elements with this procedure takes time that grows with the square of their number; use ${p}_Next for that." +
          (if (emptyElems) " An element that reads nothing ends the search, as it ends Parse: all that follow are the same, so it is the one that is delivered." else "")))) ++
        tag("param", "This", "The value that has the repetition") ++
        tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
        tag("param", "Index", s"The number of the element, less than ${bs}_Count (This)") ++
        tag("param", "Element", "The element. If it could not be parsed it is not valid") ++ List(
        s"procedure $getName (This : ${oq}T; Buffer : ${KT}Bytes; Index : ${KT}Length; Element : out ${yq}T)",
        s"with Pre => $validO and then ${oq}Belongs_To (This, Buffer) and then Index < $oq${bs}_Count (This)" +
          (if (yBelongs) s", Post => ${yq}Belongs_To (Element, Buffer);" else ";"), ""))
      val priv = List(
        s"type $curL is record", s"   Io    : ${KS}Stream;", s"   Left  : ${KT}Length := 0;") ++ (if (deep) List("   Depth : Natural := 0;") else Nil) ++ List("end record;", "",
        s"function ${p}_Belongs_To (Position : $curL; Buffer : ${KT}Bytes) return Boolean",
        s"is (${KS}Is_Valid (Position.Io, Buffer));", "",
        s"function ${p}_First (This : ${oq}T) return $curL",
        s"is (Io => $start, Left => $oq${bs}_Count (This)${if (deep) s", Depth => $depth" else ""});", "",
        s"function ${p}_Remaining (Position : $curL) return ${KT}Length", "is (Position.Left);", "")
      val body = List(
        s"procedure ${p}_Next (This : ${oq}T; Buffer : ${KT}Bytes; Position : in out $curL; Element : out ${yq}T) is",
        "   pragma Warnings (Off, This);",
        "begin") ++ (if (deep) List(
        "   if Position.Depth > 0 then",
        s"      ${yq}Parse (Element, Buffer, Position.Io, Position.Depth - 1);",
        "   else",
        s"      ${KS}Fail (Position.Io, ${KT}Limit_Exceeded);",
        s"      ${yq}Parse (Element, Buffer, Position.Io, 0);",
        "   end if;") else List(s"   ${yq}Parse (${(List("Element", "Buffer", "Position.Io") ++ yArgs).mkString(", ")});")) ++ List(
        s"   Position.Left := (if ${yq}Valid (Element) then Position.Left - 1 else 0);",
        s"end ${p}_Next;", "",
        s"procedure $getName (This : ${oq}T; Buffer : ${KT}Bytes; Index : ${KT}Length; Element : out ${yq}T) is",
        s"   Position : $curL := ${p}_First (This);",
        s"   Result   : ${yq}T;") ++ (if (emptyElems) List(s"   Before   : ${KS}Stream;") else Nil) ++ List(
        "begin",
        "   for I in 0 .. Index loop",
        s"      pragma Loop_Invariant (${p}_Belongs_To (Position, Buffer)${if (yBelongs) s" and then ${yq}Belongs_To (Result, Buffer)" else ""});",
        s"      exit when not ${p}_Has_Element (Position);") ++
        (if (emptyElems) List("      Before := Position.Io;") else Nil) ++ List(
        s"      ${p}_Next (This, Buffer, Position, Result);") ++
        (if (emptyElems) List("      --  An element that read nothing: so will all that follow",
          s"      exit when ${KS}Pos (Position.Io) = ${KS}Pos (Before) and then ${KS}Bits_Left (Position.Io) = ${KS}Bits_Left (Before);") else Nil) ++ List(
        "   end loop;",
        "   Element := Result;",
        s"end $getName;", "")
      lateExports(cs, o, bs, pre, "repeated field", deep)
      lateParts += LatePart(cs, spec, priv, body)
    }

    // Parse
    val el = rc.scope.fresh("Element")
    rc.scope.decls += s"$el : $elT;"
    // the value of a bit field is not looked at by Parse
    if (isScalar) rc.scope.decls += s"pragma Warnings (Off, $el);"
    val parseCall = if (needsHelper) {
      if (usesThis) rc.scope.passesThis = true
      s"$helper (Buffer, S, ${callThis}${callIndex("I - 1")}$el);"
    } else elemStmts0.head.replace("(Element, ", s"($el, ")
    val Iv = "I"
    // `valid` is checked on each element as it is read; a check that fails ends the loop
    val checks = a.valid.toList.flatMap(v => validate(v, dt, el, rc)) match {
      case Nil => Nil
      case cs => cs ++ List(s"exit when not ${KS}OK (S);")
    }
    // at most one element per byte that is left; a bit field takes at least a bit, so at most eight per byte, and the
    // bits that the byte at the position still has make up the 8 that is added. `until` has one more turn than there
    // are elements, the one that finds the end of the data, so for bit fields it is that 8 (at most 8 * Remaining + 7
    // elements and the turn that fails) and not one more: the loop is not allowed to pass Length'Last
    val bound =
      if (isScalar) s"(if ${KS}Remaining (S) < ${KT}Length'Last / 8 - 1 then ${KS}Remaining (S) * 8 + 8 else ${KT}Length'Last)"
      else s"${KS}Remaining (S)"
    val untilBound = if (isScalar) bound else s"$bound + 1"
    // a slice has no validity to look at; the loop uses the element in its invariant
    val sliceInv = if (isSlice && !isScalar) s" and then ${KT}Within ($el, Buffer)" else ""
    // after an element is read: the statements that keep it, and what is then true of the record
    def keptStmts(el: String, idx: String): List[String] = keptKeys.flatMap {
      case -1 => List(s"This.${keptComp(-1)} := $el;")
      // the least and the largest: the first element, then an element that is strictly less or greater than the kept one
      case m if m < -1 =>
        val way = if (m == -2) "Less" else "Greater"
        tr.ops += "Byte_Arrays.Order"
        val kept = keptComp(m)
        List(s"if $idx = 1 then", s"   This.$kept := $el;",
          s"elsif ${KB}Compare (Buffer ($el.First .. $el.Last), Buffer (This.$kept.First .. This.$kept.Last)) = ${KB}$way then",
          s"   This.$kept := $el;", "end if;")
      case 0 => List(s"if $idx = 1 then", s"   This.${keptComp(0)} := $el;", "end if;")
      case k =>
        // an element that read nothing ends the loop, and the numbers after it are all that element
        val cmp = if (rep.isInstanceOf[RepeatExpr] && mayBeEmpty(dt) && !usesIndex) "<=" else "="
        List(s"if $idx $cmp ${k + 1} then", s"   This.${keptComp(k)} := $el;", "end if;")
    }
    val loop: List[String] = rep match {
      case RepeatExpr(e) =>
        val t = T(e, rc, "Count")
        // The count comes from the data. Elements that take at least a byte each end the loop when the stream does;
        // elements that may read nothing do not, so the loop is left at the first one that reads nothing: all that
        // follow start in the same state and read nothing either.
        val (before, same) =
          if (!mayBeEmpty(dt) || usesIndex) (Nil, Nil)
          else {
            val at = rc.scope.fresh("Before")
            rc.scope.decls += s"$at : ${KS}Stream;"
            (List(s"$at := S;"),
             List("--  An element that read nothing: so will all that follow",
               s"exit when ${KS}Pos (S) = ${KS}Pos ($at) and then ${KS}Bits_Left (S) = ${KS}Bits_Left ($at);"))
          }
        // The count is set before the loop, so that the elements that a failure leaves unread are present for the
        // record: a value that does not have the buffer as `Belongs_To` wants. They are the one that failed, which does.
        val failedKept: List[String] =
          if (keptKeys.nonEmpty && !isScalar && !isSlice && elBelongs)
            List(s"if not ${valid(el)} then") ++ ind(keptKeys.map(k => s"This.${keptComp(k)} := $el;") ++ List("exit;")) ++ List("end if;")
          else List(s"exit when not ${valid(el)};")
        guarded(t.guards, List(s"This.${bs}_Count := ${countCode(t)};"), rc, Nil) ++ List(
          s"for $Iv in 1 .. This.${bs}_Count loop"
        ) ++ ind(before ++ List(parseCall) ++ failedKept ++ keptStmts(el, Iv) ++ checks ++ same ++ List(
          s"pragma Loop_Invariant (${KS}Is_Valid (S, Buffer) and then ${KS}Advanced (S'Loop_Entry, S)$sliceInv${keptInv(false)});")) ++ List("end loop;")
      case RepeatEos =>
        List(s"This.${bs}_Count := 0;", s"for $Iv in 1 .. $bound loop") ++
          ind(List(s"exit when ${KS}Is_EOF (S);", parseCall, s"exit when not ${valid(el)};") ++ keptStmts(el, Iv) ++ checks ++ List(s"This.${bs}_Count := $Iv;",
            s"pragma Loop_Invariant (${KS}Is_Valid (S, Buffer) and then ${KS}Advanced (S'Loop_Entry, S)$sliceInv${keptInv(true)});")) ++ List(
          "end loop;", s"if ${KS}OK (S) and then not ${KS}Is_EOF (S) then", "   " + failStmt(rc, "Limit_Exceeded"), "end if;")
      case RepeatUntil(cond) =>
        val done = rc.scope.fresh("Done")
        rc.scope.decls += s"$done : Boolean;"
        tr.buffer = Some("Buffer"); tr.io = Some("S"); tr.thisName = "This"
        tr.iterator = Some((dt, el))
        tr.iteratorTyped = isScalar
        tr.knownValid = Set(el)
        tr.indexCode = Some(s"$Iv - 1")
        val ct = try floatStep(cond, guard(a.path)(tr.translate(cond)), rc, "Until", false) finally tr.indexCode = None
        tr.iterator = None
        tr.knownValid = Set()
        val check = guarded(ct.guards, List(s"$done := ${ct.code};"), rc, List(s"$done := True;"), init = false)
        List(s"This.${bs}_Count := 0;", s"$done := False;", s"for $Iv in 1 .. $untilBound loop") ++
          ind(List(parseCall, s"exit when not ${valid(el)};") ++ keptStmts(el, Iv) ++ planLoop ++ checks ++ List(s"This.${bs}_Count := $Iv;") ++ check ++ List(
            s"exit when $done;",
            s"pragma Loop_Invariant (${KS}Is_Valid (S, Buffer) and then ${KS}Advanced (S'Loop_Entry, S)$sliceInv and then not $done${planInvariant}${keptInv(true)});")) ++
          List("end loop;", s"if ${KS}OK (S) and then not $done then", "   " + failStmt(rc, "Limit_Exceeded"), "end if;")
      case NoRepeat => Nil
    }
    if (inst) {
      val p = a.asInstanceOf[ParseInstanceSpec]
      // the position, then the same loop as `Parse` has, with the count in a variable; the stream that the elements are
      // parsed from is the one that `Parse` was called with, or the whole buffer
      val posT = T(p.pos.get, rc, "Pos")
      // a position beyond the end is not an error in the other targets, only a read there is: the stream goes to the end
      val seek = guarded(posT.guards, List(s"${KS}Seek (S, ${KT}Length'Min (${sizeCode(posT)}, ${KS}Size (S)));"), rc, init = false)
      // the whole name only: a field `x_count` beside the instance `x` is `This.X_Count_Field`
      val loopI = loop.map(_.replaceAll(java.util.regex.Pattern.quote(s"This.${bs}_Count") + "\\b", "Count"))
      val bodyStmts = seek ++ List("Start := S;") ++ loopI ++ List(
        s"Position := (Io => Start, Left => (if ${KS}OK (S) then Count else 0)${if (usesIndex) ", Index => 0" else ""});",
        s"Outcome := ${KS}Status (S);")
      val unref = if (bodyStmts.exists(_.contains("This"))) Nil else List("pragma Warnings (Off, This);")
      val bit = if (rc.scope.bit) List(s"Bit : ${KT}U64;") else Nil
      val decls = List(s"S : ${KS}Stream := ${if (rootIo) KS + "Open (Buffer)" else "This.Io"};", s"Start : ${KS}Stream;", s"Count : ${KT}Length${if (loopI.headOption.exists(_.startsWith("if "))) " := 0" else ""};") ++
        rc.scope.decls.toList ++ bit ++ unref
      o.bodyAfter ++= List(s"$instSpec is") ++ ind(decls) ++ List("begin") ++ ind(bodyStmts) ++ List(s"end $nm;", "")
    } else o.parse ++= wrapCond(a.asInstanceOf[AttrSpec], hasOpt, List(s"This.${bs}_Io := S;") ++ loop, rc)
  }

  // ---------------------------------------------------------------- instances

  private def genValueInstance(cs: ClassSpec, v: ValueInstanceSpec, o: Out): Unit = {
    val saved = tr.valueIo
    tr.valueIo = true
    try {
      checkValueIo(cs, v)
      genValueInstanceBody(cs, v, o)
    } finally tr.valueIo = saved
  }

  private def genValueInstanceBody(cs: ClassSpec, v: ValueInstanceSpec, o: Out): Unit = {
    val nm = plain(idRaw(v.id))
    val bs = base(idRaw(v.id))
    val rc = RC("S", "", new Scope, v.path)
    val path = v.path
    val saveBuf = tr.buffer
    tr.buffer = Some("Buffer"); tr.io = None; tr.thisName = "This"; tr.iterator = None; tr.knownValid = Set()
    val k = idRaw(v.id)
    val kq = q(k)
    bigLiteral(v).foreach { n =>
      // not an S64, so the value is a U64 that expressions cannot use
      accessor(o, nm, KT + "U64", "Valid (This)", None, n.toString, "This : T",
        describe(List(s"Instance $kq, the constant $n, which is above the largest Kaitai.Types.S64 and so is a Kaitai.Types.U64 that no expression can use"), v.doc))
      tr.buffer = saveBuf
      return
    }
    aliasedParseInstance(cs, v.value, 0) match {
      case Some(p) =>
        genInstanceAlias(cs, v, p, o)
        tr.buffer = saveBuf
        return
      case None =>
    }
    v.dataType match {
      case _: ArrayType =>
        repeatedOf(cs, v.value) match {
          case Some(r) if v.ifExpr.isEmpty =>
            // the value is the repeated field itself: it has no accessor of its own, the accessors of the field are its own
            o.pub ++= ind(describe(List(s"Instance $kq is the repeated field ${q(idRaw(r.id))}; it has no accessors of its own"), v.doc, Nil), 1)
            o.pub += ""
            tr.buffer = saveBuf
            return
          case _ => throw new AdaUnsupported("value instance that is an array, other than a repeated field under another name")
        }
      case _ =>
    }
    val t = guard(path)(tr.translate(v.value))
    val ct = v.ifExpr.map(c => guard(path)(tr.translate(c)))
    val (hasGuard, usesBuf) = valueInfo(cs, v)
    val isSlice = v.dataType match { case _: BytesType | _: StrType => true; case _ => false }
    val params = if (usesBuf) s"This : T; Buffer : ${KT}Bytes" else "This : T"
    val args = if (usesBuf) "This, Buffer" else "This"
    val pre0 = if (usesBuf) "Valid (This) and then Belongs_To (This, Buffer)" else "Valid (This)"
    if (usesBuf && !hasBelongs(cs)) throw new AdaUnsupported("value instance that needs the buffer in a type without slices")
    var pre = pre0
    val bufferText = if (usesBuf) List("Buffer is the buffer that This was parsed from") else Nil
    val computed = List("Computed from the fields at every call") ++ bufferText ++ (if (hasGuard) List(s"Requires ${hasNm(bs)}") else Nil)
    if (hasGuard) {
      val gs = ct.toList.flatMap(c => c.guards ++ List(if (c.prec >= 3) s"(${c.code})" else c.code)) ++ t.guards
      val hasText =
        if (v.ifExpr.isDefined) List(s"True if the instance $kq has a value", "Its condition (`if`) must be defined and hold, and its expression must be defined")
        else if (gs.exists(g => g.contains("Kaitai.Floats.Is_Finite") || g.contains("Kaitai.Float_Arithmetic.")))
          List(s"True if the instance $kq has a value", "Its expression is not defined if a field that it uses is not there, an operation in it overflows or divides by zero, an index is out of range, or a float that it uses is infinity or not-a-number")
        else List(s"True if the instance $kq has a value", "Its expression is not defined if a field that it uses is not there, an operation in it overflows or divides by zero, or an index is out of range")
      o.pub ++= ind(describe(hasText, DocSpec.EMPTY, bufferText) ++ List(s"function ${hasNm(bs)} ($params) return Boolean", s"with Pre => $pre0;", ""))
      o.privFuncs += s"function ${hasNm(bs)} ($params) return Boolean"
      o.privFuncs += s"is (${if (gs.isEmpty) "True" else gs.distinct.mkString("\n and then ")});"
      o.privFuncs += ""
      pre = s"$pre0 and then ${hasNm(bs)} ($args)"
    }
    v.dataType match {
      case et: EnumType =>
        if (isWide(et.enumSpec.get)) throw new AdaUnsupported("value instance of an enumeration that has a value beyond 63 bits")
        val ada = KT + "S64"
        val spec = et.enumSpec.get
        val tyName = enumTypeName(spec)
        val q = tyName.split('.').dropRight(1).mkString(".") match { case "" => ""; case x => x + "." }
        val enumAfter = bufferText ++ (if (hasGuard) List(s"Requires ${hasNm(bs)}") else Nil)
        accessor(o, s"${bs}_Value", ada, pre, None, t.code, params,
          describe(List(s"Instance $kq as the integer that its expression delivers, a Kaitai.Types.S64"), DocSpec.EMPTY, List("Computed from the fields at every call") ++ enumAfter))
        accessor(o, nm, tyName, s"$pre and then ${q}Is_${enumTy(spec)} (${bs}_Value ($args))", None,
          s"${q}To_${enumTy(spec)} (${bs}_Value ($args))", params,
          labelComment(s"Instance $kq", tyName, q, spec, bs, "The integer", v.doc, enumAfter))
      case _: IntType =>
        if (t.vt == VFloat) throw new AdaUnsupported("value instance of an integer type whose expression is a float")
        accessor(o, nm, KT + "S64", pre, None, t.code, params,
          describe(List(s"Instance $kq, an integer (a Kaitai.Types.S64)"), v.doc, computed))
      case _: BooleanType =>
        accessor(o, nm, "Boolean", pre, None, t.code, params, describe(List(s"Instance $kq, a boolean"), v.doc, computed))
      case _: FloatType =>
        accessor(o, nm, "Kaitai.Floats.F64", pre, None, tr.asFloat(t).code, params,
          describe(List(s"Instance $kq, a float (a Kaitai.Floats.F64)"), v.doc, computed))
      case _: BytesType | _: StrType =>
        t.vt match {
          case VBytes | VStr(_) =>
            accessor(o, nm, KT + "Slice", pre, Some(s"${KT}Within ($nm'Result, Buffer)"), t.code, params,
              describe(List(s"Instance $kq, ${whatIs(v.dataType)}, as a slice of the buffer"), v.doc, computed))
          case VBytesLit(_) | VStrLit(_) =>
            genConstantInstance(v, nm, bs, constantOf(cs, v).get, pre, usesBuf, if (hasGuard) List(s"Requires ${hasNm(bs)}") else Nil, o)
          case VMade(m) =>
            genMadeInstance(v, nm, bs, m, t, pre, usesBuf, if (hasGuard) List(s"Requires ${hasNm(bs)}") else Nil, o)
          case _ => throw new AdaUnsupported("value instance of bytes or string that is not a field and not known when the code is generated")
        }
      case ut: UserType =>
        t.vt match {
          case VUser(c) if c eq ut.classSpec.get =>
            val pkg = packageOf(c)
            // what the value refers to is known where it is a component of This; the case of a switch of another
            // type is not (its `Belongs_To` is private to that type), and the caller asks `Belongs_To` of the result
            val held = t.code.matches("This\\.[A-Za-z0-9_]+")
            val belongs = if (hasBelongs(c) && held) s" and then $pkg.Belongs_To ($nm'Result, Buffer)" else ""
            val notBelongs = if (hasBelongs(c) && !held) List("What the value refers to is not part of the contract: ask Belongs_To of the result") else Nil
            accessor(o, nm, s"$pkg.T", pre, Some(s"$pkg.Valid ($nm'Result)$belongs"), t.code, params,
              describe(List(s"Instance $kq, a value of the type ${q(c.nameAsStr)}"), v.doc, computed ++ notBelongs))
          case VCondUser(c, cond, a, b) if c eq ut.classSpec.get =>
            genCondProcessedInstance(v, nm, c, cond, a, b, pre, o)
          case _ => throw new AdaUnsupported("value instance of a user type whose expression is not a value of that type")
        }
      case other => throw new AdaUnsupported(s"value instance of type $other")
    }
    tr.buffer = saveBuf
  }

  /** The most bytes of a constant for which an accessor also returns it as a `Kaitai.Texts.Text`, which is a value of that size on the stack */
  private val TextLimit = 1024

  /**
    * A value instance of bytes or a string that is made from fields: the accessors of a made value (see "Made bytes and
    * strings" of docs/codegen.md), a procedure that makes it in the array of the caller and, where the description
    * bounds its size, a function that returns it as a `Text`. Nothing is kept in `T`.
    */
  private def genMadeInstance(v: ValueInstanceSpec, nm: String, bs: String, m: Made, t: ATr, pre: String, usesBuf: Boolean, requires: List[String], o: Out): Unit = {
    val kq = q(idRaw(v.id))
    val bound = m.bound
    opTypes += "Status_Kind"; opTypes += "Length"
    val encText = if (!m.isStr) "bytes" else if (m.enc == "ASCII") "a string of ASCII characters (every byte is below 128, so it is valid in UTF-8 and in every encoding that includes ASCII)" else s"a string in ${m.enc}"
    val what = s"Instance $kq, $encText, which the description makes from fields"
    val after = List("Made at every call: nothing of it is kept in This") ++ (if (usesBuf) List("Buffer is the buffer that This was parsed from") else Nil) ++ requires
    val bufParam = if (usesBuf) s"; Buffer : ${KT}Bytes" else ""
    val params = s"This : T$bufParam; Storage : in out ${KT}Bytes; Last : out ${KT}Length; Outcome : out ${KT}Status_Kind"
    val bufTag = if (usesBuf) tag("param", "Buffer", "The buffer that This was parsed from") else Nil
    val room = bound.map(n => s"It has room for $n bytes at most").getOrElse("The description does not bound the size of the value")
    o.pub ++= ind(describe(List(what, "It is written to Storage, from Storage'First"), v.doc, after) ++
      tag("param", "This", "The value that has the instance") ++ bufTag ++
      tag("param", "Storage", s"Where the value goes, from Storage'First, which must be at least 1. $room. If Outcome is not Success, what Storage holds from Storage'First is not defined") ++
      tag("param", "Last", "The index in Storage of the last byte of the value: Storage'First - 1 if the value is empty or Outcome is not Success") ++
      tag("param", "Outcome", "Success, or Capacity_Exceeded if Storage is too small"))
    o.pub += s"   procedure $nm ($params)"
    o.pub += "   with"
    o.pub += s"     Pre  => $pre and then Storage'First >= 1,"
    o.pub += s"     Post =>"
    o.pub += s"       ${KC}Is_Cursor (Storage, Last)"
    o.pub += s"       and then (Outcome = ${KT}Success or else (Outcome = ${KT}Capacity_Exceeded and then Last = Storage'First - 1))" +
      bound.map(n => s"\n       and then (if Storage'Length >= $n then Outcome = ${KT}Success);").getOrElse(";")
    o.pub += ""
    val lines = appendLines(m.parts, "Storage", "Last", "OK", m.leaves.map(_.code).iterator, Iterator.from(1))
    val text = lines.mkString("\n")
    val warn = (if (!text.contains("This")) List("   pragma Warnings (Off, This);") else Nil) ++
      (if (usesBuf && !text.contains("Buffer")) List("   pragma Warnings (Off, Buffer);") else Nil)
    o.bodyAfter ++= List(s"procedure $nm ($params) is") ++ warn ++ List("   OK : Boolean := True;", "begin", "   Last := Storage'First - 1;") ++
      ind(lines) ++ List("   if not OK then", "      Last := Storage'First - 1;", "   end if;", s"   Outcome := (if OK then ${KT}Success else ${KT}Capacity_Exceeded);", s"end $nm;", "")
    if (t.code.nonEmpty) {
      val ty = s"${bs}_Text"
      o.pub ++= ind(describe(List(s"The value of $kq as a value of its own, of the size that the description bounds"), DocSpec.EMPTY,
        List("It needs no array of the caller and no Outcome")))
      o.pub += s"   subtype $ty is ${KX}Text (${bound.get});"
      o.pub += ""
      o.pub ++= ind(describe(List(s"Instance $kq, $encText, which the description makes from fields, as a $ty"), DocSpec.EMPTY, after) ++
        tag("param", "This", "The value that has the instance") ++ bufTag)
      o.pub += s"   function $nm (This : T$bufParam) return $ty"
      o.pub += s"   with Pre => $pre;"
      o.pub += ""
      o.privFuncs += s"function $nm (This : T$bufParam) return $ty"
      o.privFuncs += s"is (${t.code});"
      o.privFuncs += ""
    }
  }

  override def processedUserNotSupported(cs: ClassSpec, a: AttrSpec): Option[String] =
    if (isLate(cs, a)) Some(s"field `${idRaw(a.id)}` with `process`, of a type in a cycle, in a conditional expression")
    else None

  /**
    * A value instance of a user type that is a choice between a field and a field with `process`: a procedure that gives
    * the one field as it is or undoes the processing of the other into the array of the caller and parses the value from
    * there (the accessor of the processed field), so that the value refers to the buffer or to `Storage`.
    */
  private def genCondProcessedInstance(v: ValueInstanceSpec, nm: String, c: ClassSpec, cond: String, a: ATr, b: ATr, pre: String, o: Out): Unit = {
    val kq = q(idRaw(v.id))
    val pkg = packageOf(c)
    opTypes += "Status_Kind"
    val params = s"This : T; Buffer : ${KT}Bytes; Storage : in out ${KT}Bytes; Result : out $pkg.T; Outcome : out ${KT}Status_Kind"
    o.pub ++= ind(describe(List(s"Instance $kq, a value of the type ${q(c.nameAsStr)}: one of two fields as it is, or the other with the processing (`process`) undone into Storage and the value parsed from there"),
      v.doc, List("Computed from the fields at every call: Parse does not do this and This does not keep the result")) ++
      tag("param", "This", "The value that has the instance") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "Storage", "Where the processed bytes go, from Storage'First, which must be at least 1. It must have room for as many bytes as the processed field has. It is not touched if the other field is chosen") ++
      tag("param", "Result", "The value. Valid if and only if Outcome is Success. It refers to Buffer or to Storage, so both must stay unchanged while Result is used") ++
      tag("param", "Outcome", "Success, Capacity_Exceeded if Storage is too small, Arithmetic_Error if the key of the process is not defined, or else why the value was not accepted"))
    o.pub += s"   procedure $nm ($params)"
    o.pub += "   with"
    o.pub += s"     Pre  => $pre and then Storage'First >= 1,"
    o.pub += s"     Post => $pkg.Valid (Result) = (Outcome = ${KT}Success);"
    o.pub += ""
    def branch(t: ATr): List[String] = t.vt match {
      case _: VProcUser => List(s"${t.code} (This, Buffer, Storage, Result, Outcome);")
      case _ => List(s"Result := ${t.code};", s"Outcome := ${KT}Success;")
    }
    o.bodyAfter ++= List(s"procedure $nm ($params) is", "begin", s"   if $cond then") ++ ind(branch(a), 2) ++ List("   else") ++ ind(branch(b), 2) ++
      List("   end if;", s"end $nm;", "")
  }

  /** The aggregate of the bytes of a constant, in lines of at most 16 */
  private def constantAggregate(bytes: List[Int]): List[String] =
    if (bytes.size <= 16) List(AdaTranslator.aggregate(bytes))
    else {
      val lines = bytes.grouped(16).map(g => g.map(b => f"16#$b%02X#").mkString(", ")).toList
      lines.zipWithIndex.map { case (l, i) => (if (i == 0) "(" else " ") + l + (if (i == lines.size - 1) ")" else ",") }
    }

  /**
    * A value instance of bytes or a string whose value is known when the code is generated: a constant of the package
    * (not in `T`) and the accessors of a made value (see "Made bytes and strings" of docs/codegen.md): a procedure that
    * writes it to the array of the caller and, where the size is small, a function that returns it as a `Text`.
    */
  private def genConstantInstance(v: ValueInstanceSpec, nm: String, bs: String, info: ConstInfo, pre: String, usesBuf: Boolean, requires: List[String], o: Out): Unit = {
    val kq = q(idRaw(v.id))
    val n = info.bytes.size
    val isStr = v.dataType.isInstanceOf[StrType]
    val c = info.name
    if (info.own) {
      val agg = constantAggregate(info.bytes)
      o.privConsts += s"$c : constant ${KT}Bytes (1 .. $n) :="
      o.privConsts ++= agg.map("   " + _)
      o.privConsts(o.privConsts.size - 1) = o.privConsts.last + ";"
      o.privConsts += ""
    }
    opTypes += "Status_Kind"; opTypes += "Length"
    if (n <= 16 && n > 0) opTypes += "Bytes"
    val shown = if (n <= 16 && n > 0) Some(s"${KT}Bytes'${AdaTranslator.aggregate(info.bytes)}") else None
    val bytesText = s"$n byte${if (n == 1) "" else "s"}"
    val what = s"Instance $kq, ${if (isStr) "a string" else "bytes"} that the description gives as a constant: $bytesText${if (isStr) ", the string in UTF-8" else ""}"
    val after = List("The same at every call: it does not depend on the data") ++ requires
    val last = if (n == 0) "Storage'First - 1" else s"Storage'First + ${n - 1}"
    val content = shown.map(a => s" and then Storage (Storage'First .. Last) = $a").getOrElse("")
    // the condition (`if`) reads the fields, which are slices of the buffer: then the precondition needs it
    val bufParam = if (usesBuf) s"; Buffer : ${KT}Bytes" else ""
    val params = s"This : T$bufParam; Storage : in out ${KT}Bytes; Last : out ${KT}Length; Outcome : out ${KT}Status_Kind"
    val bufTag = if (usesBuf) tag("param", "Buffer", "The buffer that This was parsed from") else Nil
    o.pub ++= ind(describe(List(what, "It is written to Storage, from Storage'First"), v.doc, after) ++
      tag("param", "This", "The value that has the instance") ++ bufTag ++
      tag("param", "Storage", s"Where the value goes, from Storage'First, which must be at least 1. It must have room for $bytesText") ++
      tag("param", "Last", "The index in Storage of the last byte of the value: Storage'First - 1 if the value is empty or Outcome is not Success") ++
      tag("param", "Outcome", "Success, or Capacity_Exceeded if Storage is too small"))
    o.pub += s"   procedure $nm ($params)"
    o.pub += "   with"
    o.pub += s"     Pre  => $pre and then Storage'First >= 1,"
    o.pub += s"     Post =>"
    o.pub += s"       (Outcome = ${KT}Success) = (Storage'Length >= $n)"
    o.pub += s"       and then (if Outcome = ${KT}Success then Last = $last$content else Last = Storage'First - 1);"
    o.pub += ""
    // a copy of a constant array is a plain assignment: the size is known, so the compiler writes the copy in line
    // (Kaitai.Composing.Append_Bytes takes 90 more instructions for 3 bytes, see "Made bytes and strings" of docs/codegen.md)
    val body =
      if (n == 0) List("   Last := Storage'First - 1;", s"   Outcome := ${KT}Success;")
      else List(s"   if Storage'Length < $n then", "      Last := Storage'First - 1;", s"      Outcome := ${KT}Capacity_Exceeded;", "   else",
        s"      Last := Storage'First + ${n - 1};", s"      Storage (Storage'First .. Last) := $c;", s"      Outcome := ${KT}Success;", "   end if;")
    o.bodyAfter ++= List(s"procedure $nm ($params) is", "   pragma Warnings (Off, This);") ++
      (if (usesBuf) List("   pragma Warnings (Off, Buffer);") else Nil) ++
      (if (n == 0) List("   pragma Unmodified (Storage);") else Nil) ++ List("begin") ++ body ++ List(s"end $nm;", "")
    if (n <= TextLimit) {
      val ty = s"${bs}_Text"
      val post = s"$nm'Result.Size = $n" + shown.map(a => s" and then $nm'Result.Data = $a").getOrElse("")
      o.pub ++= ind(describe(List(s"The value of $kq as a value of its own, of the size that the description gives"), DocSpec.EMPTY,
        List("It needs no array of the caller and no Outcome")))
      o.pub += s"   subtype $ty is Kaitai.Texts.Text ($n);"
      o.pub += ""
      o.pub ++= ind(describe(List(s"Instance $kq, ${if (isStr) "a string" else "bytes"} that the description gives as a constant, as a $ty"), DocSpec.EMPTY, after) ++
        tag("param", "This", "The value that has the instance") ++ bufTag)
      o.pub += s"   function $nm (This : T$bufParam) return $ty"
      o.pub += s"   with Pre => $pre, Post => $post;"
      o.pub += ""
      o.privFuncs += s"function $nm (This : T$bufParam) return $ty"
      o.privFuncs += s"is (Capacity => $n, Size => $n, Data => $c);"
      o.privFuncs += ""
    }
  }

  /**
    * The parse instance that the expression of a value instance is, under another name or with a cast to its own type:
    * an instance that `Parse` does not keep, which a function cannot return, so the value instance is a procedure that
    * parses it, as the instance itself.
    */
  private def aliasedParseInstance(cs: ClassSpec, e: Ast.expr, depth: Int): Option[ParseInstanceSpec] = e match {
    case Ast.expr.Name(Ast.identifier(n)) if !n.startsWith("_") && depth < 8 =>
      memberOpt(cs, n) match {
        case Some(p: ParseInstanceSpec) if p.cond.repeat == NoRepeat && instanceNotKept(cs, p).isDefined => Some(p)
        case Some(v: ValueInstanceSpec) if v.ifExpr.isEmpty => aliasedParseInstance(cs, v.value, depth + 1)
        case _ => None
      }
    case Ast.expr.CastToType(v, ty) =>
      aliasedParseInstance(cs, v, depth).map { p =>
        val shown = ty.names.mkString("::") + (if (ty.isArray) "[]" else "")
        val target = if (ty.isArray) None else (try Some(provider.resolveClassSpec(ty)) catch { case _: Throwable => None })
        (p.dataType, target) match {
          case (ut: UserType, Some(c)) if ut.classSpec.exists(_ eq c) => p
          case _ => throw new AdaUnsupported(s"cast of the parse instance `${idRaw(p.id)}` to `$shown`, which is not its type")
        }
      }
    case _ => None
  }

  /** A value instance that is a parse instance that `Parse` does not keep: the procedure of the instance, under the name of the value instance. */
  private def genInstanceAlias(cs: ClassSpec, v: ValueInstanceSpec, p: ParseInstanceSpec, o: Out): Unit = {
    val nm = plain(idRaw(v.id))
    val k = idRaw(v.id)
    if (v.ifExpr.isDefined) throw new AdaUnsupported(s"value instance `$k` with `if` that is the parse instance `${idRaw(p.id)}`")
    if (p.cond.ifExpr.isDefined) throw new AdaUnsupported(s"value instance `$k` that is the parse instance `${idRaw(p.id)}`, which has `if`")
    if (instanceWindow(cs, p).exists(!_.own))
      throw new AdaUnsupported(s"value instance `$k` that is the parse instance `${idRaw(p.id)}`, which is read from the window of a field of the root: the procedure of the alias would have to take the window as well")
    val ut = p.dataType match {
      case u: UserType => u
      case _ => throw new AdaUnsupported(s"value instance `$k` that is the parse instance `${idRaw(p.id)}`, which is not a value of a type")
    }
    val (resT, _) = storedType(p.dataType, v.path)
    val pkg = userPkg(ut); opTypes += "Status_Kind"
    val pre = if (hasBelongs(cs)) "Valid (This) and then Belongs_To (This, Buffer)" else "Valid (This)"
    val post = s"$pkg.Valid (Result) = (Outcome = ${KT}Success)" + (if (hasBelongs(ut.classSpec.get)) s" and then $pkg.Belongs_To (Result, Buffer)" else "")
    val spec = s"procedure $nm (This : T; Buffer : ${KT}Bytes; Result : out $resT; Outcome : out ${KT}Status_Kind)"
    o.unread += nm
    o.pub ++= ind(describe(List(s"Instance ${q(k)}, ${whatIs(p.dataType)}"), v.doc,
      List(s"It is the parse instance ${q(idRaw(p.id))} under another name, or with a cast to its type: this procedure parses it at every call, and This does not keep it")) ++
      tag("param", "This", "The value that has the instance") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "Result", "The instance. Valid if and only if Outcome is Success") ++
      tag("param", "Outcome", "Success, or why the instance could not be parsed"))
    o.pub += s"   $spec"
    o.pub += s"   with Pre => $pre, Post => $post;"
    o.pub += ""
    o.bodyAfter ++= List(s"$spec is") ++ List("begin") ++ ind(List(s"${plain(idRaw(p.id))} (This, Buffer, Result, Outcome);")) ++ List(s"end $nm;", "")
  }

  private def genParseInstance(cs: ClassSpec, p: ParseInstanceSpec, o: Out): Unit = {
    tr.inParseInstance = true
    try genParseInstanceBody(cs, p, o)
    finally tr.inParseInstance = false
  }

  private def genParseInstanceBody(cs: ClassSpec, p: ParseInstanceSpec, o: Out): Unit = {
    val nm = plain(idRaw(p.id))
    val bs = base(idRaw(p.id))
    val path = p.path
    if (AdaTranslator.hasProcess(p.dataType)) throw new AdaUnsupported("parse instance with `process`")
    if (p.pos.isEmpty) throw new AdaUnsupported("parse instance without `pos`")
    p.dataType match {
      case _: SwitchType => throw new AdaUnsupported("parse instance whose type depends on a value")
      case _ =>
    }
    val sc = new Scope
    val rc = RC("L", if (storesOrder(cs)) "This.Order" else "", sc, path)
    val rootIo = ioOf(p) match {
      case None => false
      case Some(e) if isRootIoExpr(e) => true
      case Some(_) => false
    }
    val win: Option[Window] = ioOf(p).filterNot(isRootIoExpr).map { e =>
      windowIo(cs, e, checkLate = true) match {
        case Left(msg) => throw new AdaUnsupported(msg)
        case Right(w) => w
      }
    }
    win.foreach { _ =>
      if (p.cond.repeat != NoRepeat) throw new AdaUnsupported("parse instance with `repeat` and an `io` of a field")
      if (attrExprs(p).exists(mentionsIo))
        throw new AdaUnsupported("`_io` in an expression of a parse instance that has an `io` of a field: it is the stream of the type for the other targets")
    }
    val dt = p.dataType
    val (resT, _) = storedType(dt, path)
    val belongsOk = hasBelongs(cs)
    val pre0 = (if (belongsOk) s"Valid (This) and then Belongs_To (This, Buffer)" else "Valid (This)") +
      win.filterNot(_.own).map(w => s" and then ${KT}Within (${w.param}, Buffer)").getOrElse("")
    var pre = pre0
    p.cond.ifExpr.foreach { c =>
      val saved = tr.buffer
      val t = Tplain(c, rc.copy(s = "L"))
      // Has_X as a value instance function
      val gs = t.guards ++ List(if (t.prec >= 3) s"(${t.code})" else t.code)
      o.pub ++= ind(describe(List(s"True if the instance ${q(idRaw(p.id))} is there", "It has a condition (`if`) in the description, which is evaluated at every call"),
        DocSpec.EMPTY) ++ List(s"function ${hasNm(bs)} (This : T) return Boolean", "with Pre => Valid (This);", ""))
      o.privFuncs += s"function ${hasNm(bs)} (This : T) return Boolean"
      o.privFuncs += s"is (${gs.distinct.mkString("\n and then ")});"
      o.privFuncs += ""
      pre = s"$pre0 and then ${hasNm(bs)} (This)"
      if (t.usesBuffer) throw new AdaUnsupported("condition of a parse instance that needs the buffer")
    }
    if (p.cond.repeat != NoRepeat) {
      // the instance with `repeat`: the elements are those of a field, behind a procedure that checks them all
      if (AdaTranslator.fixedElement(dt).isDefined)
        throw new AdaUnsupported("parse instance with `repeat` whose elements are integers or floats of a fixed size, that the `seq` does not need")
      dt match {
        case _: UserType | _: BytesType | _: StrType =>
        case other => throw new AdaUnsupported(s"parse instance with `repeat` of $other")
      }
      // the other targets read the instance when it is first asked for, with the elements up to the current one in it
      if (namesField(cs, attrExprs(p), p))
        throw new AdaUnsupported(s"parse instance `${idRaw(p.id)}` with `repeat` whose own expressions (`repeat-expr`, `repeat-until`, `valid`, an argument or a size) use the instance itself")
      val comment = p.doc
      genRepeatCursor(cs, p, dt, p.cond.repeat, pre, if (p.cond.ifExpr.isDefined) Some(hasNm(bs)) else None, comment, o, rc.copy(s = "S"), inst = true, rootIo = rootIo)
      return
    }
    if (isConverted(cs, p)) {
      genLateInstance(cs, p, o, rc, pre, if (p.cond.ifExpr.isDefined) Some(hasNm(bs)) else None, belongsOk)
      return
    }
    val post = dt match {
      case ut: UserType =>
        val pkg = userPkg(ut); opTypes += "Status_Kind"
        Some(s"$pkg.Valid (Result) = (Outcome = ${KT}Success)" + (if (hasBelongs(ut.classSpec.get)) s" and then $pkg.Belongs_To (Result, Buffer)" else ""))
      case _: BytesType | _: StrType => Some(s"${KT}Within (Result, Buffer)")
      case _ => None
    }
    val winParam = win.filterNot(_.own).map(w => s" ${w.param} : ${KT}Slice;").getOrElse("")
    val spec = s"procedure $nm (This : T; Buffer : ${KT}Bytes;$winParam Result : out $resT; Outcome : out ${KT}Status_Kind)"
    o.unread += nm
    val k = idRaw(p.id)
    val instIs = dt match {
      case et: EnumType => s"${whatIs(dt)}, the number of a label of the enumeration ${q(et.enumSpec.get.name.last)}"
      case _: BytesType | _: StrType => s"${whatIs(dt)}, as a slice of the buffer"
      case _ => whatIs(dt)
    }
    val resultTag = dt match {
      case _: UserType => "The instance. Valid if and only if Outcome is Success"
      case _ => "The instance. It is meaningful only if Outcome is Success"
    }
    val instAfter = List("It has a position of its own in the data (`pos`), which Parse does not read: this procedure parses it at every call, and This does not keep it") ++
      (if (rootIo) List("It is read from the whole of Buffer (`io: _root._io`)") else Nil) ++
      win.map(w => if (w.own) s"It is read from the window of the field ${q(idRaw(w.field.id))} of This (`io: ${idRaw(w.field.id)}._io`), which Parse kept: ${w.accessor}"
        else s"It is read from the window of the field ${q(idRaw(w.field.id))} of the root (`io: _root.${idRaw(w.field.id)}._io`), which is the argument ${w.param}").toList ++
      (if (p.cond.ifExpr.isDefined) List(s"Requires ${hasNm(bs)}") else Nil)
    o.pub ++= ind(describe(List(s"Instance ${q(k)}, $instIs"), p.doc, instAfter) ++
      tag("param", "This", "The value that has the instance") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      win.filterNot(_.own).toList.flatMap(w => tag("param", w.param, s"The window of the field ${q(idRaw(w.field.id))} of the root: ${w.accessor} of the root, which Parse of the root keeps")) ++
      tag("param", "Result", resultTag) ++
      tag("param", "Outcome", "Success, or why the instance could not be parsed"))
    o.pub += s"   $spec"
    o.pub += s"   with Pre => $pre${post.map(x => s", Post => $x").getOrElse("")};"
    o.pub += ""
    // body
    val posT = T(p.pos.get, rc, "Pos")
    val seek = guarded(posT.guards, List(seekPos("L", posT, p, dt)), rc)
    val reads = readValue(dt, "Result", rc, defaultTarget = true) ++ p.valid.toList.flatMap(v => validate(v, dt, "Result", rc))
    val init =
      if (rootIo) s"L : ${KS}Stream := ${KS}Open (Buffer);"
      else win match {
        case Some(w) => s"L : ${KS}Stream := ${KS}Open (Buffer, ${if (w.own) s"This.${w.component}" else w.param});"
        case None => s"L : ${KS}Stream := This.Io;"
      }
    val bit = if (sc.bit) List(s"Bit : ${KT}U64;") else Nil
    val bodyStmts = seek ++ reads ++ List(s"Outcome := ${KS}Status (L);")
    val text = bodyStmts.mkString("\n")
    val unref = if (text.contains("This")) Nil else List("pragma Warnings (Off, This);")
    instReads((cs.nameAsStr, k)) = InstRead(seek, reads, sc.decls.toList ++ bit)
    o.bodyAfter ++= List(s"$spec is") ++ ind(List(init) ++ sc.decls.toList ++ bit ++ unref) ++ List("begin") ++ ind(bodyStmts) ++ List(s"end $nm;", "")
  }

  /**
    * A parse instance of a type that contains the type that has it: the types would need each other declared first.
    * `Parse` does not read an instance, so the procedure that parses it moves to the package `Deferred`, after both
    * types. What it needs from this type, the stream at the position that `pos` gives, a procedure here computes
    * (`X_Open`): `pos` may read the fields of the type, which the package `Deferred` cannot see.
    */
  private def genLateInstance(cs: ClassSpec, p: ParseInstanceSpec, o: Out, rc: RC, pre: String, hasName: Option[String], belongsOk: Boolean): Unit = {
    val nm = plain(idRaw(p.id))
    val bs = base(idRaw(p.id))
    val k = idRaw(p.id)
    val ut = p.dataType.asInstanceOf[UserType]
    val y = ut.classSpec.get
    val oq = lateQual(cs)
    val yq = lateQual(y)
    val deep = sameCycle(cs, y)
    if (!lateInChildOf(cs)) opTypes += "Status_Kind"
    val openNm = s"${bs}_Open"
    val openSpec = s"procedure $openNm (This : T; Buffer : ${KT}Bytes; L : out ${KS}Stream)"
    o.pub ++= ind(describe(List(s"The stream of the instance ${q(k)}, positioned where its `pos` says"), DocSpec.EMPTY,
      List("The operation of the package Deferred that parses the instance needs it, since it cannot see the private part of this package",
        "If `pos` is not a position the stream has failed")) ++
      tag("param", "This", "The value that has the instance") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "L", "The stream")) ++ List(s"   $openSpec", s"   with Pre => $pre, Post => ${KS}Is_Valid (L, Buffer);", "")
    val posT = T(p.pos.get, rc, "Pos")
    val seek = guarded(posT.guards, List(seekPos("L", posT, p, p.dataType)), rc)
    val init = List("L := This.Io;")
    val sc = rc.scope
    val bit = if (sc.bit) List(s"Bit : ${KT}U64;") else Nil
    val stmts = init ++ seek
    val text = stmts.mkString("\n")
    val unref = (if (text.contains("This")) Nil else List("pragma Warnings (Off, This);")) ++
      (if (text.contains("Buffer")) Nil else List("pragma Warnings (Off, Buffer);"))
    o.bodyAfter ++= List(s"$openSpec is") ++ ind(sc.decls.toList ++ bit ++ unref) ++ List("begin") ++ ind(stmts) ++ List(s"end $openNm;", "")
    // the parts of the package Deferred
    if (!lateDirect(cs) && deep && !o.depthExported) {
      o.depthExported = true
      o.pub ++= ind(render(List(P("How many levels of nesting are left below This. The operations of the package Deferred pass it on, reduced by one, to the parsers that they call"))) ++ List(
        "function Depth (This : T) return Natural", "with Pre => Valid (This);", ""))
      o.privFuncs += "function Depth (This : T) return Natural"
      o.privFuncs += "is (This.Depth);"
      o.privFuncs += ""
    }
    val name = takeLateName(p.path, if (lateDirect(cs)) nm else latePfx(cs) + bs)
    val depth = if (lateDirect(cs)) "This.Depth" else s"${oq}Depth (This)"
    val preQ = s"${oq}Valid (This)" + (if (belongsOk) s" and then ${oq}Belongs_To (This, Buffer)" else "") +
      hasName.map(h => s" and then $oq$h (This)").getOrElse("")
    val postQ = s"${yq}Valid (Result) = (Outcome = ${KT}Success)" + (if (hasBelongs(y)) s" and then ${yq}Belongs_To (Result, Buffer)" else "")
    val sig = s"procedure $name (This : ${oq}T; Buffer : ${KT}Bytes; Result : out ${yq}T; Outcome : out ${KT}Status_Kind)"
    val spec = ind(describe(List(s"Instance ${q(k)} of ${q(cs.nameAsStr)}, ${whatIs(ut)}"), p.doc,
      List("It has a position of its own in the data (`pos`), which Parse does not read: this procedure parses it at every call, and This does not keep it",
        lateWhy(cs, p)) ++ hasName.map(h => s"Requires that it is there ($h)").toList) ++
      tag("param", "This", "The value that has the instance") ++
      tag("param", "Buffer", "The buffer that This was parsed from, unchanged") ++
      tag("param", "Result", "The instance. Valid if and only if Outcome is Success") ++
      tag("param", "Outcome", "Success, or why the instance could not be parsed") ++ List(
      sig, "with", s"  Pre  => $preQ,", s"  Post => $postQ;", ""))
    val parse =
      if (deep) List(s"   if $depth > 0 then", s"      ${yq}Parse (Result, Buffer, L, $depth - 1);", "   else",
        s"      ${KS}Fail (L, ${KT}Limit_Exceeded);", s"      ${yq}Parse (Result, Buffer, L, 0);", "   end if;")
      else List(s"   ${yq}Parse (${(List("Result", "Buffer", "L") ++ maxDepthArg(cs, y)).mkString(", ")});")
    val body = List(s"$sig is", s"   L : ${KS}Stream;", "begin", s"   $oq$openNm (This, Buffer, L);") ++ parse ++ List(
      s"   Outcome := ${KS}Status (L);", s"end $name;", "")
    lateParts += LatePart(cs, spec, Nil, body)
  }

  // ------------------------------------------------------- the window of an `io`

  /**
    * The stream of a parse instance that has `io: X._io` or `io: _root.X._io`: the window of the field `X` of the
    * type `owner`. `own` if the instance is of the owner itself, which then has the window in its record; otherwise
    * the instance takes the window as an argument, since the owner is parsed after the type of the instance.
    */
  case class Window(owner: ClassSpec, field: AttrSpec, own: Boolean) {
    /** Name of the function of the owner that gives the window */
    def accessor: String = s"${base(idRaw(field.id))}_Window"
    /** Name of the component of the record of the owner */
    def component: String = accessor
    /** Name of the parameter of the instance procedure that is not `own` */
    def param: String = s"Root_$accessor"
  }

  /** `X._io`, `_root.X._io` or `_parent.X._io`: the stream of a field, whatever the field is */
  private def isWindowIoShape(e: Ast.expr): Boolean = e match {
    case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(n)), Ast.identifier(Identifier.IO)) =>
      n != Identifier.ROOT && n != Identifier.PARENT && n != Identifier.IO
    case Ast.expr.Attribute(Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.ROOT | Identifier.PARENT)), _), Ast.identifier(Identifier.IO)) => true
    case _ => false
  }

  /** The window that the `io` of the parse instance names, or why the model has none */
  private def windowIo(cs: ClassSpec, e: Ast.expr, checkLate: Boolean): Either[String, Window] = {
    def find(owner: ClassSpec, name: String, own: Boolean): Either[String, Window] =
      owner.seq.find(a => idRaw(a.id) == name) match {
        case None => Left(s"`io` of `$name`, which is not a field of the type")
        case Some(a) => windowField(owner, a, checkLate).toLeft(Window(owner, a, own))
      }
    e match {
      case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(n)), Ast.identifier(Identifier.IO))
          if n != Identifier.ROOT && n != Identifier.PARENT && n != Identifier.IO => find(cs, n, own = true)
      case Ast.expr.Attribute(Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.ROOT)), Ast.identifier(n)), Ast.identifier(Identifier.IO)) =>
        val root = rootOf(cs)
        find(root, n, own = root eq cs)
      case Ast.expr.Attribute(Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.PARENT)), _), Ast.identifier(Identifier.IO)) =>
        Left("an `io` of a field of `_parent`: the window is kept in the type that has the field, and this one cannot reach its parent")
      case _ =>
        Left("an `io` that is not `_root._io`, `X._io` or `_root.X._io` of a field `X`: the stream of an instance, a value that is chosen by an expression, or a deeper path")
    }
  }

  /** Why the field cannot have a window; empty if it can */
  private def windowField(owner: ClassSpec, a: AttrSpec, checkLate: Boolean): Option[String] = {
    val shape = a.dataType match {
      case ut: UserTypeFromBytes if ut.process.isEmpty =>
        ut.bytes match {
          case BytesLimitType(_, None, false, None, None) | BytesEosType(None, false, None, None) => None
          case _ => Some("it is cut at a terminator or padding")
        }
      case _: UserTypeInstream => Some("it is read from the stream of the type, without a `size`")
      case _ => Some("it is not a field of a user type with `size` or `size-eos`")
    }
    shape.map(w => s"the window of the field `${idRaw(a.id)}` is not kept: $w").orElse {
      if (a.cond.ifExpr.isDefined) Some(s"the window of the field `${idRaw(a.id)}` is not kept: it has `if`")
      else if (a.cond.repeat != NoRepeat) Some(s"the window of the field `${idRaw(a.id)}` is not kept: it is repeated")
      else if (checkLate && isConverted(owner, a)) Some(s"the window of the field `${idRaw(a.id)}` is not kept: its type contains the type of the field")
      else None
    }
  }

  private lazy val windowFieldsMemo: Map[String, Set[String]] = {
    val m = mutable.Map[String, Set[String]]()
    allClasses.foreach { c =>
      c.instances.values.foreach {
        case p: ParseInstanceSpec if p.io.isDefined && !isRootIoExpr(p.io.get) =>
          windowIo(c, p.io.get, checkLate = false).foreach { w =>
            m(w.owner.nameAsStr) = m.getOrElse(w.owner.nameAsStr, Set.empty[String]) + idRaw(w.field.id)
          }
        case _ =>
      }
    }
    m.toMap
  }

  /** The fields of `cs` that other parse instances name in their `io`: `Parse` keeps their windows */
  private def windowFields(cs: ClassSpec): Set[String] = windowFieldsMemo.getOrElse(cs.nameAsStr, Set.empty)

  /** The window of the `io` of a parse instance, for the callers of the procedure of the instance */
  def instanceWindow(cs: ClassSpec, p: ParseInstanceSpec): Option[Window] =
    p.io.filterNot(isRootIoExpr).flatMap(e => windowIo(cs, e, checkLate = false).toOption)

  /**
    * The parse instances that name `_root._io` in the top-level type of their description: the stream of the type is
    * that of the top-level value, so they are instances without `io` (read from the stream that `Parse` was given, and
    * written by `Write` as any instance of the stream of the type)
    */
  private lazy val ownRootIo: Set[List[String]] =
    allClasses.filter(c => rootOf(c) eq c).flatMap { c =>
      c.instances.values.collect { case p: ParseInstanceSpec if p.io.exists(isRootIoExpr) => p.path }
    }.toSet

  /** The `io` of a parse instance, if it is another stream than that of its type */
  private def ioOf(p: ParseInstanceSpec): Option[Ast.expr] = if (ownRootIo.contains(p.path)) None else p.io

  private def isRootIoExpr(e: Ast.expr): Boolean = e match {
    case Ast.expr.Attribute(Ast.expr.Name(Ast.identifier(Identifier.ROOT)), Ast.identifier(Identifier.IO)) => true
    case _ => false
  }

  // -------------------------------------------------------------------- Parse

  private def genParseBody(cs: ClassSpec, o: Out, sc: Scope, params: String): List[String] = {
    val stmts = ListBuffer[String]()
    val decls = ListBuffer[String]()
    // a calculated byte order of a type that computes it itself
    val ownCalc: Option[CalcEndian] = cs.meta.endian match {
      case Some(ce: CalcEndian) if !containsParent(ce.on) => Some(ce)
      case _ => None
    }
    val rc = RC("S", if (storesOrder(cs)) "Order" else "", sc, cs.path)
    val pre = ListBuffer[String]()
    if (hasIo(cs)) pre += "This.Io := S;"
    keptParams(cs).foreach { p => pre += s"This.${plain(idRaw(p.id))} := ${paramName(idRaw(p.id))};" }
    wholeParams(cs).foreach { case (p, _) => pre += s"This.${plain(idRaw(p.id))} := ${paramName(idRaw(p.id))};" }
    refsOf(cs).foreach { r => pre += s"This.${r.adaName} := ${r.adaName};" }
    if (isRecursive(cs)) pre += "This.Depth := Depth;"
    ownCalc.foreach { ce =>
      decls += s"Order : ${KT}Byte_Order;"
      pre ++= guard(cs.path)(calcOrder(ce, "Order", rc))
    }
    if (storesOrder(cs)) pre += "This.Order := Order;"
    // a type without fields reads nothing: S is not modified
    // A loop, `if` or `case` that reads from S is followed by a proof statement that says what all statements before it
    // have done to S, so that the proof of the postcondition does not have to carry every step at once
    val bodyStmts = topStatements(o.parse.toList)
    val readsS = bodyStmts.map(st => st.exists(l => UsesStream.findFirstIn(l).isDefined))
    val cut = bodyStmts.zip(readsS).exists { case (st, r) => r && st.size > 1 }
    val lastRead = readsS.lastIndexOf(true)
    val parseLines = bodyStmts.zip(readsS).zipWithIndex.flatMap { case ((ls, reads), i) =>
      if (cut && reads && (ls.size > 1 || i == lastRead)) ls :+ s"pragma Assert (${KS}Advanced (S_Entry, S));" else ls
    }
    val all = pre.toList ++ parseLines
    val usesBuffer = all.exists(_.contains("Buffer"))
    val init = if (sc.needsInit || sc.passesThis) List("This := (others => <>);") else Nil
    val bit = if (sc.bit) List(s"Bit : ${KT}U64;") else Nil
    val unmod = if (cs.seq.isEmpty) List("pragma Unmodified (S);") else Nil
    // The statements are for the proof only: they are not executed even where assertions are enabled, as a program that
    // runs them with every field grows by a call and a message for each of them
    val entry =
      if (cut) List("pragma Assertion_Policy (Ghost => Ignore, Assert => Ignore);", s"S_Entry : constant ${KS}Stream := S with Ghost;")
      else Nil
    val declAll = decls.toList ++ sc.decls.toList ++ bit ++ unmod ++ entry
    List(s"procedure Parse ($params) is") ++ ind(declAll) ++ List("begin") ++
      ind(init ++ all ++ valueIoSets(cs) ++ List(s"This.Is_Valid := ${KS}OK (S);")) ++ List("end Parse;")
  }

  /** What `Parse` keeps of its stream for the value instances that use `_io` */
  private def valueIoSets(cs: ClassSpec): List[String] =
    if (valueUsesIo(cs)) List("This.Io_End := S;") else Nil

  // `Order` is a parameter of Parse when the caller computes it
}

object AdaClassCompiler extends LanguageCompilerStatic {
  override def getCompiler(tp: ClassTypeProvider, config: RuntimeConfig): LanguageCompiler = ???

  val KT = "Kaitai.Types."
  val KC = "Kaitai.Composing."
  val KX = "Kaitai.Texts."
  val KS = "Kaitai.Streams."
  val KB = "Kaitai.Byte_Arrays."
  val KStr = "Kaitai.Strings."
  val KW = "Kaitai.Writers."

  /** Names of local variables of Parse, which a parameter must not take */
  val ParamReserved: Set[String] = Set("sub", "bit", "s_entry", "element", "done", "value", "l", "result", "outcome", "position", "i", "start", "arg", "index", "kind", "raw", "target", "storage", "last", "inflated", "none")

  val Reserved: Set[String] = Set(
    // Ada reserved words
    "abort", "abs", "abstract", "accept", "access", "aliased", "all", "and", "array", "at", "begin", "body", "case",
    "constant", "declare", "delay", "delta", "digits", "do", "else", "elsif", "end", "entry", "exception", "exit", "for",
    "function", "generic", "goto", "if", "in", "interface", "is", "limited", "loop", "mod", "new", "not", "null", "of",
    "or", "others", "out", "overriding", "package", "parallel", "pragma", "private", "procedure", "protected", "raise",
    "range", "record", "rem", "renames", "requeue", "return", "reverse", "select", "separate", "some", "subtype",
    "synchronized", "tagged", "task", "terminate", "then", "type", "until", "use", "when", "while", "with", "xor",
    // names the generated code uses itself
    "t", "parse", "valid", "belongs_to", "next", "has_element", "remaining", "max_depth", "write", "this", "buffer", "s", "order",
    "is_valid", "io", "deferred", "io_end",
    // Standard
    "kaitai", "boolean", "true", "false", "natural", "positive", "integer", "string", "character", "standard"
  )
}
