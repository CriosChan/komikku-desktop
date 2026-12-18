package komikku.desktop.extension

import com.googlecode.d2j.Method
import com.googlecode.d2j.node.DexClassNode
import com.googlecode.d2j.node.DexFileNode
import com.googlecode.d2j.node.insn.MethodStmtNode
import com.googlecode.d2j.node.insn.TypeStmtNode
import com.googlecode.d2j.reader.BaseDexFileReader
import com.googlecode.d2j.reader.Op
import com.googlecode.d2j.visitors.DexFileVisitor

/**
 * R8 drops trivial constructors: `new X()` becomes `new-instance X` + `invoke-direct Object.<init>()` (X having no
 * constructor at all), and a subclass' super(…) skips to the ancestor's constructor. ART accepts that, the JVM doesn't
 * (an object must be initialized by its own class' <init>, a constructor must call its direct superclass' one),
 * and dex2jar turns it into `new Object()`, which then fails verification wherever an X is expected
 * ("Type 'java/lang/Object' is not assignable to 'a4'"): the extension doesn't load or crashes.
 *
 * Fixed on the dex tree before dex2jar sees it: the call goes to X.<init>, and X gets back the constructor
 * R8 removed (calling its superclass' one, added the same way if that class lost it too).
 */
internal class R8ConstructorFixingReader(private val reader: BaseDexFileReader) : BaseDexFileReader by reader {
    var fixedCalls = 0
        private set

    override fun accept(dv: DexFileVisitor) = accept(dv, 0)

    override fun accept(dv: DexFileVisitor, config: Int) {
        if (dv is DexFileNode) {
            reader.accept(dv, config)
            fixedCalls += fix(dv)
        } else {
            val node = DexFileNode()
            reader.accept(node, config)
            fixedCalls += fix(node)
            node.accept(dv)
        }
    }

    companion object {
        private const val ACC_PUBLIC = 0x1
        private const val ACC_STATIC = 0x8
        private const val ACC_CONSTRUCTOR = 0x10000

        fun fix(file: DexFileNode): Int {
            val classes = file.clzs.associateBy { it.className }
            var fixed = 0
            for (clz in file.clzs) {
                for (method in clz.methods?.toList() ?: continue) { // constructors may be added meanwhile
                    val code = method.codeNode ?: continue
                    val stmts = code.stmts ?: continue
                    // in a constructor, `this` (first of the ins, the last registers) before super(…) is called
                    val thisRegister = if (method.method.name == "<init>" && method.access and ACC_STATIC == 0) {
                        code.totalRegister - registerCount(method.method)
                    } else {
                        -1
                    }
                    val newTypes = HashMap<Int, String>() // register → class of the not yet initialized new-instance
                    for (i in stmts.indices) {
                        val stmt = stmts[i]
                        if (stmt is TypeStmtNode && stmt.op == Op.NEW_INSTANCE) {
                            newTypes[stmt.a] = stmt.type
                            continue
                        }
                        if (stmt !is MethodStmtNode || stmt.method.name != "<init>") continue
                        if (stmt.op != Op.INVOKE_DIRECT && stmt.op != Op.INVOKE_DIRECT_RANGE) continue
                        val receiver = stmt.args.firstOrNull() ?: continue
                        val owner = stmt.method.owner
                        // new X(): X's own constructor; super(…) in a constructor: the direct superclass' one
                        val target = newTypes.remove(receiver)
                            ?: clz.superClass?.takeIf { receiver == thisRegister && owner != clz.className }
                            ?: continue
                        if (target == owner || !isSubclass(classes, target, owner)) continue
                        if (stmt.args.size != registerCount(stmt.method)) continue // unexpected register layout
                        if (!ensureConstructor(classes, target, owner, stmt.method, stmt.args.size)) continue
                        val call = Method(target, "<init>", stmt.method.parameterTypes, "V")
                        stmts[i] = MethodStmtNode(stmt.op, stmt.args, call).also { it.index = stmt.index }
                        fixed++
                    }
                }
            }
            return fixed
        }

        private fun isSubclass(classes: Map<String, DexClassNode>, type: String, ancestor: String): Boolean {
            var current: String? = type
            while (current != null && current != ancestor) current = classes[current]?.superClass
            return current == ancestor
        }

        /** [type] gets a constructor with [init]'s parameters, chaining up to [owner]'s; false if not possible. */
        private fun ensureConstructor(
            classes: Map<String, DexClassNode>,
            type: String,
            owner: String,
            init: Method,
            argCount: Int,
        ): Boolean {
            if (type == owner) return true
            val clz = classes[type] ?: return false
            val existing = clz.methods?.any { it.method.name == "<init>" && it.method.desc == initDesc(init) } == true
            if (existing) return true
            val parent = clz.superClass ?: return false
            if (!ensureConstructor(classes, parent, owner, init, argCount)) return false

            // this + parameters, laid out like the original call's registers (the method's ins are its last registers)
            val method = clz.visitMethod(ACC_PUBLIC or ACC_CONSTRUCTOR, Method(type, "<init>", init.parameterTypes, "V"))
            val code = method.visitCode()
            code.visitRegister(argCount)
            val op = if (argCount > 5) Op.INVOKE_DIRECT_RANGE else Op.INVOKE_DIRECT
            code.visitMethodStmt(op, IntArray(argCount) { it }, Method(parent, "<init>", init.parameterTypes, "V"))
            code.visitStmt0R(Op.RETURN_VOID)
            code.visitEnd()
            method.visitEnd()
            return true
        }

        /** this + one register per parameter, two for long/double. */
        private fun registerCount(init: Method) =
            1 + init.parameterTypes.sumOf { if (it == "J" || it == "D") 2 else 1 }

        private fun initDesc(init: Method) = "(" + init.parameterTypes.joinToString("") + ")V"
    }
}
