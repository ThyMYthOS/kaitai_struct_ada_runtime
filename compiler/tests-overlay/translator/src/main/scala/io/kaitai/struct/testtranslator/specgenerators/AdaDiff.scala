package io.kaitai.struct.testtranslator.specgenerators

import java.io.{File, PrintWriter}

import io.kaitai.struct.{AdaClassCompiler, ClassTypeProvider, RuntimeConfig, Utils}
import io.kaitai.struct.JavaMain.CLIConfig
import io.kaitai.struct.exprlang.Ast
import io.kaitai.struct.datatype.DataType._
import io.kaitai.struct.datatype._
import io.kaitai.struct.format._
import io.kaitai.struct.formats.JavaKSYParser
import io.kaitai.struct.languages.PythonCompiler
import io.kaitai.struct.problems.ProblemSeverity
import io.kaitai.struct.translators.{AdaTranslator, AdaUnsupported}

import scala.collection.mutable
import scala.collection.mutable.ListBuffer

/**
  * Generator of the dump programs of scripts/diff-python.sh.
  *
  * For a description it writes two programs that print the same canonical dump
  * of everything in a parsed value: `dump_<name>.adb` (against the Ada parser
  * of the backend) and `dump_<name>.py` (against the Python parser of the same
  * compiler build). Both are written from the same list of members of every
  * type, so they print the same paths in the same order. A program takes
  * file names; for each it prints `@@ <file>`, then either the lines of the
  * dump or the single line `FAILED` (any failure while walking the whole
  * value) or `EXCEPTION <name>` (Ada only: the program raised), and lines
  * that start with `#why` that say why, which a comparison ignores.
  *
  * A line of the dump is `path = value`: integers and enumerations in
  * decimal, booleans 0 or 1, floats as the hex of their bits (`nan` for every
  * NaN), bytes and strings as the hex of the raw bytes, `absent` for a member
  * that is not there, `path.size = N` for a repetition, `path.case = Name`
  * for the chosen case of a switch whose cases are not all integers.
  *
  * Usage: AdaDiff FORMATS_DIRS IMPORT_DIR OUT_DIR NAME...
  * writes OUT_DIR/NAME/dump_NAME.adb, dump_NAME.py and NAME.leaves (a line
  * `skipped: reason` instead if the dump cannot be generated).
  */
object AdaDiff {
  def main(args: Array[String]): Unit = {
    if (args.length < 4) {
      Console.err.println("usage: AdaDiff FORMATS_DIR IMPORT_DIR OUT_DIR NAME...")
      sys.exit(2)
    }
    // the directories of the descriptions, separated by `:`; a name is looked for in them in turn
    val formatsDirs = args(0).split(":").toList
    val importDir = args(1)
    val outDir = args(2)
    args.drop(3).foreach { name =>
      val dir = new File(s"$outDir/$name")
      dir.mkdirs()
      def write(file: String, text: String): Unit = {
        val w = new PrintWriter(new File(dir, file), "UTF-8")
        try w.write(text) finally w.close()
      }
      try {
        val cliConfig = CLIConfig(importPaths = formatsDirs :+ importDir)
        val dir0 = formatsDirs.find(d => new File(s"$d/$name.ksy").exists).getOrElse(formatsDirs.head)
        def load(path: String): ClassSpecs = {
          val (specsOpt, errors) = JavaKSYParser.localFileToSpecs(path, cliConfig)
          if (errors.exists(p => p.severity != ProblemSeverity.Warning) || specsOpt.isEmpty)
            throw new AdaDiffSkip("the description does not load")
          specsOpt.get
        }
        val loaded = load(s"$dir0/$name.ksy")
        // An opaque type has no members that a dump could walk. The other targets have it as a parser generated from
        // the description of that name, so the dump takes the description that the name stands for: the program
        // reads the description again with an `imports` of it in place of `ks-opaque-types`
        def opaqueOf(dt: DataType): List[String] = dt match {
          case ut: UserType => ut.classSpec.filter(_.meta.isOpaque).map(_.nameAsStr).toList
          case st: SwitchType => st.cases.values.toList.flatMap(opaqueOf)
          case _ => Nil
        }
        val opaqueBuf = ListBuffer[String]()
        loaded.firstSpec.forEachRec { c => c.seq.foreach(a => opaqueBuf ++= opaqueOf(a.dataType)) }
        val opaque = opaqueBuf.toList.distinct
        val specs =
          if (opaque.isEmpty) loaded
          else {
            val text = scala.io.Source.fromFile(s"$dir0/$name.ksy", "UTF-8").mkString
            val flag = "(?m)^( +)ks-opaque-types: *true *$".r
            if (flag.findFirstIn(text).isEmpty) throw new AdaDiffSkip("an opaque type that the description does not name by `ks-opaque-types`")
            val imports = opaque.map(o => "    - " + o).mkString("\n")
            val changed = flag.replaceAllIn(text, m => scala.util.matching.Regex.quoteReplacement(s"${m.group(1)}imports:\n$imports"))
            // an import is looked for next to the description that has it
            val copies = opaque.map { o =>
              val from = formatsDirs.map(d => new File(s"$d/$o.ksy")).find(_.exists).getOrElse(throw new AdaDiffSkip(s"no description of the opaque type $o"))
              write(s"$o.ksy", scala.io.Source.fromFile(from, "UTF-8").mkString)
              new File(dir, s"$o.ksy")
            }
            val tmp = new File(dir, s"$name.ksy")
            write(s"$name.ksy", changed)
            try load(tmp.getPath) finally (tmp :: copies).foreach(_.delete())
          }
        val provider = new ClassTypeProvider(specs, specs.firstSpec)
        val gen = new AdaDiff(name, specs.firstSpec, provider, opaque.toSet)
        gen.run()
        write(s"dump_$name.adb", gen.adaText)
        write(s"dump_$name.py", gen.pyText)
        if (gen.pyWriteText.nonEmpty) {
          write(s"write_$name.py", gen.pyWriteText)
          write("notwritten.txt", gen.notWritten.mkString("", "\n", if (gen.notWritten.isEmpty) "" else "\n"))
          write("seqfields.txt", gen.seqFields.mkString("", "\n", "\n"))
        }
      } catch {
        case e: AdaDiffSkip => write("skipped", e.getMessage.replace('\n', ' ') + "\n")
        case e: AdaUnsupported => write("skipped", e.getMessage.replace('\n', ' ') + "\n")
      }
    }
  }
}

/** The dump cannot be generated for this description; the message is the reason */
class AdaDiffSkip(msg: String) extends RuntimeException(msg)

class AdaDiff(name: String, top: ClassSpec, provider: ClassTypeProvider, opaque: Set[String] = Set()) {
  // the compiler is configured as the one that wrote the parser: the names of what `--read-write` adds are the same
  private val cc = new AdaClassCompiler(provider.allClasses, top, RuntimeConfig(readWrite = sys.env.get("ADA_DIFF_WRITE").exists(v => v.nonEmpty && v != "0")))
  cc.foreignTypes = opaque
  private val tr = new AdaTranslator(provider, cc)

  private val KT = "Kaitai.Types."
  private def skip(msg: String): Nothing = throw new AdaDiffSkip(msg)

  var adaText = ""
  var pyText = ""
  /** The Python program that parses, checks and writes (only with `ADA_DIFF_WRITE`) */
  var pyWriteText = ""
  /** The names of the fields of the top-level type (`seq`), for `--set`: the other members of the dump are instances */
  def seqFields: List[String] = top.seq.map(a => idStr(a.id))
  /** The names of the members whose values `Write` does not give back (only with `ADA_DIFF_WRITE`) */
  var notWritten = List[String]()

  /** Set by the script with `--write`: the Ada program has a mode that writes the parsed value, and a Python program writes it too */
  private val writeMode: Boolean = sys.env.get("ADA_DIFF_WRITE").exists(v => v.nonEmpty && v != "0")
  /** Set by the script with `--build`: the Ada program has a mode that builds the parsed value again with the builders (needs `writeMode`) */
  private val buildMode: Boolean = writeMode && sys.env.get("ADA_DIFF_BUILD").exists(v => v.nonEmpty && v != "0")
  /** Set by the script with `--set`: the Ada program has a mode that sets the fields with setters, checks and writes (needs `writeMode`) */
  private val setMode: Boolean = writeMode && sys.env.get("ADA_DIFF_SET").exists(v => v.nonEmpty && v != "0")

  // ------------------------------------------------------------- type table

  private val ids = mutable.LinkedHashMap[String, Int]()
  private val classes = mutable.LinkedHashMap[String, ClassSpec]()
  private val queue = mutable.Queue[ClassSpec]()

  /** Number of the dump procedure of a class; the class is generated later */
  private def procOf(cs: ClassSpec): Int = ids.getOrElseUpdate(cs.nameAsStr, {
    classes(cs.nameAsStr) = cs
    queue.enqueue(cs)
    ids.size + 1
  })

  private def pkgOf(cs: ClassSpec): String = cc.fullPackageOf(cs)
  private val withs = mutable.LinkedHashSet[String]()
  /** The windows of fields of the root that instances take: a variable of the program holds each */
  private val windows = mutable.LinkedHashSet[String]()

  private def adaInt(dt: DataType): String = dt match {
    case CalcIntType => "S64"
    case _ => AdaTranslator.intInfo(dt).map(_._1).getOrElse(skip(s"integer type $dt"))
  }

  private def storedAda(dt: DataType): String = dt match {
    case et: EnumType => KT + adaInt(et.basedOn)
    case _: IntType => KT + adaInt(dt)
    case _: BooleanType => "Boolean"
    case FloatMultiType(w, _) => if (w.width == 4) KT + "U32" else KT + "U64"
    case _: BytesType | _: StrType => KT + "Slice"
    case ut: UserType => pkgOf(ut.classSpec.get) + ".T"
    case other => skip(s"type $other")
  }

  private def isIntCase(dt: DataType): Boolean = dt match {
    case _: IntType | _: EnumType => true
    case _ => false
  }

