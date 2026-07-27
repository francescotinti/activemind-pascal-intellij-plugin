package com.activemind.intellij.pascal.navigation

import com.activemind.intellij.pascal.index.PascalConstantIndex
import com.activemind.intellij.pascal.index.PascalMemberIndex
import com.activemind.intellij.pascal.index.PascalRoutineIndex
import com.activemind.intellij.pascal.index.PascalTypeIndex
import com.activemind.intellij.pascal.index.PascalUnitIndex
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.navigation.ChooseByNameContributorEx
import com.intellij.navigation.NavigationItem
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.stubs.StubIndexKey
import com.intellij.util.Processor
import com.intellij.util.indexing.FindSymbolParameters
import com.intellij.util.indexing.IdFilter

/**
 * Go to Symbol for Pascal declarations (CLAUDE.md §11.8).
 *
 * Implements `ChooseByNameContributorEx` rather than the older `ChooseByNameContributor`: the extended
 * form streams names and elements through processors, so the popup never has to materialise every
 * symbol in the project just to show ten of them.
 *
 * Every candidate comes from a stub index, so typing in the popup does not parse anything. Note that
 * `interfaceVisible` is deliberately NOT filtered here — §12.2 governs what an *importer* may see,
 * whereas Go to Symbol is the user asking about their own project, where a unit-private declaration is
 * a legitimate destination.
 */
class PascalGotoSymbolContributor : ChooseByNameContributorEx {

    override fun processNames(
        processor: Processor<in String>,
        scope: GlobalSearchScope,
        filter: IdFilter?,
    ) {
        INDEXES.forEach { key ->
            StubIndex.getInstance().processAllKeys(key, processor, scope, filter)
        }
    }

    override fun processElementsWithName(
        name: String,
        processor: Processor<in NavigationItem>,
        parameters: FindSymbolParameters,
    ) {
        val project = parameters.project
        val scope = parameters.searchScope

        INDEXES.forEach { key ->
            StubIndex.getInstance().processElements(
                key, name, project, scope, parameters.idFilter, PsiElement::class.java,
            ) { element ->
                // A declaration list yields one element for several names, so entries whose name does
                // not match the one being looked for are dropped: otherwise searching for `Beta` would
                // also offer `Alpha` from `Alpha, Beta: Integer`.
                val matches = (element as? PascalNamedElement)?.name?.equals(name, ignoreCase = true)
                if (matches == false) true else processor.process(element as NavigationItem)
            }
        }
    }

    private companion object {
        /**
         * One list, used by BOTH overrides.
         *
         * The unit index was originally only in `processNames`, so unit names appeared in the popup and
         * then matched nothing when selected. Keeping a single list makes that mismatch impossible.
         */
        @Suppress("UNCHECKED_CAST")
        val INDEXES: List<StubIndexKey<String, PsiElement>> = listOf(
            PascalUnitIndex.KEY as StubIndexKey<String, PsiElement>,
            PascalTypeIndex.KEY as StubIndexKey<String, PsiElement>,
            PascalRoutineIndex.KEY as StubIndexKey<String, PsiElement>,
            PascalConstantIndex.KEY,
            PascalMemberIndex.KEY,
        )
    }
}
