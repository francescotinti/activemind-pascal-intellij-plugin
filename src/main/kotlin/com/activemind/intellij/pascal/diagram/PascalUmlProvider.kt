package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalIcons
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiElement
import com.intellij.diagram.BaseDiagramProvider
import com.intellij.diagram.DiagramCategory
import com.intellij.diagram.DiagramDataModel
import com.intellij.diagram.DiagramElementManager
import com.intellij.diagram.DiagramNodeContentManager
import com.intellij.diagram.DiagramPresentationModel
import com.intellij.diagram.DiagramRelationshipManager
import com.intellij.diagram.DiagramVfsResolver
import com.intellij.diagram.DiagramVisibilityManager
import com.intellij.diagram.actions.DiagramNodeIntentionAction
import com.intellij.diagram.extras.DiagramExtras
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import javax.swing.Icon

/**
 * The Object Pascal class diagram.
 *
 * Registered through `com.intellij.diagram.Provider` from `pascal-diagram.xml`, which `plugin.xml`
 * includes as an **optional** dependency on `com.intellij.diagram`. That is the whole reason this
 * package can exist: the Diagrams plugin requires `com.intellij.modules.jetbrains` and carries a
 * commercial verifier, so a hard dependency would stop the entire plugin from loading wherever Diagrams
 * is missing or unlicensed. Optional means the editor, the navigation, the refactorings and the
 * `Ctrl+H` hierarchy behave exactly as before, and only this canvas is absent.
 *
 * Nothing here decides anything about Pascal. The element manager, the resolver and the data model are
 * each a thin adapter over `PascalClassGraph`, which is where the hierarchy is computed and tested.
 */
internal class PascalUmlProvider : BaseDiagramProvider<PsiElement>() {

    private val elementManager = PascalDiagramElementManager()
    private val vfsResolver = PascalDiagramVfsResolver()
    private val extras = PascalDiagramExtras()

    init {
        elementManager.setUmlProvider(this)
    }

    /**
     * Written into every saved `.uml` file, so it is permanent in the same way a plugin id is.
     *
     * A diagram saved today has to reopen with a later release; changing this string would turn every
     * saved diagram into a file the IDE cannot find a provider for.
     */
    override fun getID(): String = "ObjectPascalClasses"

    override fun getPresentableName(): String = PascalBundle.message("diagram.provider.name")

    override fun getActionIcon(isPopup: Boolean): Icon = PascalIcons.FILE

    override fun createDataModel(
        project: Project,
        element: PsiElement?,
        file: VirtualFile?,
        presentationModel: DiagramPresentationModel,
    ): DiagramDataModel<PsiElement> = PascalDiagramDataModel(project, this, element as? PascalTypeDecl)

    override fun getElementManager(): DiagramElementManager<PsiElement> = elementManager

    override fun getVfsResolver(): DiagramVfsResolver<PsiElement> = vfsResolver

    override fun createVisibilityManager(): DiagramVisibilityManager = PascalDiagramVisibilityManager()

    override fun createNodeContentManager(): DiagramNodeContentManager = PascalDiagramNodeContentManager()

    override fun getNodeContentManager(): DiagramNodeContentManager = createNodeContentManager()

    override fun getAllContentCategories(): Array<DiagramCategory> = PascalDiagramCategories.ALL

    override fun getExtras(): DiagramExtras<PsiElement> = extras

    /**
     * The per-node action that hides one class's members.
     *
     * Reached from the node itself (`Uml.NodeIntentions`), which is where a reader is already pointing
     * when they decide one class is in the way.
     */
    override fun getNodeIntentionActions(): Array<DiagramNodeIntentionAction<PsiElement>> = arrayOf(
        PascalToggleClassBodyAction(),
        PascalDiagramNewFieldAction(),
        PascalDiagramNewPropertyAction(),
        PascalDiagramNewDerivedClassAction(),
        PascalDiagramOverrideMethodsAction(),
    )

    /**
     * Only the relationships the graph proved are drawn, so there is nothing left to infer here.
     *
     * Every edge is built by the data model from a classified heritage clause. This hook exists for
     * providers that derive a relationship from a pair of nodes — "does A mention B anywhere?" — which
     * for Pascal would mean guessing at a dependency the compiler never agreed to.
     */
    override fun getRelationshipManager(): DiagramRelationshipManager<PsiElement> =
        DiagramRelationshipManager { _, _, _ -> null }
}