  private def idStr(id: Identifier): String = id.humanReadable

  // ----------------------------------------------------------- the members

  /** What a dump walks in a type: parameters, stored fields, instances (in the order of the description) */
  private def members(cs: ClassSpec): List[MemberSpec] = {
    // a parameter that is not an integer, a boolean or an enumeration is not kept: the parser gets what the type uses of it
    val params: List[MemberSpec] = cs.params.filter(p => p.dataType match {
      case _: IntType | _: EnumType | _: BooleanType => true
      case _ => false
    })
    val seq: List[MemberSpec] = cs.seq.filter(a => cc.isStored(a))
    // an instance that is a repeated field under another name has no accessors of its own; the field is dumped
    val inst: List[MemberSpec] = cs.instances.values.toList.filter {
      case v: ValueInstanceSpec => !v.dataType.isInstanceOf[ArrayType]
      case _ => true
    }
    params ++ seq ++ inst
  }

  /** Encoding of the string that a value instance holds, if its expression is a field */
  private def instanceEncoding(cs: ClassSpec, v: ValueInstanceSpec): String = {
    val saved = provider.nowClass
    provider.nowClass = cs
    try {
      tr.translate(v.value).vt match {
        case io.kaitai.struct.translators.VStr(enc) => enc
        case io.kaitai.struct.translators.VMade(m) if m.isStr && m.enc != "ASCII" => m.enc
        case _ => "UTF-8"
      }
    } catch { case _: Throwable => "UTF-8" }
    finally provider.nowClass = saved
  }

  private def encodingOf(cs: ClassSpec, m: MemberSpec, dt: DataType): String = dt match {
    case StrFromBytesType(_, enc, _) => enc
    case _ => m match {
      case v: ValueInstanceSpec => instanceEncoding(cs, v)
      case _ => "UTF-8"
    }
  }

  /** The name of the attribute of a member in the Python object: instances are properties, `_m_x` holds the value */
  private def pyAttr(id: Identifier): String = id match {
    case InstanceIdentifier(n) => n
    case other => PythonCompiler.idToStr(other)
  }

  private def pyLit(s: String): String = "'" + s.flatMap {
    case '\\' => "\\\\"
    case '\'' => "\\'"
    case '\n' => "\\n"
    case c => c.toString
  } + "'"

  private def pyClassName(cs: ClassSpec): String = cs.name.map(Utils.upperCamelCase).mkString(".")

  // ------------------------------------------------------------------- Ada

  private val adaOut = ListBuffer[String]()
  private var fresh = 0
  private def nm(p: String): String = { fresh += 1; s"$p$fresh" }

  private def ind(ls: List[String], n: Int = 1): List[String] = ls.map(l => if (l.isEmpty) l else ("   " * n) + l)

  /** A block `declare decls begin stmts end;` */
  private def blk(decls: List[String], stmts: List[String]): List[String] =
    List("declare") ++ ind(decls) ++ List("begin") ++ ind(stmts) ++ List("end;")

  /** Statements that print a leaf: value of Ada type `dt` in `code` (floats: raw bits; enums: the integer) */
  private def adaLeaf(dt: DataType, code: String, buf: String, path: String): List[String] = dt match {
    case _: BooleanType => List(s"Put_Bool ($path, $code);")
    case et: EnumType => adaLeaf(et.basedOn, code, buf, path)
    case _: IntType =>
      val signed = dt == CalcIntType || AdaTranslator.intInfo(dt).exists(_._2 < 0)
      if (signed) List(s"Put_S ($path, ${KT}S64 ($code));") else List(s"Put_U ($path, ${KT}U64 ($code));")
    case FloatMultiType(w, _) => List(s"Put_Float${w.width} ($path, $code);")
    case CalcFloatType => List(s"Put_Double ($path, $code);")
    case _: BytesType | _: StrType => List(s"Put_Hex ($path, $buf, $code);")
    case ut: UserType if ut.classSpec.get.meta.isOpaque => skip(s"the opaque type ${ut.classSpec.get.nameAsStr}, whose members are not known")
    case ut: UserType =>
      val cs = ut.classSpec.get
      val p = procOf(cs)
      val v = nm("V")
      val belongs = if (cc.hasBelongs(cs)) s" or else not ${pkgOf(cs)}.Belongs_To ($v, $buf)" else ""
      blk(List(s"$v : constant ${pkgOf(cs)}.T := $code;"), List(
        s"if not ${pkgOf(cs)}.Valid ($v)$belongs then",
        s"   Fail (\"invalid \" & $path);",
        "else",
        s"   Dump_$p ($buf, $v, $path);",
        "end if;"))
    case other => skip(s"value of type $other")
  }

  private def adaMember(cs: ClassSpec, m: MemberSpec, obj: String, buf: String, path: String): List[String] = {
    val pkg = pkgOf(cs)
    val mname = cc.memberName(cs, m.id)
    val bs = cc.memberBase(m.id)
    val has = s"$pkg.${cc.presenceName(cs, m.id)}"
    def absent: List[String] = List(s"Put_Absent ($path);")
    m match {
      case p: ParamDefSpec =>
        p.dataType match {
          case et: EnumType => adaLeaf(et, s"$pkg.${bs}_Value ($obj)", buf, path)
          case dt => adaLeaf(dt, s"$pkg.$mname ($obj)", buf, path)
        }
      case a: AttrSpec =>
        val body: List[String] =
          if (a.cond.repeat != NoRepeat) adaRepeat(cs, a, obj, buf, path)
          else a.dataType match {
            case st: SwitchType => adaSwitch(cs, a, st, obj, buf, path)
            case dt if AdaTranslator.hasProcess(dt) => adaProcessed(cs, a, dt, obj, buf, path)
            case ut: UserType if cc.lateNames(cs, a).isDefined =>
              val n = cc.lateNames(cs, a).get
              if (n.isLibraryUnit) withs += n.pkg
              val l = nm("L")
              val o = nm("Outcome")
              blk(List(s"$l : ${pkgOf(ut.classSpec.get)}.T;", s"$o : ${KT}Status_Kind;"), List(
                s"${n.pkg}.${n.accessor} ($obj, $buf, $l, $o);",
                s"if $o /= ${KT}Success then",
                s"   Fail (\"outcome \" & ${KT}Status_Kind'Image ($o) & \" \" & $path);",
                "else") ++ ind(adaLeaf(ut, l, buf, path)) ++ List("end if;"))
            case ut: UserType if ut.classSpec.exists(_ eq cs) =>
              val l = nm("L")
              val o = nm("Outcome")
              blk(List(s"$l : $pkg.T;", s"$o : ${KT}Status_Kind;"), List(
                s"$pkg.$mname ($obj, $buf, $l, $o);",
                s"if $o /= ${KT}Success then",
                s"   Fail (\"outcome \" & ${KT}Status_Kind'Image ($o) & \" \" & $path);",
                "else") ++ ind(adaLeaf(ut, l, buf, path)) ++ List("end if;"))
            case dt: EnumType => adaLeaf(dt, s"$pkg.${bs}_Value ($obj)", buf, path)
            case dt: FloatType => adaLeaf(dt, s"$pkg.${bs}_Bits ($obj)", buf, path)
            case dt => adaLeaf(dt, s"$pkg.$mname ($obj)", buf, path)
          }
        if (a.cond.ifExpr.isDefined) List(s"if $has ($obj) then") ++ ind(body) ++ List("else") ++ ind(absent) ++ List("end if;")
        else body
      case v: ValueInstanceSpec if cc.valueInstanceIsCondUser(cs, v) =>
        skip(s"`${v.id.humanReadable}` is a choice between a field and a processed field: what it refers to is in the buffer or in an array of the caller, according to the branch")
      case v: ValueInstanceSpec if cc.valueInstanceIsProcedure(cs, v) =>
        // the value is a parse instance that Parse does not keep: a procedure that parses it
        val l = nm("L")
        val o = nm("Outcome")
        blk(List(s"$l : ${storedAda(v.dataType)};", s"$o : ${KT}Status_Kind;"), List(
          s"$pkg.$mname ($obj, $buf, $l, $o);",
          s"if $o /= ${KT}Success then",
          s"   Fail (\"outcome \" & ${KT}Status_Kind'Image ($o) & \" \" & $path);",
          "else") ++ ind(adaLeaf(v.dataType, l, buf, path)) ++ List("end if;"))
      case v: ValueInstanceSpec if cc.valueInstanceConstantSize(cs, v).isDefined =>
        // bytes or a string that the description gives: the accessor writes it to an array of the caller
        val cargs = if (cc.valueInstanceUsesBuffer(cs, v)) s"$obj, $buf" else obj
        val st = nm("Storage")
        val l = nm("Last")
        val o = nm("Outcome")
        val sl = nm("Item")
        val leaf = blk(List(s"$st : ${KT}Bytes (1 .. ${cc.valueInstanceConstantSize(cs, v).get});", s"$l : ${KT}Length;", s"$o : ${KT}Status_Kind;", s"$sl : ${KT}Slice;"), List(
          s"$pkg.$mname ($cargs, $st, $l, $o);",
          s"if $o /= ${KT}Success then",
          s"   Fail (\"outcome \" & ${KT}Status_Kind'Image ($o) & \" \" & $path);",
          "else",
          s"   $sl := (First => 1, Last => $l);") ++ ind(adaLeaf(v.dataType, sl, st, path)) ++ List("end if;"))
        if (cc.valueInstanceHasGuard(cs, v) && v.ifExpr.isDefined)
          List(s"if $has ($cargs) then") ++ ind(leaf) ++ List("else") ++ ind(absent) ++ List("end if;")
        else if (cc.valueInstanceHasGuard(cs, v))
          List(s"if $has ($cargs) then") ++ ind(leaf) ++ List("else", s"   Fail (\"undefined \" & $path);", "end if;")
        else leaf
      case v: ValueInstanceSpec =>
        val usesBuf = cc.valueInstanceUsesBuffer(cs, v)
        val args = if (usesBuf) s"$obj, $buf" else obj
        val code = v.dataType match {
          case _: EnumType => s"$pkg.${bs}_Value ($args)"
          case _ => s"$pkg.$mname ($args)"
        }
        val dt = v.dataType match {
          case et: EnumType => CalcIntType   // the accessor returns S64
          case _: FloatType => CalcFloatType   // the accessor returns F64
          case other => other
        }
        // an instance that is a literal above the largest S64 returns U64
        val leaf =
          if (cc.valueInstanceIsU64(cs, v)) List(s"Put_U ($path, ${KT}U64 ($code));")
          else adaLeaf(dt, code, buf, path)
        // Has_X is false if the condition of the instance does not hold, but also if its expression is
        // not defined: the API does not tell the two apart, so an instance with `if` is `absent` then
        if (cc.valueInstanceHasGuard(cs, v) && v.ifExpr.isDefined)
          List(s"if $has ($args) then") ++ ind(leaf) ++ List("else") ++ ind(absent) ++ List("end if;")
        else if (cc.valueInstanceHasGuard(cs, v))
          List(s"if $has ($args) then") ++ ind(leaf) ++ List("else", s"   Fail (\"undefined \" & $path);", "end if;")
        else leaf
      case p: ParseInstanceSpec if p.cond.repeat != NoRepeat && cc.instanceNotKept(cs, p).isEmpty =>
        // Parse kept the elements, which are of a fixed size and in a slice
        adaRepeat(cs, p, obj, buf, path)
      case p: ParseInstanceSpec if p.cond.repeat != NoRepeat =>
        // a procedure checks all elements and gives the position of the first
        val pos = nm("Pos")
        val o = nm("Outcome")
        val e = nm("E")
        val i = nm("I")
        val elemPath = s"$path & \"[\" & Img ($i) & \"]\""
        val leaf = blk(List(s"$pos : $pkg.${bs}_Cursor;", s"$o : ${KT}Status_Kind;", s"$e : ${storedAda(p.dataType)};", s"$i : ${KT}Length := 0;"), List(
          s"$pkg.$mname ($obj, $buf, $pos, $o);",
          s"if $o /= ${KT}Success then",
          s"   Fail (\"outcome \" & ${KT}Status_Kind'Image ($o) & \" \" & $path);",
          "else",
          s"   Put_U ($path & \".size\", ${KT}U64 ($pkg.Remaining ($pos)));",
          s"   while $pkg.Has_Element ($pos) and then not Failed loop") ++ ind(List(
            s"$pkg.Next ($obj, $buf, $pos, $e);") ++ adaLeaf(p.dataType, e, buf, elemPath) ++ List(s"$i := $i + 1;"), 2) ++ List(
          "   end loop;",
          "end if;"))
        if (p.cond.ifExpr.isDefined) List(s"if $has ($obj) then") ++ ind(leaf) ++ List("else") ++ ind(absent) ++ List("end if;")
        else leaf
      case p: ParseInstanceSpec if cc.instanceNotKept(cs, p).isEmpty =>
        // Parse kept it, and the accessor is a function
        p.dataType match {
          case et: EnumType => adaLeaf(et, s"$pkg.${bs}_Value ($obj)", buf, path)
          case dt => adaLeaf(dt, s"$pkg.$mname ($obj)", buf, path)
        }
      case p: ParseInstanceSpec =>
        val l = nm("L")
        val o = nm("Outcome")
        // an instance with the `io` of a field of the root takes the window that Parse of the root kept
        val winArg = cc.instanceWindow(cs, p).filterNot(_.own).map { w =>
          windows += w.accessor
          s"Window_${w.accessor}, "
        }.getOrElse("")
        // an instance that closes a cycle of types is parsed by an operation of the package Deferred
        val callee = cc.lateNames(cs, p) match {
          case Some(n) =>
            if (n.isLibraryUnit) withs += n.pkg
            s"${n.pkg}.${n.accessor}"
          case None => s"$pkg.$mname"
        }
        val leaf = blk(List(s"$l : ${storedAda(p.dataType)};", s"$o : ${KT}Status_Kind;"), List(
          s"$callee ($obj, $buf, $winArg$l, $o);",
          s"if $o /= ${KT}Success then",
          s"   Fail (\"outcome \" & ${KT}Status_Kind'Image ($o) & \" \" & $path);",
          "else") ++ ind(adaLeaf(p.dataType, l, buf, path)) ++ List("end if;"))
        if (p.cond.ifExpr.isDefined) List(s"if $has ($obj) then") ++ ind(leaf) ++ List("else") ++ ind(absent) ++ List("end if;")
        else leaf
    }
  }

