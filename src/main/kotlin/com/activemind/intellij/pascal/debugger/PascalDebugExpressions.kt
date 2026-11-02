package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.psi.PascalAssignmentOrCall
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParenExpr
import com.activemind.intellij.pascal.psi.PascalPostfixExpr
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalQualifiedName
import com.activemind.intellij.pascal.psi.PascalReferenceExpr
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.refactoring.PascalRoutinePairs
import com.activemind.intellij.pascal.debugger.gdb.GdbEvaluation
import com.activemind.intellij.pascal.resolve.PascalIncludes
import com.activemind.intellij.pascal.resolve.PascalMemberResolution
import com.activemind.intellij.pascal.resolve.PascalMethodOwners
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.util.PsiTreeUtil

/**
 * What GDB can evaluate of a Pascal expression, decided with the PSI (1.38.0).
 *
 * GDB reads fpc's DWARF, and the DWARF has fields, not properties; a property with a getter does not exist
 * for it ("Type TAnagrafica has no component named IdAnagrafica"), and a function returning a string
 * cannot be called from it at all — fpc passes the result through a hidden parameter GDB knows nothing
 * of, and the call crashes the program. The plugin knows both things, so it rewrites before it sends:
 *
 * - `Obj.Prop` where `Prop` is read from a field, or through a getter whose whole body is
 *   `Result := FField` (the overwhelmingly common shape), becomes `Obj.FField` — any type, strings included;
 * - `Obj.Prop` where the getter has logic and a scalar result becomes `GETTER(Obj)`: GDB sees a method as a
 *   function whose first parameter is the object, measured on GDB 18.1 (`GetId(Dog)` → 70);
 * - a getter or a function with a managed result (string, array, record, interface) is **refused** with
 *   the reason; for a call, its arguments are offered instead, which is usually what was wanted
 *   (`IntToStr(Anagrafica.IdAnagrafica)` → the value of `Anagrafica.IdAnagrafica`);
 * - `Self` becomes `this`, the name the DWARF gives it;
 * - anything the PSI cannot resolve is passed through unchanged: GDB is the authority on what it knows.
 *
 * Pure text in, text out; the PSI is read under the caller's read action. The expression is parsed by the
 * plugin's own parser inside a throwaway program, never by string surgery; names are resolved from the
 * frame's position in the real file, so locals, `Self` and the units in `uses` are what the user sees.
 */
object PascalDebugExpressions {

    /**
     * A call GDB cannot resolve by name from the frame's compilation unit (1.41.1): a routine of another
     * unit, the RTL's included. It is reached in C language mode as `'unit.pp'::Name(args)` — the unit that
     * *declares* it, never an include's name — and its value takes [placeholder]'s place in [Gdb.text]
     * before the Pascal evaluation (`GdbEvaluation`).
     */
    data class ExternalCall(val placeholder: String, val cText: String)

    sealed interface Result {
        /** Send this to GDB — after the [externalCalls] have been evaluated and substituted. */
        data class Gdb(val text: String, val externalCalls: List<ExternalCall> = emptyList()) : Result {
            val externals: List<GdbEvaluation.External>
                get() = externalCalls.map { GdbEvaluation.External(it.placeholder, it.cText) }
        }

        /** Do not send: [reason] for the user; [arguments] are evaluable substitutes, already rewritten. */
        data class Refused(val reason: String, val arguments: List<String>) : Result
    }

    private val MANAGED_PRIMITIVES = setOf(
        "string", "ansistring", "widestring", "unicodestring", "shortstring", "variant", "extended", "currency",
    )

    /** [anchor] is any element at the frame's position in the real file; null means "no context": pass through. */
    fun rewrite(project: Project, expression: String, anchor: PsiElement?): Result {
        val text = expression.trim()
        if (text.isEmpty()) return Result.Gdb(text)
        val parsed = parse(project, text) ?: return Result.Gdb(text)
        return try {
            val rewriter = Rewriter(anchor)
            Result.Gdb(rewriter.render(parsed), rewriter.externalCalls)
        } catch (refusal: Refusal) {
            Result.Refused(refusal.reason, refusal.arguments)
        }
    }

    private class Refusal(val reason: String, val arguments: List<String>) : RuntimeException(reason)

