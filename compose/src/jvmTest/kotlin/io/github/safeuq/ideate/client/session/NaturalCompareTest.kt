package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests for [naturalCompare], ported from IntelliJ's
 * [StringUtilTest.java][StringUtilTest.testNaturalCompareTransitivity:245],
 * [StringUtilTest.testNaturalCompareStability:269], [StringUtilTest.testNaturalCompare:276].
 *
 * IntelliJ path: `platform/util/testSrc/com/intellij/util/text/StringUtilTest.java`.
 */
class NaturalCompareTest {

  // --- Transitivity: # < 0b < " 0b" ---
  // (StringUtilTest.java:245-252)
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/378
   *
   * Test natural compare transitivity.
   */
  @Test
  fun testNaturalCompareTransitivity() {
    // # < 0b
    assertTrue(naturalCompare("#", "0b") < 0)
    // 0b < " 0b"
    assertTrue(naturalCompare("0b", " 0b") < 0)
    // non-transitive: # < " 0b"
    assertTrue(message = "non-transitive") { naturalCompare("#", " 0b") < 0 }
  }

  // --- Asymmetric comparisons ---
  // (StringUtilTest.java:269-273)
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/378
   *
   * Test natural compare stability.
   */
  @Test
  fun testNaturalCompareStability() {
    // naturalCompare(a, b) != naturalCompare(b, a)
    assertTrue(naturalCompare("01a1", "1a01") != naturalCompare("1a01", "01a1"))
    assertTrue(naturalCompare("#01A", "# 1A") != naturalCompare("# 1A", "#01A"))
    assertTrue(naturalCompare("aA", "aa") != naturalCompare("aa", "aA"))
  }

  // --- Full sort orders ---
  // (StringUtilTest.java:276-305)
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/378
   *
   * Test natural compare.
   */
  @Test
  fun testNaturalCompare() {
    var numbers = listOf("1a000001", "000001a1", "001a0001", "0001A001", "00001a01", "01a00001")
    numbers = numbers.sortedWith(compareBy { it }).sortedWith { a, b -> naturalCompare(a, b) }
    assertEquals(
      listOf("1a000001", "01a00001", "001a0001", "0001A001", "00001a01", "000001a1"),
      numbers,
    )

    var test = listOf("test011", "test10", "test10a", "test010")
    test = test.sortedWith(compareBy { it }).sortedWith { a, b -> naturalCompare(a, b) }
    assertEquals(
      listOf("test10", "test10a", "test010", "test011"),
      test,
    )

    var strings =
      listOf(
        "Test99",
        "tes0",
        "test0",
        "testing",
        "test",
        "test99",
        "test011",
        "test1",
        "test 3",
        "test2",
        "test10a",
        "test10",
        "1.2.10.5",
        "1.2.9.1",
      )
    strings = strings.sortedWith(compareBy { it }).sortedWith { a, b -> naturalCompare(a, b) }
    assertEquals(
      listOf(
        "1.2.9.1",
        "1.2.10.5",
        "tes0",
        "test",
        "test0",
        "test1",
        "test2",
        "test 3",
        "test10",
        "test10a",
        "test011",
        "Test99",
        "test99",
        "testing",
      ),
      strings,
    )

    var strings2 = listOf("t1", "t001", "T2", "T002", "T1", "t2")
    strings2 = strings2.sortedWith(compareBy { it }).sortedWith { a, b -> naturalCompare(a, b) }
    assertEquals(
      listOf("T1", "t1", "t001", "T2", "t2", "T002"),
      strings2,
    )

    assertTrue(naturalCompare("7403515080361171695", "07403515080361171694") > 0)
    assertTrue(naturalCompare("_firstField", "myField1") < 0)

    var strings3 =
      listOf(
        "C148A_InsomniaCure",
        "C148B_Escape",
        "C148C_TersePrincess",
        "C148D_BagOfMice",
        "C148E_Porcelain",
      )
    strings3 = strings3.sortedWith(compareBy { it }).sortedWith { a, b -> naturalCompare(a, b) }
    assertEquals(
      listOf(
        "C148A_InsomniaCure",
        "C148B_Escape",
        "C148C_TersePrincess",
        "C148D_BagOfMice",
        "C148E_Porcelain",
      ),
      strings3,
    )

    var l = listOf("a0002", "a0 2", "a001")
    l = l.sortedWith(compareBy { it }).sortedWith { a, b -> naturalCompare(a, b) }
    assertEquals(listOf("a0 2", "a001", "a0002"), l)
  }
}