  private def adaRepeat(cs: ClassSpec, a: AttrLikeSpec, obj: String, buf: String, path: String): List[String] = {
    val pkg = pkgOf(cs)
    val bs = cc.memberBase(a.id)
    val mname = cc.memberName(cs, a.id)
    if (AdaTranslator.hasProcess(a.dataType)) {
      // the cursor delivers the bytes as they are in the input; the procedure of the field undoes the processing
      val pos = nm("Pos")
      val e = nm("E")
      val ii = nm("I")
      val elemPathP = s"$path & \"[\" & Img ($ii) & \"]\""
      val inner = adaProcessed(cs, a, a.dataType, obj, buf, elemPathP, Some(e))
      return List(s"Put_U ($path & \".size\", ${KT}U64 ($pkg.${bs}_Count ($obj)));") ++
        blk(List(s"$pos : $pkg.${bs}_Cursor := $pkg.${bs}_First ($obj);", s"$ii : ${KT}Length := 0;", s"$e : ${KT}Slice;"), List(
          s"if not $pkg.Belongs_To ($pos, $buf) then",
          s"   Fail (\"cursor \" & $path);",
          "else",
          s"   while $pkg.Has_Element ($pos) and then not Failed loop") ++ ind(List(
            s"$pkg.Next ($obj, $buf, $pos, $e);") ++ inner ++ List(s"$ii := $ii + 1;"), 2) ++ List(
          "   end loop;",
          "end if;"))
    }
    val i = nm("I")
    val fixed = AdaTranslator.fixedElement(a.dataType).isDefined
    val ix = if (fixed) s"($i - 1)" else i
    val elemPath = s"$path & \"[\" & Img ($ix) & \"]\""
    val head = List(s"Put_U ($path & \".size\", ${KT}U64 ($pkg.${bs}_Count ($obj)));")
    val dt = a.dataType
    val loop: List[String] = AdaTranslator.fixedElement(dt) match {
      case Some(_) =>
        val code = dt match {
          case FloatMultiType(_, _) => s"$pkg.${bs}_Bits ($obj, $buf, $ix)"
          case _ => s"$pkg.$mname ($obj, $buf, $ix)"
        }
        val leafDt = dt match { case et: EnumType => et.basedOn; case other => other }
        List(s"for $i in 1 .. $pkg.${bs}_Count ($obj) loop") ++ ind(
          List("exit when Failed;") ++ adaLeaf(leafDt, code, buf, elemPath)) ++ List("end loop;")
      case None =>
        val pos = nm("Pos")
        val e = nm("E")
        val elT = dt match { case _: SwitchType => s"$pkg.${bs}_Element"; case _ => storedAda(dt) }
        val leaf = dt match {
          case st: SwitchType => adaSwitchElement(st, pkg, bs, e, buf, elemPath)
          case _ => adaLeaf(dt, e, buf, elemPath)
        }
        // a repeated field that is parsed late has its cursor and the operations on it in the package Deferred
        val ln = cc.lateNames(cs, a)
        ln.foreach(n => if (n.isLibraryUnit) withs += n.pkg)
        val cur = ln.map(n => s"${n.pkg}.${n.cursor}").getOrElse(s"$pkg.${bs}_Cursor")
        val first = ln.map(n => s"${n.pkg}.${n.first}").getOrElse(s"$pkg.${bs}_First")
        val belongsTo = ln.map(n => s"${n.pkg}.${n.belongsTo}").getOrElse(s"$pkg.Belongs_To")
        val hasElement = ln.map(n => s"${n.pkg}.${n.hasElement}").getOrElse(s"$pkg.Has_Element")
        val next = ln.map(n => s"${n.pkg}.${n.next}").getOrElse(s"$pkg.Next")
        blk(List(s"$pos : $cur := $first ($obj);", s"$i : ${KT}Length := 0;", s"$e : $elT;"), List(
          s"if not $belongsTo ($pos, $buf) then",
          s"   Fail (\"cursor \" & $path);",
          "else",
          s"   while $hasElement ($pos) and then not Failed loop") ++ ind(List(
            s"$next ($obj, $buf, $pos, $e);") ++ leaf ++ List(s"$i := $i + 1;"), 2) ++ List(
          "   end loop;",
          s"   if not Failed and then $i /= $pkg.${bs}_Count ($obj) then",
          s"      Fail (\"count \" & $path);",
          "   end if;",
          "end if;"))
    }
    head ++ loop
  }

  /** An element of a repetition whose type depends on a value: the case it is, and what it holds */
  private def adaSwitchElement(st: SwitchType, pkg: String, bs: String, e: String, buf: String, path: String): List[String] = {
    val vs = try cc.switchVariants(st) catch { case u: AdaUnsupported => skip(u.getMessage) }
    val arms = vs.flatMap { case (dt, n) =>
      List(s"when $pkg.${bs}_Is_$n =>", s"   Put_Line ($path & \".case\", \"$n\");") ++ ind(adaLeaf(dt, s"$pkg.${bs}_As_$n ($e)", buf, path))
    }
    val cases = List(s"case $pkg.${bs}_Case ($e) is") ++ ind(arms ++ List(s"when $pkg.${bs}_Is_None =>", "   Put_Absent (" + path + ");")) ++ List("end case;")
    if (vs.exists(_._1.isInstanceOf[UserType])) List(s"if not $pkg.Valid ($e) then", s"   Fail (\"invalid \" & $path);", "else") ++ ind(cases) ++ List("end if;")
    else cases
  }