    /** The expression node inside `program dbg; begin X := (<text>); end.`, or null when it does not parse. */
    private fun parse(project: Project, text: String): PsiElement? {
        val source = "program dbg;\nbegin\n  X := ($text);\nend.\n"
        val file = PsiFileFactory.getInstance(project).createFileFromText("dbg.pas", PascalFileType, source)
        if (PsiTreeUtil.findChildOfType(file, PsiErrorElement::class.java) != null) return null
        val paren = PsiTreeUtil.findChildOfType(file, PascalParenExpr::class.java) ?: return null
        // Grammar-Kit collapses single-child wrappers (`expr`, `primaryExpr`): the parenthesis holds the
        // expression node itself — a postfix chain, a binary expression, a literal — never an `EXPR`.
        return paren.children.singleOrNull()
    }

    private class Rewriter(private val anchor: PsiElement?) {

        val externalCalls = mutableListOf<ExternalCall>()

        /**
         * The GDB text of a call to [routine]: plain when it lives in the frame's own file (GDB resolves it
         * by name), a placeholder standing for `'unit.pp'::Name(args)` otherwise.
         */
        private fun call(routine: PascalRoutineDecl, name: String, arguments: List<String>): String {
            val plain = "$name(${arguments.joinToString(", ")})"
            val anchorFile = anchor?.containingFile ?: return plain
            val declaringFile = routine.containingFile ?: return plain
            // A library routine is never called (1.41.2): the installed RTL's debug information describes
            // `FileSeek(…, Int64, …)` with LONGINT parameters, GDB passed the wrong arguments to lseek, and
            // `TStream.Position` on a TFileStream answered a random number — having moved the file position.
            // The program's own units are compiled with the plugin's `-gw3` and their DWARF is right.
            declaringFile.virtualFile?.let { file ->
                if (ProjectFileIndex.getInstance(declaringFile.project).isInLibrary(file)) {
                    throw Refusal(PascalBundle.message("debug.evaluate.libraryRoutine", name, declaringFile.name), arguments)
                }
            }
            if (declaringFile == anchorFile) return plain
            val unit = PascalIncludes.declaringUnit(declaringFile) ?: declaringFile
            val placeholder = "__ext${externalCalls.size}"
            externalCalls += ExternalCall(placeholder, "'${unit.name}'::$plain")
            return placeholder
        }

        fun render(node: PsiElement): String {
            if (node is PascalPostfixExpr) return renderChain(node)
            val children = node.node.getChildren(null)
            if (children.isEmpty()) return node.text
            return children.joinToString("") { render(it.psi) }
        }

