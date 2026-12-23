package com.intellij.psi.tree

/**
 * Stand-in for IntelliJ's class of this name, only what the client's generated Kotlin lexer uses
 * (`org.jetbrains.kotlin.lexer.KotlinTokens`, issue 480).
 */
open class IElementType(private val name: String) {
  override fun toString() = name
}