  private def adaSwitch(cs: ClassSpec, a: AttrSpec, st: SwitchType, obj: String, buf: String, path: String): List[String] = {
    val pkg = pkgOf(cs)
    val bs = cc.memberBase(a.id)
    val mname = cc.memberName(cs, a.id)
    if (st.cases.values.forall(isIntCase)) {
      val ada = try cc.switchIntType(st) catch { case u: AdaUnsupported => skip(u.getMessage) }
      val signed = ada.startsWith("S")
      val leaf = if (signed) List(s"Put_S ($path, ${KT}S64 ($pkg.$mname ($obj)));") else List(s"Put_U ($path, ${KT}U64 ($pkg.$mname ($obj)));")
      if (a.cond.ifExpr.isEmpty && !st.hasElseCase && !cc.completeBool(st))
        List(s"if $pkg.${cc.presenceName(cs, a.id)} ($obj) then") ++ ind(leaf) ++ List("else", s"   Put_Absent ($path);", "end if;")
      else leaf
    } else {
      val vs = try cc.switchVariants(st) catch { case u: AdaUnsupported => skip(u.getMessage) }
      val arms = vs.flatMap { case (dt, n) =>
        val code = s"$pkg.${bs}_As_$n ($obj)"
        List(s"when $pkg.${bs}_Is_$n =>", s"   Put_Line ($path & \".case\", \"$n\");") ++ ind(adaLeaf(dt, code, buf, path))
      }
      List(s"case $pkg.${bs}_Case ($obj) is") ++ ind(arms ++ List(s"when $pkg.${bs}_Is_None =>", "   Put_Absent (" + path + ");")) ++ List("end case;")
    }
  }

  private def adaProcessed(cs: ClassSpec, a: AttrLikeSpec, dt: DataType, obj: String, buf: String, path: String, rawArg: Option[String] = None): List[String] = {
    val rawA = rawArg.map(r => s"$r, ").getOrElse("")
    val pkg = pkgOf(cs)
    val mname = cc.memberName(cs, a.id)
    // the result of zlib is larger than the input, and a custom process may do what it likes
    val zlib = dt match {
      case b: BytesType => b.process.exists(p => p == ProcessZlib || p.isInstanceOf[ProcessCustom])
      case ut: UserTypeFromBytes => ut.process.exists(p => p == ProcessZlib || p.isInstanceOf[ProcessCustom])
      case _ => false
    }
    val work = nm("Work")
    val o = nm("Outcome")
    val size = if (zlib) s"$buf'Length * 256 + 4096" else s"$buf'Length + 1"
    val decls = List(s"$work : Buffer_Access := new ${KT}Bytes (1 .. $size);", s"$o : ${KT}Status_Kind;")
    val fail = List(s"Fail (\"outcome \" & ${KT}Status_Kind'Image ($o) & \" \" & $path);")
    dt match {
      case _: BytesType =>
        val last = nm("Last")
        val sl = nm("Item")
        blk(decls ++ List(s"$last : ${KT}Length;"), List(
          s"$pkg.$mname ($obj, $buf, ${rawA}$work.all, $last, $o);",
          s"if $o /= ${KT}Success then") ++ ind(fail) ++ List(
          "else",
          s"   Put_Hex ($path, $work.all, (First => $work.all'First, Last => $last));",
          "end if;",
          s"Free ($work);"))
      case ut: UserTypeFromBytes =>
        val l = nm("L")
        val cs2 = ut.classSpec.get
        // a field that is parsed late has its operation in the package Deferred
        val callee = cc.lateNames(cs, a) match {
          case Some(n) =>
            if (n.isLibraryUnit) withs += n.pkg
            s"${n.pkg}.${n.accessor}"
          case None => s"$pkg.$mname"
        }
        blk(decls ++ List(s"$l : ${pkgOf(cs2)}.T;"), List(
          s"$callee ($obj, $buf, ${rawA}$work.all, $l, $o);",
          s"if $o /= ${KT}Success then") ++ ind(fail) ++ List("else") ++
          ind(adaLeaf(ut, l, s"$work.all", path)) ++ List("end if;", s"Free ($work);"))
      case other => skip(s"process on $other")
    }
  }

  private def adaProc(cs: ClassSpec): List[String] = {
    val p = procOf(cs)
    val pkg = pkgOf(cs)
    withs += cc.base(cs.name.head)
    val belongs = if (cc.hasBelongs(cs)) List(
      s"if not $pkg.Belongs_To (This, Buffer) then",
      "   Fail (\"belongs \" & Path);",
      "   return;",
      "end if;") else Nil
    val ms = members(cs)
    val body = ms.flatMap { m =>
      val lines = adaMember(cs, m, "This", "Buffer", s"Path & \".${idStr(m.id)}\"")
      if (writeMode && notWrittenNames.contains(idStr(m.id))) List("if not Seq_Only then") ++ ind(lines) ++ List("end if;") else lines
    }
    val unused = if (ms.isEmpty) List("pragma Unreferenced (Buffer, This, Path);") else Nil
    List(s"procedure Dump_$p (Buffer : ${KT}Bytes; This : $pkg.T; Path : String) is") ++ ind(unused) ++
      List("begin") ++ ind(if (ms.isEmpty) List("null;") else belongs ++ body) ++ List(s"end Dump_$p;", "")
  }

  // ---------------------------------------------------------------- Python

  private def pyLeaf(dt: DataType, enc: String, v: String, path: String): List[String] = dt match {
    case _: BooleanType | _: IntType | _: EnumType => List(s"put_int($path, $v)")
    case FloatMultiType(w, _) => List(s"put_float($path, $v, '${if (w.width == 4) "f" else "d"}')")
    case CalcFloatType => List(s"put_float($path, $v, 'd')")
    case _: BytesType => List(s"put_bytes($path, $v)")
    case _: StrType => List(s"put_str($path, $v, ${pyLit(enc)})")
    case ut: UserType if ut.classSpec.get.meta.isOpaque => skip(s"the opaque type ${ut.classSpec.get.nameAsStr}, whose members are not known")
    case ut: UserType =>
      val p = procOf(ut.classSpec.get)
      List(s"if $v is None:", s"   put_absent($path)", "else:", s"   dump_$p($v, $path)")
    case other => skip(s"value of type $other")
  }

  private def pyMember(cs: ClassSpec, m: MemberSpec, obj: String, path: String): List[String] = {
    val attr = pyAttr(m.id)
    val v = nm("v")
    m match {
      case a: AttrSpec if a.cond.repeat != NoRepeat =>
        val dt = a.dataType
        val e = nm("e")
        val i = nm("i")
        val enc = encodingOf(cs, m, dt)
        val elemBody = dt match {
          case st: SwitchType =>
            val ep = s"$path + '[' + str($i) + ']'"
            val arms = cc.switchVariants(st).map { case (vt, n) =>
              val test = vt match {
                case ut: UserType => s"type($e).__qualname__ == '${pyClassName(ut.classSpec.get)}'"
                case _: BytesType => s"isinstance($e, bytes)"
                case _ => s"isinstance($e, str)"
              }
              (test, List(s"put_line($ep + '.case', '$n')") ++ pyLeaf(vt, encodingOf(cs, m, vt), e, ep))
            }
            arms.zipWithIndex.flatMap { case ((t, body), k) => List(s"${if (k == 0) "if" else "elif"} $t:") ++ ind(body) } ++
              List("else:", s"   raise AssertionError('unexpected case ' + type($e).__qualname__)")
          case _ => pyLeaf(dt, enc, e, s"$path + '[' + str($i) + ']'")
        }
        val loop = List(s"put_int($path + '.size', len($v))", s"for $i, $e in enumerate($v):") ++ ind(elemBody)
        // a field with `if` is not set at all if the condition does not hold
        if (a.cond.ifExpr.isDefined) List(s"$v = getattr($obj, '$attr', None)", s"if $v is None:", s"   put_absent($path)", "else:") ++ ind(loop)
        else List(s"$v = $obj.$attr") ++ loop
      case a: AttrSpec if a.dataType.isInstanceOf[SwitchType] =>
        val st = a.dataType.asInstanceOf[SwitchType]
        if (st.cases.values.forall(isIntCase))
          List(s"$v = getattr($obj, '$attr', None)", s"put_int($path, $v)")
        else {
          val vs = cc.switchVariants(st)
          val arms = vs.map { case (dt, n) =>
            val test = dt match {
              case ut: UserType => s"type($v).__qualname__ == '${pyClassName(ut.classSpec.get)}'"
              case _: BytesType => s"isinstance($v, bytes)"
              case _ => s"isinstance($v, str)"
            }
            (test, List(s"put_line($path + '.case', '$n')") ++ pyLeaf(dt, encodingOf(cs, m, dt), v, path))
          }
          List(s"$v = getattr($obj, '$attr', None)", s"if $v is None:", s"   put_absent($path)") ++
            arms.flatMap { case (t, body) => List(s"elif $t:") ++ ind(body) } ++
            List("else:", s"   raise AssertionError('unexpected case ' + type($v).__qualname__)")
        }
      case a: AttrSpec =>
        // a field with `if` is not set at all if the condition does not hold
        val get = if (a.cond.ifExpr.isDefined) s"getattr($obj, '$attr', None)" else s"$obj.$attr"
        List(s"$v = $get") ++ pyLeaf(a.dataType, encodingOf(cs, m, a.dataType), v, path)
      case p: ParamDefSpec =>
        List(s"$v = $obj.$attr") ++ pyLeaf(p.dataType, "UTF-8", v, path)
      case vi: ValueInstanceSpec =>
        // an instance of float type is an F64 in Ada, whatever width the type of the expression has in the compiler
        val vdt = vi.dataType match { case _: FloatType => CalcFloatType; case other => other }
        List(s"$v = $obj.$attr") ++ pyLeaf(vdt, encodingOf(cs, m, vi.dataType), v, path)
      case pi: ParseInstanceSpec if pi.cond.repeat != NoRepeat =>
        val e = nm("e")
        val i = nm("i")
        List(s"$v = $obj.$attr", s"if $v is None:", s"   put_absent($path)", "else:") ++ ind(
          List(s"put_int($path + '.size', len($v))", s"for $i, $e in enumerate($v):") ++
            ind(pyLeaf(pi.dataType, encodingOf(cs, m, pi.dataType), e, s"$path + '[' + str($i) + ']'")))
      case pi: ParseInstanceSpec =>
        List(s"$v = $obj.$attr") ++ pyLeaf(pi.dataType, encodingOf(cs, m, pi.dataType), v, path)
    }
  }