        /**
         * `receiver DOT IDENT DOT IDENT ( args ) [ index ] ^`: a flat node, walked left to right with the
         * type of what has been rendered so far, so each `.Name` is looked up on the right type.
         */
        private fun renderChain(chain: PascalPostfixExpr): String {
            val parts = significantChildren(chain)
            val head = parts.first()
            val out = StringBuilder()
            var type: PascalType? = null
            var declaration: PsiElement? = null

            val headName = referenceNameOf(head)
            if (headName != null) {
                val resolved = resolveHead(headName)
                declaration = resolved
                type = resolved?.let(PascalTypeInference::typeOfDeclaration)?.meaningful()
                out.append(if (headName.equals("Self", ignoreCase = true) && resolved == null && selfType() != null) "this" else headName)
                if (headName.equals("Self", ignoreCase = true)) type = selfType() ?: type
            } else {
                out.append(render(head))
            }

            var i = 1
            while (i < parts.size) {
                val part = parts[i]
                when (part.node.elementType) {
                    PascalTypes.DOT -> {
                        val name = parts.getOrNull(i + 1)?.text ?: break
                        i += 2
                        val member = type?.let { PascalMembers.findMember(it, name, context()) }
                        val argumentList = parts.getOrNull(i)?.takeIf { it.node.elementType == PascalTypes.ARGUMENT_LIST }
                        when {
                            member is PascalPropertyDecl && type != null -> {
                                val receiverType = type
                                val propertyType = PascalMemberResolution.typeOfMemberIn(receiverType, member).meaningful()
                                out.replace(0, out.length, renderProperty(out.toString(), member, receiverType, name))
                                type = propertyType
                                declaration = member
                            }
                            member is PascalRoutineDecl -> {
                                // A method, with or without its parentheses: GDB sees it as a function whose
                                // first parameter is the object.
                                val arguments = argumentList?.let(::renderArguments).orEmpty()
                                unsafeResultOf(member, name)?.let { throw Refusal(it, arguments) }
                                out.replace(0, out.length, call(member, name, listOf(out.toString()) + arguments))
                                type = PascalTypeInference.typeOfDeclaration(member).meaningful()
                                declaration = member
                                if (argumentList != null) i++
                            }
                            else -> {
                                out.append('.').append(name)
                                type = if (member != null && type != null) {
                                    PascalMemberResolution.typeOfMemberIn(type, member).meaningful()
                                } else null
                                declaration = member
                            }
                        }
                    }

                    PascalTypes.ARGUMENT_LIST -> {
                        val arguments = renderArguments(part)
                        val routine = declaration as? PascalRoutineDecl
                        if (routine != null) {
                            unsafeResultOf(routine, out.toString())?.let { throw Refusal(it, arguments) }
                            type = PascalTypeInference.typeOfDeclaration(routine).meaningful()
                            out.replace(0, out.length, call(routine, out.toString(), arguments))
                        } else {
                            type = null
                            out.append('(').append(arguments.joinToString(", ")).append(')')
                        }
                        declaration = null
                        i++
                    }

                    PascalTypes.INDEX_LIST -> {
                        out.append(render(part))
                        type = (type as? PascalType.Array)?.element?.meaningful()
                        declaration = null
                        i++
                    }

                    PascalTypes.CARET -> {
                        out.append('^')
                        type = (type as? PascalType.Pointer)?.target?.meaningful()
                        declaration = null
                        i++
                    }

                    else -> {
                        out.append(render(part))
                        type = null
                        declaration = null
                        i++
                    }
                }
            }
            return out.toString()
        }

        /** The composite children of an argument list are its expressions, whatever node each collapsed to. */
        private fun renderArguments(argumentList: PsiElement): List<String> =
            argumentList.children.map { render(it) }

        /** The GDB text for `receiver.Prop`. */
        private fun renderProperty(receiver: String, property: PascalPropertyDecl, receiverType: PascalType, name: String): String {
            val accessor = readAccessorOf(property)
                ?: return "$receiver.$name" // write-only or indexed: let GDB say what it thinks
            val target = PascalMembers.findMember(receiverType, accessor, context())
            return when (target) {
                is PascalFieldDecl -> "$receiver.${target.name ?: accessor}"
                is PascalRoutineDecl -> {
                    trivialGetterField(target)?.let { return "$receiver.$it" }
                    if (!hasSafeResult(target)) {
                        throw Refusal(
                            PascalBundle.message(
                                "debug.evaluate.getterNotCallable", name, target.name ?: accessor,
                                PascalTypeInference.typeOfDeclaration(target).presentableName,
                            ),
                            emptyList(),
                        )
                    }
                    call(target, target.name ?: accessor, listOf(receiver))
                }
                else -> "$receiver.$accessor" // `read FField` on a field the PSI could not find: GDB may still
            }
        }

        /** `read X` → `X`; null when the property has no read accessor or takes an index. */
        private fun readAccessorOf(property: PascalPropertyDecl): String? {
            if (property.parameterList.isNotEmpty()) return null
            val children = significantChildren(property)
            for ((index, child) in children.withIndex()) {
                if (child.node.elementType == PascalTypes.IDENTIFIER && child.text.equals("read", ignoreCase = true)) {
                    val next = children.getOrNull(index + 1) as? PascalQualifiedName ?: return null
                    val segments = next.node.getChildren(null).filter { it.elementType == PascalTypes.IDENTIFIER }
                    return segments.singleOrNull()?.text
                }
            }
            return null
        }

