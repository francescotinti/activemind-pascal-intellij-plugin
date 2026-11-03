package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile

/**
 * The hop from a debugger fragment to the file it is resolved in (1.43.0).
 *
 * A fragment (`PascalFile.fragmentContext != null`) has no `uses`, no routines and no classes of its own:
 * every question about *what is visible from here* must be asked at the context element of the real file.
 * For an ordinary file both functions are the identity, so nothing changes for the editor.
 */
fun PsiElement.hostElement(): PsiElement = (containingFile as? PascalFile)?.fragmentContext ?: this

fun PsiElement.hostFile(): PsiFile? = hostElement().containingFile
