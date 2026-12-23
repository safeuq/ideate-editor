package com.intellij.util.containers

/**
 * Stand-in for IntelliJ's class of this name, only what the client's generated Kotlin lexer uses
 * (`org.jetbrains.kotlin.lexer.KotlinTokens`, issue 480).
 */
class Stack<T> : ArrayList<T>() {
  fun push(item: T) {
    add(item)
  }

  fun pop(): T = removeAt(lastIndex)
}