        /**
         * The field a getter merely returns: its implementation is exactly `begin Result := FField end`
         * (or `Self.FField`), where `FField` is a field of the owner. Null for anything with logic.
         */
        private fun trivialGetterField(getter: PascalRoutineDecl): String? {
            val implementation = (if (getter.block != null) getter else PascalRoutinePairs.counterpartsOf(getter).firstOrNull { it.block != null })
                ?: return null
            if (implementation.declarationList.isNotEmpty()) return null
            val statements = implementation.block?.statementList?.statementList ?: return null
            val only = statements.singleOrNull()?.assignmentOrCall ?: return null
            val sides = only.exprList
            if (sides.size != 2) return null
            if (!sides[0].text.trim().equals("Result", ignoreCase = true)) return null
            val value = sides[1].text.trim().removePrefix("Self.").removePrefix("self.").removePrefix("SELF.")
            if (!value.all { it.isLetterOrDigit() || it == '_' } || value.isEmpty()) return null
            val owner = PascalMethodOwners.ownerTypeOf(implementation)
                ?: PsiTreeUtil.getParentOfType(getter, PascalTypeDecl::class.java)?.let { PascalTypeInference.namedTypeOf(it) as? PascalType.Named }
                ?: return null
            val field = PascalMembers.findMember(owner, value, context()) as? PascalFieldDecl ?: return null
            return field.name ?: value
        }

        /** The reason [routine] must not be called, or null when its result is safe. */
        private fun unsafeResultOf(routine: PascalRoutineDecl, name: String): String? =
            if (hasSafeResult(routine)) null else PascalBundle.message(
                "debug.evaluate.functionNotCallable", name,
                PascalTypeInference.typeOfDeclaration(routine).presentableName,
            )

        /**
         * A procedure, or a function whose result GDB can carry in a register: ordinals, booleans, chars,
         * singles and doubles, pointers, class instances, enums. Strings, records, arrays, variants,
         * extended and currency go through fpc's hidden parameters, and a call would crash the program.
         */
        private fun hasSafeResult(routine: PascalRoutineDecl): Boolean {
            val resultRef = routine.routineHeading?.typeRef ?: return true // a procedure
            return when {
                resultRef.pointerType != null || resultRef.classOfType != null || resultRef.enumType != null -> true
                resultRef.subrangeType != null -> true
                resultRef.recordType != null || resultRef.arrayType != null || resultRef.setType != null ||
                    resultRef.routineType != null || resultRef.specializedType != null -> false
                else -> when (val type = PascalTypeInference.typeOfTypeRef(resultRef)) {
                    is PascalType.Primitive -> type.name.lowercase() !in MANAGED_PRIMITIVES
                    is PascalType.Named -> isPointerSized(type)
                    is PascalType.Pointer -> true
                    else -> false
                }
            }
        }

        private fun isPointerSized(type: PascalType.Named): Boolean {
            val declaration = type.declaration as? PascalTypeDecl ?: return false
            val ref = declaration.typeRef ?: return false
            return ref.classType != null || ref.classOfType != null || ref.pointerType != null || ref.enumType != null ||
                ref.subrangeType != null || (ref.simpleType != null && PascalTypeInference.typeOfTypeRef(ref).let {
                    it is PascalType.Primitive && it.name.lowercase() !in MANAGED_PRIMITIVES
                })
        }

        /** The bare name a chain starts with; null for `(expr)`, literals, set constructors, `inherited`. */
        private fun referenceNameOf(head: PsiElement): String? {
            val reference = head as? PascalReferenceExpr
                ?: head.node.getChildren(null).singleOrNull()?.psi as? PascalReferenceExpr
                ?: return null
            return reference.text
        }

        private fun resolveHead(name: String): PsiElement? {
            val origin = anchor ?: return null
            return PascalScopes.resolve(origin, name) as? PsiElement
        }

        private fun selfType(): PascalType? {
            val origin = anchor ?: return null
            val method = PascalMethodOwners.enclosingMethodOf(origin) ?: return null
            return PascalMethodOwners.ownerTypeOf(method)
        }

        private fun context(): PsiElement = anchor ?: error("no context")

        /** Tokens and nodes, without the whitespace and comments `getChildren` would otherwise hand back. */
        private fun significantChildren(element: PsiElement): List<PsiElement> =
            element.node.getChildren(null).map { it.psi }.filter { it !is PsiWhiteSpace && it !is PsiComment }

        private fun PascalType.meaningful(): PascalType? =
            takeUnless { it is PascalType.Unknown || it is PascalType.Error || it is PascalType.UnresolvedNamed }
    }
}
