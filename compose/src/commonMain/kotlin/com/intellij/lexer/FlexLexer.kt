package com.intellij.lexer

import com.intellij.psi.tree.IElementType

/**
 * Stand-in for IntelliJ's class of this name, only what the client's generated Kotlin lexer uses
 * (`org.jetbrains.kotlin.lexer.KotlinTokens`, issue 480).
 */
interface FlexLexer {
  fun yybegin(state: Int)

  fun yystate(): Int

  fun getTokenStart(): Int

  fun getTokenEnd(): Int

  fun advance(): IElementType?

  fun reset(buffer: CharSequence, start: Int, end: Int, initialState: Int)
}