  private def pyProc(cs: ClassSpec): List[String] = {
    val p = procOf(cs)
    val ms = members(cs)
    val body = ms.flatMap { m =>
      val lines = pyMember(cs, m, "o", s"p + '.${idStr(m.id)}'")
      if (writeMode && notWrittenNames.contains(idStr(m.id))) List("if not SEQ_ONLY:") ++ ind(lines) else lines
    }
    List(s"def dump_$p(o, p):") ++ ind(if (body.isEmpty) List("pass") else body) ++ List("")
  }

  // ------------------------------------------------------------------ main

  /**
    * The mode of the Ada program that writes: parse the file, write the value with `Write` of the top-level type into
    * an array of 2 x the size + 16 bytes (as the round trip of the suite does, so that an output that is too long is
    * seen), and print `NOPARSE <status>`, `WRITEFAIL <status>` or `WRITTEN <hex of the bytes written>`.
    */
  private def writeBlock(parseArgs: String, topPkg: String): List[String] = {
    val (writeChild, writeDepth) = cc.writeOfTop(top)
    writeChild.foreach(c => withs += c)
    val writeName = writeChild.map(_ + ".Write").getOrElse(topPkg + ".Write")
    val depthArg = if (writeDepth) ", " + topPkg + ".Max_Depth" else ""
    val args = if (cc.hasBelongs(top)) "R, Buffer.all" else "R"
    List(
      "declare",
      "   S : Kaitai.Streams.Stream := Kaitai.Streams.Open (Buffer.all);",
      s"   R : $topPkg.T;",
      "begin",
      s"   $topPkg.Parse (R, Buffer.all, S$parseArgs);",
      s"   if not $topPkg.Valid (R) then",
      "      Ada.Text_IO.Put_Line (\"NOPARSE \" & Kaitai.Types.Status_Kind'Image (Kaitai.Streams.Status (S)));",
      "   else",
      "      declare",
      "         Capacity : constant Kaitai.Types.Length := 2 * Size + 16;",
      "         Target   : Buffer_Access := new Kaitai.Types.Bytes (1 .. Capacity);",
      "         W        : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target.all);",
      "      begin",
      s"         $writeName ($args, Target.all, W$depthArg);",
      "         if not Kaitai.Writers.OK (W) then",
      "            Ada.Text_IO.Put_Line (\"WRITEFAIL \" & Kaitai.Types.Status_Kind'Image (Kaitai.Writers.Status (W)));",
      "         else",
      "            Ada.Text_IO.Put (\"WRITTEN \");",
      "            for I in 1 .. Kaitai.Types.Size (Kaitai.Writers.Written (W)) loop",
      "               Ada.Text_IO.Put (Digits_Hex (Digits_Hex'First + Natural (Target (I) / 16)));",
      "               Ada.Text_IO.Put (Digits_Hex (Digits_Hex'First + Natural (Target (I) mod 16)));",
      "            end loop;",
      "            Ada.Text_IO.New_Line;",
      "         end if;",
      "         Free (Target);",
      "      end;",
      "   end if;",
      "end;"
    ).map(l => "               " + l)
  }

  /**
    * The procedures `Build_N` of the types that have a builder, which put a value again through the builder of its type
    * from its accessors, and the mode of the Ada program that uses them: parse the file, build the value into a target,
    * and print `NOPARSE <status>`, `NOBUILDER`, `BUILDFAIL <why>` or `BUILT <hex of the bytes written>`.
    */
  private val buildIds = mutable.LinkedHashMap[String, Int]()

  private def buildProcs(): List[String] = {
    val out = ListBuffer[List[String]]()
    def visit(cs: ClassSpec): Unit = if (!buildIds.contains(cs.nameAsStr) && cc.hasBuilder(cs)) {
      buildIds(cs.nameAsStr) = buildIds.size + 1
      val pkg = pkgOf(cs)
      val steps = cc.rebuildSteps(cs, pkg)
      steps.foreach { case Right(r) => visit(r.cls); case _ => }
      val n = buildIds(cs.nameAsStr)
      out += List(s"procedure Build_$n (Buffer : ${KT}Bytes; This : $pkg.T; B : in out $pkg.Builder.T; Target : in out ${KT}Bytes; W : in out Kaitai.Writers.Writer) is",
        "begin") ++ steps.flatMap {
          case Left(st) => List("   " + st)
          case Right(r) =>
            val c = r.cls
            val cp = pkgOf(c)
            val wn = r.writer
            val one = List("declare", s"   Child : $cp.Builder.T;") ++ (if (wn == "W") Nil else List(s"   $wn : Kaitai.Writers.Writer;")) ++
              List("begin", "   " + r.begin, s"   Build_${buildIds.getOrElse(c.nameAsStr, 0)} (Buffer, ${r.value}, Child, Target, $wn);", "   " + r.end, "end;")
            val inner = r.loop match {
              case None => one
              case Some(l) =>
                List("declare", s"   Pos : ${l.pkg}.${l.bs}_Cursor := ${l.pkg}.${l.bs}_First (This);", s"   E : $cp.T;", "begin",
                  s"   while ${l.pkg}.Has_Element (Pos) loop", s"      ${l.pkg}.Next (This, Buffer, Pos, E);") ++ one.map("      " + _) ++
                  List("   end loop;") ++ l.finish.map("   " + _).toList ++ List("end;")
            }
            val guard = r.guard
            (if (guard.isEmpty) inner else List(s"if $guard then") ++ inner.map("   " + _) ++ List("end if;")).map("   " + _)
        } ++ (if (steps.isEmpty) List("   null;") else Nil) ++ List(s"end Build_$n;", "")
    }
    visit(top)
    out.toList.flatten
  }

  private def buildBlock(parseArgs: String, topPkg: String): List[String] = {
    val has = cc.hasBuilder(top)
    val head = List(
      "declare",
      "   S : Kaitai.Streams.Stream := Kaitai.Streams.Open (Buffer.all);",
      s"   R : $topPkg.T;",
      "begin",
      s"   $topPkg.Parse (R, Buffer.all, S$parseArgs);",
      s"   if not $topPkg.Valid (R) then",
      "      Ada.Text_IO.Put_Line (\"NOPARSE \" & Kaitai.Types.Status_Kind'Image (Kaitai.Streams.Status (S)));")
    val tail =
      if (!has) List("   else", "      Ada.Text_IO.Put_Line (\"NOBUILDER\");", "   end if;", "end;")
      else List(
        "   else",
        "      declare",
        "         Capacity : constant Kaitai.Types.Length := 2 * Size + 16;",
        "         Target   : Buffer_Access := new Kaitai.Types.Bytes (1 .. Capacity);",
        "         W        : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target.all);",
        s"         B        : $topPkg.Builder.T;",
        "      begin",
        s"         $topPkg.Builder.Start (B, W${cc.rebuildStart(top, topPkg, "R")});",
        s"         Build_${buildIds(top.nameAsStr)} (Buffer.all, R, B, Target.all, W);",
        s"         if $topPkg.Builder.Next_Step (B) /= $topPkg.Builder.Step_Done then",
        "            Ada.Text_IO.Put_Line (\"BUILDFAIL not complete\");",
        "         elsif not Kaitai.Writers.OK (W) then",
        "            Ada.Text_IO.Put_Line (\"BUILDFAIL \" & Kaitai.Types.Status_Kind'Image (Kaitai.Writers.Status (W)));",
        "         else",
        "            Ada.Text_IO.Put (\"BUILT \");",
        "            for I in 1 .. Kaitai.Types.Size (Kaitai.Writers.Written (W)) loop",
        "               Ada.Text_IO.Put (Digits_Hex (Digits_Hex'First + Natural (Target (I) / 16)));",
        "               Ada.Text_IO.Put (Digits_Hex (Digits_Hex'First + Natural (Target (I) mod 16)));",
        "            end loop;",
        "            Ada.Text_IO.New_Line;",
        "         end if;",
        "         Free (Target);",
        "      end;",
        "   end if;",
        "end;")
    (head ++ tail).map(l => "               " + l)
  }

