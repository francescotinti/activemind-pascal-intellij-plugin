---
paths:
  - "src/main/kotlin/**/diagram/**"
  - "src/main/kotlin/**/hierarchy/**"
  - "src/main/resources/META-INF/pascal-diagram.xml"
  - "src/test/kotlin/**/diagram/**"
  - "src/test/kotlin/**/hierarchy/**"
---

# Diagramma e gerarchia — i vincoli pagati, con il dettaglio

Il contratto (`CLAUDE.md` §0-bis 12, 13, 18) li enuncia in una riga; qui c'è il meccanismo.

- **Il plugin Diagrams è una dipendenza opzionale e deve restarlo** (0-bis 12). `com.intellij.diagram`
  dipende da `com.intellij.modules.jetbrains` — non da `modules.ultimate`: sono i suoi moduli per linguaggio
  a richiederlo — ma incorpora `intellij.platform.commercial.verifier`, quindi è soggetto a licenza.
  `<depends optional="true" config-file="pascal-diagram.xml">`: senza `optional` il plugin **intero** non si
  carica dove Diagrams manca. Il suo EP `com.intellij.diagram.Provider` e il gruppo `UML.DefaultGraphPopup`
  stanno solo in `pascal-diagram.xml` (un EP sconosciuto è un errore fatale del descriptor); in Gradle serve
  `bundledPlugin("com.intellij.diagram")`. Tre membri vietati: `DiagramDataModel.getRemovedElements()` e
  `.getRemovedEdges()` (`@Experimental`), `DiagramNodeBase.getFQN()` (`@Internal`) → `getQualifiedName()`.
  Le interfacce Diagrams cancellano `T` a `Object` e ricevono *ciò che è sotto il mouse*: il provider è
  `DiagramProvider<PsiElement>` e ogni metodo tipato su `T` si prova con un **membro**, non solo con un nodo (1.13.1).
- **Il `kind` di un tipo non è nello stub** (0-bis 13). `classType` non è stubbato: distinguere
  `class(TBase, IStore)` richiede risoluzione, non si fa da indice; dedurlo dal prefisso `I` è vietato e
  `PascalHeritageResolver` rifiuta di classificare ciò che non prova (`UNCLASSIFIED` → freccia di dipendenza).
  Enumerare i tipi e cercarne i sottotipi (`PascalAncestorIndex`) non carica AST; **classificare** una clausola
  carica il file del soggetto e quello dell'antenato: si classifica solo ciò che si disegna. Dalla 1.32.0 lo stub
  di un `typeDecl` porta il *proprio* `kind`, non quello degli antenati.
- **Diagrams costruisce i componenti dei nodi dentro `paint()`, e dalla 2026.3 lì il R/W lock è vietato**
  (0-bis 18). `DiagramNodeContainer` nasce in `DefaultUmlRenderer.tuneNode` e da lì la piattaforma chiama
  `getIcon`, `getQualifiedName`, `getPresentableTitle`, `getNodeItems(element, builder)`, `isInCategory`,
  `getVisibilityLevel`, `getItemIcon/Name(…, builder)`. Una `ReadAction` presa lì è *riportata* e gira senza
  lock (`withLocksSoftlyProhibited`); ogni lettura di PSI, stub o indice dentro è un `SEVERE` «Plugin to blame».
  Ogni risposta si calcola in `PascalDiagramDataModel.rebuild()` e si legge da `PascalDiagramPresentation`
  (lo schema di `JavaUmlDataModel`); `PsiDiagramNode.getIdentifyingElement()` nel paint è già una read action;
  un miss si risponde live solo se `isReadAccessAllowed`. L'hover (`getNodeTooltip` da `mouseMoved`) non è
  paint ma non ha read action: `ReadAction.computeBlocking` da sé (1.44.1). Si testa su un pooled thread
  senza read action (`PascalDiagramPaintPathTest`); `withLocksProhibited` è `@Internal`.
- Un click sul diagramma che «non fa nulla»: lo stato è cambiato e nessuno ha ridisegnato →
  `builder.queryUpdate().withPresentationUpdate().withNodeSizeUpdate(node).run()` (1.15.2). Le azioni dei nodi
  sono `DiagramNodeIntentionAction` con `isUndoable = false` (altrimenti write lock e slot di undo per piegare
  una riga, 1.14.0). `HierarchyNodeDescriptor.update()` non disegna: il testo lo riempie `PascalClassGraph`
  via `CompositeAppearance`.

Verifiche d'API in `docs/VERIFICATION.md` §8; forma in `docs/ARCHITECTURE.md` «hierarchy/ e diagram/».
