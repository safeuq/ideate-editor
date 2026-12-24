package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.Layout

/**
 * Takes no room, and belongs into every window and every layer of one: without it, lists can stop
 * showing changes after the layout changed with the window's size, until they are measured for
 * another reason.
 *
 * Compose's `SnapshotStateObserver` (one per window or layer) keeps a table of what was read while
 * measuring, and drops the table when it is empty. That can happen in the middle of a measurement,
 * when a `BoxWithConstraints` swaps its whole content. Since runtime 1.13.0 `ensureMap` goes on
 * using the dropped table for the rest of that measurement, so nothing read in it is ever noticed
 * again. This node's read keeps the table from getting empty. Also in 1.13.1 and 1.14.0-alpha03;
 * MeasureReadsTest's last test tells when Compose no longer needs it.
 */
@Composable
fun KeepMeasureReads() = Layout { _, _ ->
  neverChanges.value
  layout(0, 0) {}
}

private val neverChanges = mutableStateOf(Unit)
