package com.intellij.psi

import com.intellij.psi.tree.IElementType

/**
 * Stand-in for IntelliJ's class of this name, only what the client's generated Kotlin lexer uses
 * (`org.jetbrains.kotlin.lexer.KotlinTokens`, issue 480).
 */
object TokenType {
  @JvmField val BAD_CHARACTER = IElementType("BAD_CHARACTER")
}