  /**
    * The mode of the Ada program that sets: parse the file and, for every field of the top-level type that has a setter
    * (the first 8), for the values the old one, 0, 1, the old one plus 1 and minus 1, the greatest and numbers of labels
    * of the enumeration: copy the value, set the field, run `Check`; where it holds, dump the value (the dump of what was
    * set) and write it. Every combination is a section `@@ FILE#N` with the lines `FIELD`, `VALUE`, `RESULT`
    * (`NOCHECK`, `WRITEFAIL <status>` or `WRITTEN <hex>`) and, between `DUMPBEGIN` and `DUMPEND`, the dump.
    */
  private def setBlock(parseArgs: String, topPkg: String, topId: Any): List[String] = {
    val (writeChild, writeDepth) = cc.writeOfTop(top)
    writeChild.foreach(c => withs += c)
    val writeName = writeChild.map(_ + ".Write").getOrElse(topPkg + ".Write")
    val depthArg = if (writeDepth) ", " + topPkg + ".Max_Depth" else ""
    val buf = if (cc.hasBelongs(top)) ", Buffer.all" else ""
    // the fields that are set: the first 8 of the top-level type, and those of the values nested in it, through the
    // setter of each level (the value is taken with its accessor, changed, and put back), to depth 3, at most 4 fields
    // of each type and 16 in all
    type Step = (ClassSpec, cc.SetterInfo)
    def nestedPaths(cs: ClassSpec, prefix: List[Step], depth: Int): List[List[Step]] =
      cc.setterInfos(cs).flatMap { i =>
        i.child match {
          case Some(c) => if (depth < 3) nestedPaths(c, prefix :+ ((cs, i)), depth + 1) else Nil
          case None => Nil
        }
      } ++ (if (prefix.isEmpty) Nil else cc.setterInfos(cs).filter(_.child.isEmpty).take(4).map(i => prefix :+ ((cs, i))))
    val direct: List[List[Step]] = cc.setterInfos(top).filter(_.child.isEmpty).take(8).map(i => List((top, i)))
    val paths: List[List[Step]] = direct ++ nestedPaths(top, Nil, 1).take(16)
    def bufArg(c: ClassSpec): String = if (cc.hasBelongs(c)) ", Buffer.all" else ""
    // the Ada expression of the value that the steps reach, starting from the variable `from`
    def reach(from: String, steps: List[Step]): String =
      steps.foldLeft(from) { case (acc, (c, i)) => s"${pkgOf(c)}.${i.accessor} ($acc${i.child.map(bufArg).getOrElse("")})" }
    def hasGuards(steps: List[Step]): List[String] =
      steps.zipWithIndex.flatMap { case ((c, i), n) => i.hasName.map(h => s"${pkgOf(c)}.$h (${reach("R", steps.take(n))})") }
    val procs = paths.zipWithIndex.flatMap { case (path, k) =>
      val i = path.last._2
      val leafPkg = pkgOf(path.last._1)
      val it = i.itemType
      val nest = path.dropRight(1)
      // the value, changed by the setter of its type, is put back by the setter of the type that holds it, from the inside out
      val vars = nest.indices.map(n => s"Held_${n + 1}").toList
      val varDecls = nest.zipWithIndex.map { case ((c, si), n) =>
        val child = si.child.get
        val from = if (n == 0) "R2" else vars(n - 1)
        s"${vars(n)} : ${pkgOf(child)}.T := ${pkgOf(c)}.${si.accessor} ($from${bufArg(child)});"
      }
      val holder = if (nest.isEmpty) "R2" else vars.last
      val setCalls = List(s"$leafPkg.${i.proc} ($holder${bufArg(path.last._1)}, V);") ++
        nest.zipWithIndex.reverse.map { case ((c, si), n) =>
          val outer = if (n == 0) "R2" else vars(n - 1)
          s"${pkgOf(c)}.${si.proc} ($outer${bufArg(c)}, ${vars(n)});"
        }
      val setStmts = if (nest.isEmpty) setCalls else List("declare") ++ varDecls.map("   " + _) ++ List("begin") ++ setCalls.map("   " + _) ++ List("end;")
      val fieldName = path.map(st => idStr(st._2.id)).mkString(".")
      // the instances of the values on the way down read what is set: their lines of the dump are not those of the input
      val derived = path.indices.drop(1).flatMap { k =>
        val pre = path.take(k).map(st => idStr(st._2.id)).mkString(".")
        path(k)._1.instances.keys.toList.map(id => s"$pre.${idStr(id)}")
      }.mkString(",")
      val isBool = it == "Boolean"
      val shown = if (isBool) "(if V then \"1\" else \"0\")" else s"Im ($it'Image (V))"
      val kind = if (isBool) "bool" else if (i.compareWithPython) "int" else "other"
      List(
        s"procedure Do_$k (V : $it) is",
        s"   R2 : $topPkg.T := R;",
        "begin",
        "   Count := Count + 1;",
        "   Ada.Text_IO.Put_Line (\"@@ \" & File & \"#\" & Img (Kaitai.Types.Length (Count)));",
        s"   Ada.Text_IO.Put_Line (\"FIELD $fieldName $kind $derived\");",
        s"   Ada.Text_IO.Put_Line (\"VALUE \" & $shown);") ++ setStmts.map("   " + _) ++ List(
        s"   if not $topPkg.Check (R2) then",
        "      Ada.Text_IO.Put_Line (\"RESULT NOCHECK\");",
        "   else",
        "      Output := U.Null_Unbounded_String;",
        "      Failed := False;",
        "      Why := U.Null_Unbounded_String;") ++
        windows.toList.map(w => s"      Window_$w := $topPkg.$w (R2);") ++ List(
        s"      Dump_$topId (Buffer.all, R2, \"r\");",
        "      Ada.Text_IO.Put_Line (\"DUMPBEGIN\");",
        "      if Failed then",
        "         Ada.Text_IO.Put_Line (\"FAILED \" & U.To_String (Why));",
        "      else",
        "         Ada.Text_IO.Put (U.To_String (Output));",
        "      end if;",
        "      Ada.Text_IO.Put_Line (\"DUMPEND\");",
        "      declare",
        "         Capacity : constant Kaitai.Types.Length := 2 * Size + 16;",
        "         Target   : Buffer_Access := new Kaitai.Types.Bytes (1 .. Capacity);",
        "         W        : Kaitai.Writers.Writer := Kaitai.Writers.Open (Target.all);",
        "      begin",
        s"         $writeName (R2$buf, Target.all, W$depthArg);",
        "         if not Kaitai.Writers.OK (W) then",
        "            Ada.Text_IO.Put_Line (\"RESULT WRITEFAIL \" & Kaitai.Types.Status_Kind'Image (Kaitai.Writers.Status (W)));",
        "         else",
        "            Ada.Text_IO.Put (\"RESULT WRITTEN \");",
        "            for I in 1 .. Kaitai.Types.Size (Kaitai.Writers.Written (W)) loop",
        "               Ada.Text_IO.Put (Digits_Hex (Digits_Hex'First + Natural (Target (I) / 16)));",
        "               Ada.Text_IO.Put (Digits_Hex (Digits_Hex'First + Natural (Target (I) mod 16)));",
        "            end loop;",
        "            Ada.Text_IO.New_Line;",
        "         end if;",
        "         Free (Target);",
        "      end;",
        "   end if;",
        s"end Do_$k;",
        "")
    }
    def lit(i: cc.SetterInfo, n: BigInt): String = s"${i.itemType} ($n)"
    val calls = paths.zipWithIndex.flatMap { case (path, k) =>
      val i = path.last._2
      val it = i.itemType
      val isBool = it == "Boolean"
      val old = s"${pkgOf(path.last._1)}.${i.accessor} (${reach("R", path.dropRight(1))})"
      val body: List[String] =
        if (isBool) List(s"Old : constant Boolean := $old;", "begin", s"Do_$k (Old);", s"Do_$k (not Old);")
        else {
          val fixed = (List(BigInt(0), BigInt(1), i.hi) ++ i.enumNumbers.take(4)).distinct.filter(n => n >= i.lo && n <= i.hi)
          List(s"Old : constant $it := $old;", "begin", s"Do_$k (Old);") ++
            fixed.map(n => s"Do_$k (${lit(i, n)});") ++
            List(s"if Old < ${lit(i, i.hi)} then Do_$k (Old + 1); end if;", s"if Old > ${lit(i, i.lo)} then Do_$k (Old - 1); end if;")
        }
      val gs = hasGuards(path)
      val guard = if (gs.isEmpty) Nil else List(s"if ${gs.mkString(" and then ")} then")
      guard ++ List("declare") ++ body.map("   " + _) ++ List("end;") ++ (if (guard.isEmpty) Nil else List("end if;"))
    }
    val all = List(
      "declare",
      "   S : Kaitai.Streams.Stream := Kaitai.Streams.Open (Buffer.all);",
      s"   R : $topPkg.T;",
      "   Count : Natural := 0;",
      "   function Im (S : String) return String is (if S (S'First) = ' ' then S (S'First + 1 .. S'Last) else S);",
      "") ++ procs.map(l => if (l.isEmpty) l else "   " + l) ++ List(
      "begin",
      s"   $topPkg.Parse (R, Buffer.all, S$parseArgs);",
      s"   if not $topPkg.Valid (R) then",
      "      Ada.Text_IO.Put_Line (\"NOPARSE \" & Kaitai.Types.Status_Kind'Image (Kaitai.Streams.Status (S)));",
      "   else",
      "      Ada.Text_IO.Put_Line (\"PARSED\");") ++ calls.map("      " + _) ++ List(
      "   end if;",
      "end;"
    )
    all.map(l => if (l.isEmpty) l else "               " + l)
  }

  /** All identifiers that an expression names (members, attributes of other types, calls, enumerations) */
  private def namesIn(e: Ast.expr): Set[String] = e match {
    case Ast.expr.Name(Ast.identifier(n)) => Set(n)
    case Ast.expr.Attribute(v, Ast.identifier(n)) => namesIn(v) + n
    case Ast.expr.BoolOp(_, vs) => vs.flatMap(namesIn).toSet
    case Ast.expr.BinOp(l, _, r) => namesIn(l) ++ namesIn(r)
    case Ast.expr.UnaryOp(_, o) => namesIn(o)
    case Ast.expr.IfExp(c, t, f) => namesIn(c) ++ namesIn(t) ++ namesIn(f)
    case Ast.expr.Compare(l, _, r) => namesIn(l) ++ namesIn(r)
    case Ast.expr.Call(f, as) => namesIn(f) ++ as.flatMap(namesIn)
    case Ast.expr.EnumById(_, i, _) => namesIn(i)
    case Ast.expr.InterpolatedStr(vs) => vs.flatMap(namesIn).toSet
    case Ast.expr.Subscript(v, i) => namesIn(v) ++ namesIn(i)
    case Ast.expr.List(vs) => vs.flatMap(namesIn).toSet
    case Ast.expr.CastToType(v, _) => namesIn(v)
    case _ => Set()
  }

