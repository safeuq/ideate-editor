package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Row 128: the Text tab toggles' mnemonics, as KeymapUtil.getShortcutsForMnemonicCode. */
@OptIn(InternalComposeUiApi::class)
class TextToggleMnemonicTest {
  private fun mnemonic(alt: Boolean, ctrl: Boolean, shift: Boolean, isMac: Boolean) =
    isTextToggleMnemonic(alt = alt, ctrl = ctrl, shift = shift, meta = false, isMac = isMac)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/235
   *
   * Off amac only alt alone toggles.
   */
  @Test
  fun offAMacOnlyAltAloneToggles() {
    assertTrue(mnemonic(alt = true, ctrl = false, shift = false, isMac = false))
    // Ctrl+Alt is AltGr on Windows: AltGr+C types ć and must not flip Match case.
    assertFalse(mnemonic(alt = true, ctrl = true, shift = false, isMac = false))
    assertFalse(mnemonic(alt = true, ctrl = false, shift = true, isMac = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/235
   *
   * On amac ctrl alt and alt toggle but not with shift.
   */
  @Test
  fun onAMacCtrlAltAndAltToggleButNotWithShift() {
    assertTrue(mnemonic(alt = true, ctrl = true, shift = false, isMac = true))
    assertTrue(mnemonic(alt = true, ctrl = false, shift = false, isMac = true))
    assertFalse(mnemonic(alt = true, ctrl = true, shift = true, isMac = true))
    assertFalse(
      isTextToggleMnemonic(alt = true, ctrl = false, shift = false, meta = true, isMac = true),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1163
   *
   * With AltGr a letter key types its character on every system. Android has AltGr as an Alt.
   */
  @Test
  fun aKeyThatTypesACharacterIsNoMnemonic() {
    fun press(codePoint: Int, ctrl: Boolean = false) =
      KeyEvent(
        Key.P,
        KeyEventType.KeyDown,
        codePoint = codePoint,
        isCtrlPressed = ctrl,
        isAltPressed = true,
      )
    assertTrue(isMnemonic(press(0), isMac = false, isAndroid = true))
    assertFalse(isMnemonic(press('þ'.code), isMac = false, isAndroid = true))
    // Windows and Linux name the plain letter with Alt, which types nothing.
    assertTrue(isMnemonic(press('p'.code), isMac = false, isAndroid = false))
    assertFalse(isMnemonic(press('þ'.code, ctrl = true), isMac = false, isAndroid = false))
  }
}
