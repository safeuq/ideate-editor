package io.github.safeuq.ideate.client.session

/**
 * The tabs' names of the open files, as `UniqueVFilePathBuilderImpl`: a file whose name another
 * open one has too gets as much of its folder as tells them apart, e.g. `a/pom.xml` and
 * `b/pom.xml`. Counted over all editor windows. A tab with a title of its own keeps it.
 *
 * They show while the project is indexed too, where IntelliJ has the plain ones (deviation D122).
 */
fun SessionState.uniqueTabNames(): Map<String, String> {
  val files = editors.filter { it.title == null }.map { it.path } + awaited
  return uniqueNames(files.filter { '/' in it }.toSet(), project.shownProject.orEmpty())
}

/**
 * What the tabs show, as the Editor Tabs page says (`getEditorTabText`): with the folder where
 * another file has the same name, and with or without the extension.
 */
fun SessionState.tabTitles(): Map<String, String> {
  val options = splitters.options
  val uniqueNames = if (options.showsDirectory) uniqueTabNames() else emptyMap()
  fun titleOf(path: String, name: String): String {
    val title = uniqueNames[path] ?: name
    if (options.showsExtension) return title
    val short = title.substringBeforeLast('.')
    return if (short.isEmpty() || short.endsWith('/')) title else short
  }
  return awaited.associateWith { titleOf(it, it.substringAfterLast('/')) } +
    editors.associate { it.path to if (it.title == null) titleOf(it.path, it.name) else it.name }
}

/** Only the files of [paths] that share their name; [root] is left out of the folders. */
internal fun uniqueNames(paths: Set<String>, root: String): Map<String, String> =
  paths
    .groupBy { it.substringAfterLast('/') }
    .values
    .filter { it.size > 1 }
    .flatMap { sameNamed ->
      val builder = UniqueNameBuilder(root.trimEnd('/'))
      sameNamed.forEach(builder::addPath)
      sameNamed.map { it to builder.shortPath(it) }
    }
    .toMap()

/**
 * IntelliJ's `UniqueNameBuilder`: a tree of the paths' parts, from the file's name up to the root.
 * The folder parts that all files below a node share are shown as one `…`.
 */
private class UniqueNameBuilder(private val root: String) {
  private class Node(val text: String, val parent: Node?) {
    val children = mutableMapOf<String, Node>()
    var nestedChildren = 0
  }

  private val rootNode = Node("", null)

  /** `/a/pom.xml` → `pom.xml`, `a`. */
  private fun partsOf(path: String) =
    path.removePrefix(root).removePrefix("/").split('/').asReversed()

  fun addPath(path: String) {
    var current = rootNode
    for (part in partsOf(path)) {
      val parent = current
      current = parent.children.getOrPut(part) { Node(part, parent) }
    }
    generateSequence(current) { it.parent }.forEach { it.nestedChildren++ }
  }

  fun shortPath(path: String): String {
    val nodes =
      partsOf(path).runningFold(rootNode) { node, part -> node.children.getValue(part) }.drop(1)
    val fileName = nodes.first()
    val branching = nodes.indexOfFirst { it.children.size != 1 }
    val top =
      nodes.drop(branching + 1).firstOrNull {
        val parent = checkNotNull(it.parent)
        it.children.size <= 1 && parent.nestedChildren - parent.children.size < 1
      } ?: nodes.last()

    val shown = mutableListOf<String>()
    var node = top
    while (node !== rootNode) {
      val isOnlyChild = { checkNotNull(node.parent).children.size == 1 }
      if (node !== fileName && node !== top && isOnlyChild()) {
        shown += "…"
        do node = checkNotNull(node.parent) while (node !== fileName && isOnlyChild())
      } else {
        shown += node.text
        node = checkNotNull(node.parent)
      }
    }
    return shown.joinToString("/")
  }
}