  /**
    * The names of the members whose values the dump shows but `Write` does not give back: the parse instances that it
    * does not write (`instanceNotWritten`) and the value instances that name them or another such member, directly or
    * through other value instances (over-approximated by name over all the types of the description). The programs
    * have a mode `--seq` in which they do not dump these members at all (and so cannot fail at them), for the
    * comparison of what `Write` gave back with what was parsed.
    */
  private lazy val notWrittenNames: List[String] = {
    val allBuf = ListBuffer[ClassSpec]()
    provider.allClasses.forEachRec(c => allBuf += c)
    val all = allBuf.toList
    val tainted = mutable.LinkedHashSet[String]()
    all.foreach(c => c.instances.values.foreach { case p: ParseInstanceSpec if cc.instanceNotWritten(c, p).isDefined => tainted += idStr(p.id); case _ => })
    var changed = true
    while (changed) {
      changed = false
      all.foreach(_.instances.values.foreach {
        case v: ValueInstanceSpec =>
          val n = idStr(v.id)
          if (!tainted.contains(n) && (namesIn(v.value) ++ v.ifExpr.toList.flatMap(namesIn)).exists(tainted.contains)) {
            tainted += n
            changed = true
          }
        case _ =>
      })
    }
    tainted.toList
  }

  def run(): Unit = {
    if (top.params.nonEmpty) skip("the top-level type has parameters")
    val topId = procOf(top)
    withs += cc.base(top.name.head)
    val adaProcs = ListBuffer[(Int, List[String])]()
    val pyProcs = ListBuffer[List[String]]()
    while (queue.nonEmpty) {
      val cs = queue.dequeue()
      adaProcs += ((procOf(cs), adaProc(cs)))
      pyProcs += pyProc(cs)
    }
    val topPkg = pkgOf(top)
    val recursiveTop = cc.hasDepth(top)
    val parseArgs = if (recursiveTop) s", $topPkg.Max_Depth" else ""

    val sb = new StringBuilder
    def p(s: String): Unit = sb.append(s).append("\n")
    p("--  Generated by AdaDiff (compiler/tests-overlay); the dump of scripts/diff-python.sh")
    p("with Ada.Command_Line;")
    p("with Ada.Exceptions;")
    p("with Ada.Strings.Unbounded;")
    p("with Ada.Text_IO;")
    p("with Ada.Unchecked_Conversion;")
    p("with Ada.Unchecked_Deallocation;")
    p("with Kaitai.Files;")
    p("with Kaitai.Floats;")
    p("with Kaitai.Streams;")
    p("with Kaitai.Types;")
    if (writeMode) p("with Kaitai.Writers;")
    withs.toList.sorted.foreach(w => p(s"with $w;"))
    p("")
    p(s"procedure Dump_${cc.base(name)} is")
    p("   use type Kaitai.Types.Length;")
    p("   use type Kaitai.Types.U8;")
    p("   use type Kaitai.Types.U64;")
    p("   use type Kaitai.Types.S64;")
    p("   use type Kaitai.Types.Status_Kind;")
    if (setMode) List("U16", "U32", "S8", "S16", "S32").foreach(t => p(s"   use type Kaitai.Types.$t;"))
    if (buildMode && cc.hasBuilder(top)) p(s"   use type $topPkg.Builder.Step;")
    p("")
    p("   package U renames Ada.Strings.Unbounded;")
    p("   type Buffer_Access is access Kaitai.Types.Bytes;")
    p("   procedure Free is new Ada.Unchecked_Deallocation (Kaitai.Types.Bytes, Buffer_Access);")
    p("")
    windows.foreach(w => p(s"   Window_$w : Kaitai.Types.Slice;"))
    if (writeMode) {
      p("   Write_Mode : constant Boolean := Ada.Command_Line.Argument_Count >= 1 and then Ada.Command_Line.Argument (1) = \"--write\";")
      p("   --  the members that Write does not give back (parse instances and what depends on them) are not dumped")
      p("   Set_Mode : constant Boolean := Ada.Command_Line.Argument_Count >= 1 and then Ada.Command_Line.Argument (1) = \"--set\";")
      p("   Build_Mode : constant Boolean := Ada.Command_Line.Argument_Count >= 1 and then Ada.Command_Line.Argument (1) = \"--build\";")
      p("   Seq_Only : constant Boolean := Set_Mode or else (Ada.Command_Line.Argument_Count >= 1 and then Ada.Command_Line.Argument (1) = \"--seq\");")
    }
    p("   Output : U.Unbounded_String;")
    p("   Failed : Boolean := False;")
    p("   Why    : U.Unbounded_String;")
    p("   LF     : constant Character := Character'Val (10);")
    p("   --  a dump larger than this is not compared: both sides give up at the same line")
    p("   Dump_Limit : constant := 8_000_000;")
    p("")
    p("   function Img (N : Kaitai.Types.Length) return String is")
    p("      Image : constant String := Kaitai.Types.Length'Image (N);")
    p("   begin")
    p("      return Image (Image'First + 1 .. Image'Last);")
    p("   end Img;")
    p("")
    p("   procedure Fail (Reason : String) is")
    p("   begin")
    p("      if not Failed then")
    p("         Failed := True;")
    p("         Why := U.To_Unbounded_String (Reason);")
    p("      end if;")
    p("   end Fail;")
    p("")
    p("   procedure Put_Line (Path : String; Value : String) is")
    p("   begin")
    p("      if not Failed then")
    p("         U.Append (Output, Path & \" = \" & Value & LF);")
    p("         if U.Length (Output) > Dump_Limit then")
    p("            Fail (\"dump too large\");")
    p("         end if;")
    p("      end if;")
    p("   end Put_Line;")
    p("")
    p("   procedure Put_Absent (Path : String) is")
    p("   begin")
    p("      Put_Line (Path, \"absent\");")
    p("   end Put_Absent;")
    p("")
    p("   procedure Put_Bool (Path : String; Value : Boolean) is")
    p("   begin")
    p("      Put_Line (Path, (if Value then \"1\" else \"0\"));")
    p("   end Put_Bool;")
    p("")
    p("   procedure Put_U (Path : String; Value : Kaitai.Types.U64) is")
    p("      Image : constant String := Kaitai.Types.U64'Image (Value);")
    p("   begin")
    p("      Put_Line (Path, Image (Image'First + 1 .. Image'Last));")
    p("   end Put_U;")
    p("")
    p("   procedure Put_S (Path : String; Value : Kaitai.Types.S64) is")
    p("      Image : constant String := Kaitai.Types.S64'Image (Value);")
    p("   begin")
    p("      Put_Line (Path, (if Value < 0 then Image else Image (Image'First + 1 .. Image'Last)));")
    p("   end Put_S;")
    p("")
    p("   Digits_Hex : constant String := \"0123456789abcdef\";")
    p("")
    p("   function Hex (Value : Kaitai.Types.U64; Width : Positive) return String is")
    p("      Result : String (1 .. Width);")
    p("      V      : Kaitai.Types.U64 := Value;")
    p("   begin")
    p("      for I in reverse Result'Range loop")
    p("         Result (I) := Digits_Hex (Digits_Hex'First + Natural (V mod 16));")
    p("         V := V / 16;")
    p("      end loop;")
    p("      return Result;")
    p("   end Hex;")
    p("")
    p("   procedure Put_Float4 (Path : String; Bits : Kaitai.Types.U32) is")
    p("      use type Kaitai.Types.U32;")
    p("   begin")
    p("      if (Bits and 16#7F80_0000#) = 16#7F80_0000# and then (Bits and 16#7F_FFFF#) /= 0 then")
    p("         Put_Line (Path, \"nan\");")
    p("      else")
    p("         Put_Line (Path, Hex (Kaitai.Types.U64 (Bits), 8));")
    p("      end if;")
    p("   end Put_Float4;")
    p("")
    p("   procedure Put_Float8 (Path : String; Bits : Kaitai.Types.U64) is")
    p("   begin")
    p("      if (Bits and 16#7FF0_0000_0000_0000#) = 16#7FF0_0000_0000_0000# and then (Bits and 16#F_FFFF_FFFF_FFFF#) /= 0 then")
    p("         Put_Line (Path, \"nan\");")
    p("      else")
    p("         Put_Line (Path, Hex (Bits, 16));")
    p("      end if;")
    p("   end Put_Float8;")
    p("")
    p("   function Bits_Of is new Ada.Unchecked_Conversion (Kaitai.Floats.F64, Kaitai.Types.U64);")
    p("")
    p("   --  the value of an instance: a finite number, printed as its bits, as Python prints a float")
    p("   procedure Put_Double (Path : String; Value : Kaitai.Floats.F64) is")
    p("   begin")
    p("      Put_Float8 (Path, Bits_Of (Value));")
    p("   end Put_Double;")
    p("")
    p("   procedure Put_Hex (Path : String; Buffer : Kaitai.Types.Bytes; Item : Kaitai.Types.Slice) is")
    p("   begin")
    p("      if Failed then")
    p("         return;")
    p("      elsif not Kaitai.Types.Within (Item, Buffer) then")
    p("         Fail (\"slice outside the buffer \" & Path);")
    p("      elsif Kaitai.Types.Is_Empty (Item) then")
    p("         Put_Line (Path, \"\");")
    p("      else")
    p("         declare")
    p("            Text : String (1 .. Natural (Kaitai.Types.Size (Item)) * 2);")
    p("            K    : Natural := 0;")
    p("         begin")
    p("            for I in Item.First .. Item.Last loop")
    p("               Text (2 * K + 1) := Digits_Hex (Digits_Hex'First + Natural (Buffer (I) / 16));")
    p("               Text (2 * K + 2) := Digits_Hex (Digits_Hex'First + Natural (Buffer (I) mod 16));")
    p("               K := K + 1;")
    p("            end loop;")
    p("            Put_Line (Path, Text);")
    p("         end;")
    p("      end if;")
    p("   end Put_Hex;")
    p("")
    adaProcs.foreach { case (n, _) =>
      val cs = classes.values.find(c => procOf(c) == n).get
      p(s"   procedure Dump_$n (Buffer : ${KT}Bytes; This : ${pkgOf(cs)}.T; Path : String);")
    }
    p("")
    adaProcs.foreach { case (_, ls) => ls.foreach(l => p(if (l.isEmpty) "" else "   " + l)) }
    if (buildMode) buildProcs().foreach(l => p(if (l.isEmpty) "" else "   " + l))
    p("begin")
    p(if (writeMode) "   for A in (if Write_Mode or else Set_Mode or else Seq_Only or else Build_Mode then 2 else 1) .. Ada.Command_Line.Argument_Count loop" else "   for A in 1 .. Ada.Command_Line.Argument_Count loop")
    p("      declare")
    p("         File : constant String := Ada.Command_Line.Argument (A);")
    p("         Size : Kaitai.Types.Length;")
    p("         Last : Kaitai.Types.Length;")
    p("         Result : Kaitai.Files.Result_Kind;")
    p("         Buffer : Buffer_Access := null;")
    p("      begin")
    p("         Output := U.Null_Unbounded_String;")
    p("         Why := U.Null_Unbounded_String;")
    p("         Failed := False;")
    p("         Ada.Text_IO.Put_Line (\"@@ \" & File);")
    p("         Kaitai.Files.Get_Size (File, Size, Result);")
    p("         if Result not in Kaitai.Files.Done then")
    p("            Ada.Text_IO.Put_Line (\"EXCEPTION cannot read the file\");")
    p("         else")
    p("            Buffer := new Kaitai.Types.Bytes (1 .. Size);")
    p("            Kaitai.Files.Read (File, Buffer.all, Last, Result);")
    if (writeMode) {
      p("            if Write_Mode then")
      writeBlock(parseArgs, topPkg).foreach(p)
      if (buildMode) {
        p("            elsif Build_Mode then")
        buildBlock(parseArgs, topPkg).foreach(p)
      }
      if (setMode) {
        p("            elsif Set_Mode then")
        setBlock(parseArgs, topPkg, topId).foreach(p)
      }
      p("            else")
    }
    p("            declare")
    p("               S : Kaitai.Streams.Stream := Kaitai.Streams.Open (Buffer.all);")
    p(s"               R : $topPkg.T;")
    p("            begin")
    p(s"               $topPkg.Parse (R, Buffer.all, S$parseArgs);")
    p(s"               if not $topPkg.Valid (R) then")
    p("                  Fail (\"parse \" & Kaitai.Types.Status_Kind'Image (Kaitai.Streams.Status (S)));")
    p("               else")
    windows.foreach(w => p(s"                  Window_$w := $topPkg.$w (R);"))
    p(s"                  Dump_$topId (Buffer.all, R, \"r\");")
    p("               end if;")
    p("            end;")
    p("            if Failed then")
    p("               Ada.Text_IO.Put_Line (\"FAILED\");")
    p("               Ada.Text_IO.Put_Line (\"#why \" & U.To_String (Why));")
    p("            else")
    p("               Ada.Text_IO.Put (U.To_String (Output));")
    p("            end if;")
    if (writeMode) p("            end if;")
    p("            Free (Buffer);")
    p("         end if;")
    p("      exception")
    p("         when E : others =>")
    p("            Ada.Text_IO.Put_Line (\"EXCEPTION \" & Ada.Exceptions.Exception_Name (E));")
    p("            Ada.Text_IO.Put_Line (\"#why \" & Ada.Exceptions.Exception_Message (E));")
    p("      end;")
    p("   end loop;")
    p(s"end Dump_${cc.base(name)};")
    adaText = sb.toString

    val py = new StringBuilder
    def q(s: String): Unit = py.append(s).append("\n")
    q("# Generated by AdaDiff (compiler/tests-overlay); the dump of scripts/diff-python.sh")
    q("import gc")
    q("import struct")
    q("import sys")
    q("import traceback")
    q("")
    q("sys.setrecursionlimit(100000)")
    q("sys.path.insert(0, sys.argv[1])")
    q(s"import ${top.name.head}")
    q("")
    q("out = []")
    q("size = [0]")
    if (writeMode) q("SEQ_ONLY = len(sys.argv) > 2 and sys.argv[2] == '--seq'  # the members that Write does not give back are not dumped")
    q("DUMP_LIMIT = 8000000  # a dump larger than this is not compared: both sides give up at the same line")
    q("")
    q("def put_line(path, value):")
    q("    out.append(path + ' = ' + value)")
    q("    size[0] += len(path) + len(value) + 4")
    q("    if size[0] > DUMP_LIMIT:")
    q("        raise OverflowError('dump too large')")
    q("")
    q("def put_absent(path):")
    q("    put_line(path, 'absent')")
    q("")
    q("def put_int(path, v):")
    q("    if v is None:")
    q("        put_absent(path)")
    q("    else:")
    q("        put_line(path, str(int(v)))")
    q("")
    q("def put_float(path, v, kind):")
    q("    if v is None:")
    q("        put_absent(path)")
    q("    elif v != v:")
    q("        put_line(path, 'nan')")
    q("    else:")
    q("        put_line(path, struct.pack('>' + kind, v).hex())")
    q("")
    q("def put_bytes(path, v):")
    q("    if v is None:")
    q("        put_absent(path)")
    q("    else:")
    q("        put_line(path, bytes(v).hex())")
    q("")
    q("def put_str(path, v, enc):")
    q("    if v is None:")
    q("        put_absent(path)")
    q("    else:")
    q("        put_line(path, v.encode(enc).hex())")
    q("")
    pyProcs.foreach(ls => ls.foreach(q))
    q("def main():")
    q(if (writeMode) "    for f in sys.argv[3 if SEQ_ONLY else 2:]:" else "    for f in sys.argv[2:]:")
    q("        out.clear()")
    q("        r = None")
    q("        gc.collect()  # a value with billions of elements must not take the memory of the next input")
    q("        size[0] = 0")
    q("        why = None")
    q("        try:")
    q("            with open(f, 'rb') as fh:")
    q("                data = fh.read()")
    q(s"            r = ${top.name.head}.${pyClassName(top)}.from_bytes(data)")
    q("            if hasattr(r, '_debug'):")
    q("                r._read()  # a parser generated with ks-debug does not read in the constructor")
    q(s"            dump_$topId(r, 'r')")
    q("        except Exception as e:")
    q("            why = 'dump too large' if str(e) == 'dump too large' else type(e).__name__ + ': ' + str(e).replace('\\n', ' ')[:200]")
    q("        print('@@ ' + f)")
    q("        if why is not None:")
    q("            print('FAILED')")
    q("            print('#why ' + why)")
    q("        elif out:")
    q("            print('\\n'.join(out))")
    q("")
    q("main()")
    pyText = py.toString

    if (writeMode) {
      notWritten = notWrittenNames
      val pw = new StringBuilder
      def w(s: String): Unit = pw.append(s).append("\n")
      w("# Generated by AdaDiff (compiler/tests-overlay); the writer of scripts/diff-python.sh --write")
      w("import sys")
      w("")
      w("sys.setrecursionlimit(100000)")
      w("sys.path.insert(0, sys.argv[1])")
      w("from kaitaistruct import KaitaiStream, BytesIO")
      w(s"import ${top.name.head}")
      w("")
      w("class Target(BytesIO):")
      w("    # a target that knows how far it was written (an instance at a position leaves the end of the seq behind)")
      w("    hi = 0")
      w("")
      w("    def write(self, b):")
      w("        n = super().write(b)")
      w("        self.hi = max(self.hi, self.tell())")
      w("        return n")
      w("")
      w("def one(f):")
      w("    with open(f, 'rb') as fh:")
      w("        data = fh.read()")
      w("    step = 'parse'")
      w("    try:")
      w(s"        r = ${top.name.head}.${pyClassName(top)}.from_bytes(data)")
      w("        r._read()")
      w("        step = 'fetch'")
      w("        r._fetch_instances()")
      w("        step = 'check'")
      w("        r._check()")
      w("        step = 'write'")
      w("        target = Target(bytearray(len(data)))")
      w("        io = KaitaiStream(target)")
      w("        r._write(io)")
      w("        return 'WRITTEN ' + bytes(target.getvalue()[:max(target.hi, io.pos())]).hex()")
      w("    except Exception as e:")
      w("        what = type(e).__name__ + ': ' + str(e).replace('\\n', ' ')[:200]")
      w("        return ('NOPARSE ' if step == 'parse' else step.upper() + 'FAIL ') + what")
      w("")
      w("def set_one(f, field, kind, value):")
      w("    # what `--set` does: parse, assign the field, check and write")
      w("    with open(f, 'rb') as fh:")
      w("        data = fh.read()")
      w("    step = 'parse'")
      w("    try:")
      w(s"        r = ${top.name.head}.${pyClassName(top)}.from_bytes(data)")
      w("        r._read()")
      w("        step = 'fetch'")
      w("        r._fetch_instances()")
      w("        step = 'set'")
      w("        obj = r")
      w("        objs = [r]")
      w("        names = field.split('.')")
      w("        for part in names[:-1]:")
      w("            obj = getattr(obj, part)")
      w("            objs.append(obj)")
      w("        setattr(obj, names[-1], bool(int(value)) if kind == 'bool' else int(value))")
      w("        step = 'check'")
      w("        # the target checks each object on its own: the one that was changed and those that hold it")
      w("        for o in reversed(objs):")
      w("            o._check()")
      w("        step = 'write'")
      w("        target = Target(bytearray(len(data)))")
      w("        io = KaitaiStream(target)")
      w("        r._write(io)")
      w("        return 'WRITTEN ' + bytes(target.getvalue()[:max(target.hi, io.pos())]).hex()")
      w("    except Exception as e:")
      w("        what = type(e).__name__ + ': ' + str(e).replace('\\n', ' ')[:200]")
      w("        return ('NOPARSE ' if step == 'parse' else step.upper() + 'FAIL ') + what")
      w("")
      w("def main():")
      w("    if sys.argv[2:3] == ['--set']:")
      w("        # the combinations that the Ada program made: a file with the lines `file TAB number TAB field TAB kind TAB value`")
      w("        for line in open(sys.argv[3]).read().splitlines():")
      w("            f, k, field, kind, value = line.split('\\t')")
      w("            print('@@ ' + f + '#' + k)")
      w("            print(set_one(f, field, kind, value))")
      w("        return")
      w("    for f in sys.argv[2:]:")
      w("        res = one(f)")
      w("        print('@@ ' + f)")
      w("        print(res)")
      w("")
      w("main()")
      pyWriteText = pw.toString
    }
  }
}
