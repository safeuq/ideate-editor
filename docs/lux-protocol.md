# Lux: backend Swing dialogs over rd in JetBrains Client 263.7307.200 / IntelliJ IDEA 2026.3 backend

Researched 2026-11-17 for pending #7 (backend dialogs; intellij-backend-android `docs/pending.md`). Static analysis
only (unzip + Fernflower from the IDEA install's `plugins/java-decompiler` + community source). Nothing was started or connected.
Tags: **Seen in code** = read in a decompiled class (class and member given). **Inferred** = my conclusion.
Decompiled copies (temporary, in a session scratchpad, not kept): `dec-lux/out/` with `proto` (LuxModel and Lx* types), `frontend.split`, `backend.split`, `split` (shared Lux util), `model` (BeControl family), `bdlg` and `rdclient` (BeDialog route).

## 0. Short answers

| Question | Answer |
|---|---|
| Is Lux generic or semantic? | **Generic: a remote canvas.** Each Swing window is one `LxPanel`/`LxDialog` that carries a stream of draw operations (fill shape, draw text, draw image, clip, transform, paint changes). There is no label/button/text-field type in `LxAbstractComponent`. Text does arrive as plain strings inside `LxDrawTextCommand`, but with no widget identity. |
| Where do the model classes live? | `intellij.platform.split.protocol.jar` in `lib/` (package `com.jetbrains.rd.ide.model`), not in `intellij.rd.ide.model.generated.jar` (that jar only holds the BeControl family). |
| Which route is cheapest? | Neither is cheap, but only Lux is actually used for ordinary dialogs on a remote-dev backend. The BeDialog/BeControl route is semantic (easy to render) but **Inferred: not used for Rename/New/Delete on a split backend** (section 4). |
| Smallest plan | Bind `luxModel` and `codeWithMeUnattendedHostControlModel.session.graphicsDevices`, show `LxDialog`s as a Compose window with a `Canvas` that replays draw operations, send `LxMouseEvent`/`LxKeyEvent` back. About 12 draw commands, 5 shape types, colour and gradient paint, PNG images, state tracking (section 5). |

## 1. LuxModel shape

**Seen in code**, `LuxModel` (extends `RdExtBase`, `serializationHash = 5589913469715632981L`):

| Member | Type | Direction (Inferred from use) |
|---|---|---|
| `components` | `RdMap<Int, LxAbstractComponent>` | backend adds/removes entries (key = Lux id from `LuxHostService.register`, a counter) |
| `cleanImagesFromCache` | `RdSignal<List<Int>>` | backend tells client which cached image ids to drop |
| `eventToNonLuxifiedComponent` | `RdSignal<LxEvent>` | client sends events for windows that are not Lux windows (native frontend windows) |
| `showMainWindow` | `RdOptionalProperty<Boolean>` | client toggles the Lux "main window" (controller debug feature) |

Where it hangs: **Seen in code** `LuxModel_GeneratedKt.getLuxModel(IProtocol)` is `protocol.getOrCreateExtension(LuxModel::class)`. A root ext on the protocol, same level as `asyncActionsModel`. The client binds it with `RootExtListener<LuxModel>` for endpoint `"IDE Frontend"` (`LuxClientService$Listener`, registered in `intellij.platform.frontend.split.xml`). The backend gets the same ext through `RemoteSessionKt.getProtocol(session)` in `LuxHostConnection.getModel()`.

### Component hierarchy (all in `com.jetbrains.rd.ide.model`)

```
RdBindableBase
  LxAbstractComponent                      graphics: LxGraphics, info: LxAbstractComponentInfo (creationStack, className)
  |                                        localComponents: RdMap<LxLocalComponentId, LxLocalComponent>
  |                                        size: Prop<LxSize>, visible: Prop<Boolean>, position: Prop<LxPoint>
  |                                        cursor: Prop<LxCursor>, graphicsConfiguration: Prop<RemoteGraphicsConfigurationModel>
  |                                        events: RdSignal<LxEvent>, unprocessedKeyEvents: RdSignal<LxKeyEvent>
  |                                        requestRepaint: RdCall<Unit, Unit>
  +-- LxPanel                              layoutSource: LuxLayoutSource (Frontend|Backend), minimumSize/maximumSize/preferredSize: Prop<LxSize>
  |     |                                  inputLocation: Prop<LxRect> (IME caret box), focusableOnFrontend: Boolean
  |     +-- LxWindow                       owner: LxWindowRef, measureShowingTime, typePopup, waylandUnconstrained,
  |           |                            roundedCornerParameters: List<LxRoundedCornerParam>, focusableWindowState: Prop<Boolean>
  |           +-- LxFrame                  title: Prop<String>, resizable: Prop<Boolean>
  |                 +-- LxDialog           modality: Boolean, undecorated: Boolean
  |                                        (LxFrameInfo adds isMainWindow, projectId)
LxLocalComponent (RdBindableBase)          bounds: Prop<LxRect>, visible: Prop<Boolean>
  +-- LxLocalBeControl                     control: BeControl      <- a semantic widget embedded inside a Lux window
  +-- LxScrollPaneComponent                graphics, viewSize        <- never constructed on the 263 backend (only the model class exists)
```

There are **no** subclasses for label, button, text field, checkbox, combo box, tree, list or scroll pane. **Seen in code**: the backend only constructs `LxWindow`, `LxFrame`, `LxDialog`, `LxPanel` (`LuxFrameAdapter`, `LuxDialogAdapter`, `LuxWindowAdapter`, `LuxPanelAdapter`) and `LxLocalBeControl` (`LuxBackendLocalBeControlBinder.bind`).

`LxWindowRef` (what `owner` points at): `LxLuxWindowRef(id)`, `LxPopupWindowRef(id)`, `LxIdeFrameRef` (the main IDE frame, "use the last focused IDE window"), `LxNonLuxWindowRef` (some native window on the client).

### What carries the content: `LxGraphics`

`LxGraphics.drawOperations: RdSignal<List<LxDrawOperation>>` (backend to client). `LxDrawOperation(command: LxDrawCommand, stateChanges: List<LxStateChange>)`: the state changes apply before the command.

| `LxDrawCommand` | Fields |
|---|---|
| `LxDrawTextCommand` | `text: String, x, y, width, height: Float` (backend's measured bounds; the client stretches text to fit) |
| `LxDrawGlyphTextCommand` | `text, font: LxFont, isRtl, x, y` (`LxDrawGlyphCommand` family, also `LxDrawGlyphShapeCommand(shape)`) |
| `LxFillShapeCommand` / `LxDrawShapeCommand` | `shape: LxShape` |
| `LxDrawImageCommand` | `image: LxImage, dst: LxRect, transform: LxAffineTransform` |
| `LxCopyAreaCommand` | `source: LxRect, dx, dy` (scroll blit) |
| `LxClearStateCommand` | none |

| `LxStateChange` | Payload |
|---|---|
| `LxPaintStateChange` | `LxPaint`: `LxColorPaint(color)`, `LxGradientPaint`, `LxLinearGradientPaint(start,end)`, `LxRadialGradientPaint`, `LxTexturePaint(image, anchor)` |
| `LxFontStateChange` | `LxFont`: `LxPlainFont(name, style, size)`, `LxSubFamilyFont(+family, subFamily)` |
| `LxClipStateChange` | `LxShape` |
| `LxTransformStateChange` | `LxAffineTransform(matrix: double[])` |
| `LxStrokeStateChange` | `LxBasicStroke(width, cap, join, miterLimit, dash, dashPhase)` or `LxCustomStroke` |
| `LxCompositeStateChange` | `LxAlphaComposite(rule, alpha)` or `LxXorComposite` |
| `LxBackgroundColorStateChange` | `color` |
| `LxAliasingStateChange` | `fractionalMetrics, textAliasing` |

Shapes: `LxRectShape`, `LxRoundRectShape(+arcWidth, arcHeight)`, `LxLineShape`, `LxEllipseShape`, `LxArcShape`, `LxPolygonShape`, `LxPathShape(windingMode, elements)`, `LxQuadCurveShape`, `LxCubicCurveShape`.
Images: `LxCacheableImage(id, content, keepForDiff)`, `LxCachedImage(id)` (reference by id), `LxNonCacheableImage(content, keepForDiff)`, `LxDiffImage(x, y, content)` (partial update, registry `lux.incremental.image.coding` defaults to true). Content is `LxPngImageContent(bytes)`.

**Seen in code**: `LuxTextPipe.drawChars` (backend) emits `LxDrawTextCommand` for plain `drawString`; `LuxGraphics2D` is a `Graphics2D` implementation whose pipes (`LuxDrawPipe`, `LuxTextPipe`, `LuxDrawImagePipe`, `LuxGraphicsPipe`) queue these commands. So the backend runs real Swing paint on its own fonts and sends the result as vector commands. **Seen in code**: the client's `LuxRenderer.drawLxText` rescales the text to the `width`/`height` the backend measured (`adjustTextTransform`), so the client's font does not have to match.

Layout is done by the backend (`LuxLayoutSource.Backend` is hard-coded in `LuxDialogAdapter.Companion.create`). The client does not lay out a dialog's insides.

## 2. How the JetBrains Client renders and returns input

**Seen in code**, frontend module `intellij.platform.frontend.split.jar`, package `com.jetbrains.thinclient.lux`:

| Step | Class and member |
|---|---|
| Bind root ext | `LuxClientService$Listener.extensionCreated` creates `LuxClientService(lifetime, session, luxModel)` (skipped when headless) |
| Watch components | `LuxClientService.<init>` posts `luxModel.components.view(lifetime) { id, component -> bindComponent }` |
| Dispatch by type | `bindComponent` wraps every entry in a `LuxFrontendPanel` (a `JPanel`), then `LxDialog` -> `bindOrPostponeDialog`, `LxFrame` -> `bindFrame`, `LxWindow` -> `bindWindow`, else `bindPanel` |
| Dialog window | `LuxFrontendDialog extends LuxFrontendDialogBase extends DialogWrapper`. Modality: `model.modality ? IdeModalityType.IDE : MODELESS`. `createCenterPanel()` returns the `LuxFrontendPanel`; `createCancelAction()` and `createContentPaneBorder()` return null, so the frontend dialog has **no buttons of its own**, everything is inside the pixels |
| Parent | `unwrapLxRef(lxDialog.owner)`: `LxLuxWindowRef(id)` finds another Lux window, `LxIdeFrameRef` the last focused IDE window |
| Postponed dialogs | `shouldPostponeDialog`: non-modal dialog owned by `LxIdeFrameRef` while no project is open is held until `projectOpened` |
| Visible | `LuxFrontendWindowAdapter.subscribeVisibilityChange` advises `model.visible` and calls `setVisible`; `LuxFrontendFrameAdapter.setVisible(true)` calls `ModalUiUtilsKt.showProtocolBasedDialog` (nested modal loop that still pumps the protocol) |
| Title, resizable | `LuxFrontendFrameAdapter.init` advises `frameModel.title` and `.resizable` |
| Size | Backend publishes `preferredSize`/`minimumSize`; the frontend does `panel.setPreferredSize(fromLx(it))` so the `DialogWrapper` packs to it (`LuxFrontendPanelAdapter` init). The frontend writes its real size back into `model.size` (`LuxFrontendPanelAdapter`, "Set size") |
| Position | Frontend writes `model.position` = panel location on screen (`updatePositionForModel`); backend writes a position the frontend applies via `window.setLocation` (`LuxFrontendWindowAdapter.init`). The dialog is otherwise placed by `DialogWrapper` (centered on parent) |
| Graphics config | Frontend sets `model.graphicsConfiguration` (`RemoteGraphicsConfigurationModel`: `deviceId, bounds, defaultTransform, normalizingTransform`) |
| Painting | `LuxRenderer(lifetime, panel, model.graphics)` advises `drawOperations`, applies state changes and draws into a (volatile) bitmap; `paintComponent` blits it. Registry `lux.dialog.wait.time.ms` (50) sleeps after show "to ensure correct dialog sizing" |
| Repaint on demand | `model.requestRepaint` (`RdCall<Unit,Unit>`), `LuxFrontendPanelAdapter.forceHostToRepaint` |

### Input going back

All input goes through `LuxEventSynchronizer` (a Swing listener attached to the panel and to the dialog window). Each event is converted by `EventsKt.toLx` (module `intellij.platform.split.jar`, package `com.jetbrains.rd.platform.codeWithMe.lux.util`) and fired with `model.events.fire(event)` (`send`). Mouse-wheel events are merged by a `MergingUpdateQueue` (`lux.scrolling.merge.timespan`, default 0).

| Event | Shape (**Seen in code**) |
|---|---|
| `LxMouseEvent` | `type: Clicked/Pressed/Released/Moved/Entered/Exited/Dragged/Wheel`, `x, y` (panel-relative, or relative to the last press for Dragged), `xAbs, yAbs` (screen), `clickCount, causedByTouchEvent, button` (AWT: 1 left, 2 middle, 3 right), `popupTrigger`, `modifiers` (AWT modifier mask) |
| `LxMouseWheelEvent` | mouse fields + `scrollType, scrollAmount, wheelRotation, preciseWheelRotation` |
| `LxKeyEvent` | `type: Typed/Pressed/Released`, `keyCode` (AWT VK_ code), `keyChar`, `keyLocation`, `modifiers` |
| `LxInputMethodEvent` | `type: Text/Caret`, `text, committedCount, caretPos, selectPreviousCharacter` (IME, macOS dead keys) |
| `LxWindowEvent` | `type: Activated/Deactivated/GainedFocus/LostFocus/Closing`, `oppositeWindow: LxWindowRef?`. The client maps AWT id 202 (WINDOW_CLOSED) to `Closing` (`EventsKt.toLx`), and `windowClosing` itself does nothing |

Key detail: `LuxFrontendPanel.processKeyEvent` sends keys to the backend; the backend sends keys it did not use back in `unprocessedKeyEvents` so the client can run its own shortcuts. Typing text is `Pressed` + `Typed(keyChar)` + `Released`. Clipboard: on a paste shortcut the client first calls `FrontendCopyPasteManagerHolder.syncClipboard()` (**Seen in code**, `syncClipboardIfNeeded`), a separate clipboard channel that Ideate would also need for Ctrl+V.

### Backend receive side

**Seen in code**, `LuxComponentAdapter` advises `model.position`, `.size`, `.events`, `.visible` in `<init>`. `receiveEvent` ignores mouse events for modally blocked windows (`modalBlocked`, set by `LuxWindowPeer.setModalBlocked`), converts with `UnattendedHostEventHelper.convertLxEvent` into AWT events and dispatches on the EDT with the client's `ClientId`. `receiveSize(w, h)` resizes the Swing content pane and repaints.

## 3. Lifecycle of one dialog (Rename on a file)

### Backend wiring (Seen in code)

- `intellij.platform.backend.split.xml` registers `RemoteToolkit` as `ClientToolkit` (no client filter), `LuxHostConnection` with `client="remote" preload="true"`, and `RemoteGraphicsEnvironment` with `client="controller"`.
- `RemoteToolkit.createDialog(Dialog)` builds a `LuxDialogPeer`, so any `java.awt.Dialog` shown while a remote client's `ClientId` is current gets a Lux adapter. `LuxDialogAdapter.create` makes `LxDialog(modality = dialog.isModal(), undecorated, owner = wrapWindowToLxRef(dialog.owner), ..., layoutSource = Backend, focusableOnFrontend = true, info = LxDialogInfo(creationStack, className))`.
- `LuxHostService.register` assigns the integer id; `bindIfPossible` binds only when `LuxHostConnection.getControllerInstance()` exists **and** `getAttached()` is true; otherwise it returns and the window just waits unbound.
- `LuxHostConnection.bindAdapter` adds the model to `luxModel.components[id]` (`addUnique(map, lifetime, id, model)`) and returns a `LuxGraphicsAdapter` bound to `componentModel.graphics`.
- `shouldBindAdapter` skips `IdeFrameImpl` and windows registered with `doNotLuxifyWindow`.

### The gate you must open first (Seen in code)

`LuxHostConnection.attached` becomes true only in `RemoteGraphicsEnvironment.Companion.handleNewSession`, after `remoteControl.graphicsDevices` is set by the client. `remoteControl` is `RemoteControlSession`, which lives at `CodeWithMeUnattendedHostControlModel.session: RdProperty<RemoteControlSession>` (a root ext, `getCodeWithMeUnattendedHostControlModel(IProtocol)`). Members of `RemoteControlSession` the client fills: `graphicsDevices: Prop<List<RemoteGraphicsDeviceModel(idString, configurations: List<RemoteGraphicsConfigurationModel>, defaultConfigurationIndex)>>`, `textRenderingProperties: Prop<RemoteTextRenderingProperties(uiAntiAliasingMode, uiFractionalMetrics, editorAntiAliasingMode, editorFractionalMetrics, fontMetrics)>`, `clientOsInfo: Prop<ClientOSInfo(os, waylandToolkit, windowRoundedCorners)>`, plus `additionalFontMetrics`, `subscribeOnWindowDeactivation`, `windowDeactivated`, `closeAllPopups`.
**Inferred**: a split JetBrains Client is the backend's `CONTROLLER` client type, because every Lux class is gated by `session.isController()` and the Lux client listener is in the split frontend. `AttachConnection` also logs "Lux can not work only with single controller connection" for anything else.
**Unknown**: whether Ideate already publishes `RemoteControlSession`. If not, Lux dialogs will never be bound, and the dialog stays unbound on the backend.

### Order of events for a modal Rename (Inferred from the classes above; not recorded)

1. Client sends `RdCallActionRequest` for `RenameElement`; the backend EDT runs the action and builds a `DialogWrapper`.
2. `DialogWrapper.show()` makes a Swing `JDialog`; `RemoteToolkit.createDialog` creates `LuxDialogPeer`; `LuxHostService.register` allocates id N.
3. `LuxDialogPeer.setVisible` -> `LuxWindowPeer.setVisible` first sends position and size, then the adapter's `bindTo` adds `components[N] = LxDialog(modality=true, owner=LxIdeFrameRef)`.
4. Backend sets `title`, `resizable`, `preferredSize`, `minimumSize`, `visible=true`, and starts sending `graphics.drawOperations` batches (first one is the full dialog; later ones repaint caret, focus, hover).
5. Client creates a modal window of that size, sets `size`, `position`, `graphicsConfiguration`, and replays operations.
6. The user types: client sends `LxKeyEvent`s (and clicks `LxMouseEvent`s) on `components[N].events`; backend turns them into AWT events; the text field changes and the caret and text are redrawn as new operations.
7. OK click: `LxMouseEvent` Pressed/Released at the OK button's pixel, backend `DialogWrapper.doOKAction` runs, disposes the JDialog, `LuxWindowPeer.dispose`, the adapter lifetime ends and `components[N]` is removed (or `visible=false`). The client window closes when the map entry goes away (`bindWindow` registers `lifetime.onTermination { window.dispose() }`; the frontend dialog does `close(0)` on lifetime end in `LuxFrontendDialogBase`).
8. The rename (a PSI write command) then runs on the backend and results arrive through the normal project view / documents channels.

Release of the backend EDT: **Inferred**. The modal Swing dialog is dismissed on the backend by the backend's own `DialogWrapper` code when OK/Cancel/Esc arrives as an AWT event. The client never sends an explicit "result".
How the client knows it is modal: **Seen in code** `LxDialog.modality`.

### If the client never shows it

**Seen in code**: nothing times it out. `LuxHostService.bindIfPossible` just returns when no attached controller exists; there is no timer or fallback in the Lux classes. **Inferred**: the backend modal loop (`DialogWrapper.show` pumping `LaterInvocator`) keeps waiting, which blocks that action. Only Esc/OK events or the client disconnecting end it. This matches the earlier note that greying the action out is safer than running it blind.

## 4. The older route: BeDialog and BeControl

### Model (intellij.rd.ide.model.generated.jar, package `com.jetbrains.ide.model.uiautomation`)

`UIAutomationInteractionModel` (root ext, `protocol.uiAutomationInteractionModel`): `activeToolWindows: RdList<BeToolWindow>`, `activeDialogs: RdList<BeDialog>`, `modalCWMDialogs: RdList<BeDialog>`, `hintCollection`, `activePopups: RdMap<Int, BeAbstractPopup>`, `beBalloons`, `contextMenu: Prop<BeActionMenu>`, `currentPopup`.

`BeDialog extends BeControlWithValidation`: `projectId, content: Prop<BeControl>, modality (DialogModality.MODAL), title, size, minSize, maxSize, isResizable, margin, eventLog, layoutPersistenceMode, controlBox, style (SIMPLE|THEMED), validationBehavior, result: Prop<DialogResult> (OK, CANCEL, CLOSE, NONE), acceptButton, cancelButton, helpButton, buttons: Prop<List<BeAbstractButton>>, extraFooterContent, notification, activated, deactivated, loaded, resize`.

**BeControl is a semantic widget tree.** `BeControl extends ProtoViewModel`: `enabled, controlId, uniqueId, dataId, focusable, tooltip, focus (signal), visible`. Concrete types (all **Seen in code**): `BeLabel(text)`, `BeDslLabel(text, linkClicked)`, `BeTextBox`/`BePasswordTextBox`/`BeComboBox` (extend `BeControlWithEditableText: text, placeholder, leftActions, rightActions` and validation), `BeTextArea(text)`, `BeCheckbox(description, property, isThreeState)`, `BeRadioButton`, `BeButton(action)`/`BeAbstractButton(content, style)`, `BeLink`, `BeGroupBox`, `BeGrid`/`BeGridLayoutPanel`/`BeMigLayout`, `BeSpacer`, `BeSeparator`, `BeTabbedControl`, `BeTreeGrid`, `BeHtmlViewer`, `BeValidationLabel`, `BeEditor*`, toolbars and menus. The reply path is the property itself (`text`, `property`, `selectedIndex` are `RdProperty`, writable from the client) plus `BeControlWithEvents.eventLog` (`BeEvent(type, hierarchyControlId, source, data)`, `BeKeyEvent`). The client side is `BeDialogHostProtocolComponent` and `BeDialogWrapper` (`intellij.rd.client.jar`, `com.jetbrains.rdclient.ui.bindableUi`).

### Who produces BeDialog in 263 (Seen in code, `intellij.platform.backend.split.jar`)

`BackendDialogWrapperPeerFactory` replaces `DialogWrapperPeerFactory`. In every `createPeer` overload:

```
if (ClientId.isCurrentlyUnderLocalId() || AppMode.isRemoteDevHost())  -> super.createPeer(...)      // normal Swing peer
else                                                                    -> RdDialogWrapperPeer(session, rdProjectId, wrapper, modality)   // BeDialog
```

`HostDialogsRegistry.show` (used by `RdDialogWrapperPeer`) converts the dialog with `DialogConverter.tryGetDialogModel`; for modal dialogs with a non-controller session it either clicks OK silently, cancels, refuses, or pushes `RdModalDialogStep(DialogComponentId(controlId))` and adds the dialog to `modalCWMDialogs`; otherwise it adds to `activeDialogs` and spins `IdeEventQueue.flushQueue()` until `actionCallback` completes (removal from `activeDialogs` completes it). Per-dialog-class handlers come from the extension `com.intellij.rdserver.modalDialogAction` (`RdModalDialogAction`, e.g. `MemberChooserModalAction`).

**Inferred**: `AppMode.isRemoteDevHost` is true for the remote-dev-server backend (source: `AppMode.isRemoteDevHost = knownCommand.isRemoteDevHost`, `platform/core-api/src/com/intellij/idea/AppMode.java`), so on a split backend ordinary `DialogWrapper`s take the first branch, the normal Swing peer, and end up in Lux through `RemoteToolkit`. The `RdDialogWrapperPeer`/BeDialog route is the Code With Me guest path. So **Rename, New file, Delete confirmation are almost certainly Lux pixels on your backend**, not BeDialog. Not verified at run time; this one fact decides the plan, so it should be the first thing to record.

### Where BeControl still shows up inside Lux

`lux.localComponents` defaults to `beControls`. **Seen in code**: `LuxBackendLocalBeControlBinder.accept` swaps in an `LxLocalBeControl(toBeModel(component))` only for (a) components flagged `RemoteTransferUIManager.setWellBeControlizable` (the only caller in 263 is `SplitComponentId`), (b) `ConsoleViewImpl`, (c) `EditorComponentImpl` **only when neither the window nor an ancestor is modal** and not inside a scroll pane or diff, (d) JCEF browser panels. So a modal Rename dialog contains no `LxLocalBeControl`: even its name field (an `EditorTextField`) is painted as pixels. Non-modal Lux windows with editors or consoles will have local BeControls (this is where Find Usages options is a registry exception, `lux.localComponents.becontrolizationException = findUsages,cmake-console`).

## 5. Minimal plan for Ideate

### Which route first

Lux. The BeDialog route is easier to render but, per section 4, is not what a remote-dev backend produces for common dialogs. Supporting it first would leave Rename/New/Delete still greyed out.

### Messages to bind

| # | Model / call | What Ideate does |
|---|---|---|
| 1 | `protocol.codeWithMeUnattendedHostControlModel.session` (`RemoteControlSession`) | Set `graphicsDevices` (one `RemoteGraphicsDeviceModel` with one `RemoteGraphicsConfigurationModel`: bounds of the phone window, `defaultTransform`/`normalizingTransform` as identity or the density scale), `clientOsInfo`, `textRenderingProperties`. This attaches Lux on the backend. Check first whether Ideate already sets it. |
| 2 | `protocol.luxModel.components` (`RdMap<Int, LxAbstractComponent>`) `view` | On add: if `LxDialog` (or `LxWindow` with `typePopup` for dropdown popups later), open a Compose dialog. On remove: close it. Ignore `LxFrame` with `isMainWindow`, and `LxPanel` for now. |
| 3 | `component.title`, `.resizable`, `.visible`, `.preferredSize`, `.minimumSize`, `.position`, `.cursor` | title bar text; show/hide; dialog size from `preferredSize` |
| 4 | `component.size`, `.position`, `.graphicsConfiguration` (client writes) | write the canvas size in backend pixels as soon as the dialog opens; write a position; write graphics config |
| 5 | `component.graphics.drawOperations` | decode and replay (below) |
| 6 | `luxModel.cleanImagesFromCache` | drop cached images |
| 7 | `component.events` (client writes) | send mouse and keys (below) |
| 8 | `component.unprocessedKeyEvents`, `component.requestRepaint` | optional; call `requestRepaint` once after open if the first frame is missing |
| 9 | `clipboard` sync for paste | separate channel, skip for the first version |

### Smallest renderer

Keep a state object per component: paint (colour), font, clip, transform, stroke, composite. For each `LxDrawOperation` apply `stateChanges`, then run the command.

- Commands for Rename/New file/Delete confirmation: `LxFillShapeCommand`, `LxDrawShapeCommand`, `LxDrawTextCommand`, `LxDrawGlyphTextCommand` (or `LxDrawGlyphShapeCommand` as a path), `LxDrawImageCommand` (icons: `LxCacheableImage`/`LxCachedImage`/`LxNonCacheableImage`/`LxDiffImage` with PNG), `LxCopyAreaCommand`, `LxClearStateCommand`.
- State changes: paint (colour plus linear gradient), font (`LxPlainFont`), clip (rect), transform, stroke (`LxBasicStroke` width and dash), composite (alpha), and text aliasing (can be ignored).
- Shapes: rect, round rect, line, ellipse, path (covers polygon/arc/curves if you convert them to a path). Rounded buttons and focus rings are round rects.
- Text: draw `text` at `(x, y)` (baseline) with font size, then scale horizontally to the given `width`.
- Mouse: map Compose pointer to `LxMouseEvent` (Moved, Pressed, Released, Clicked with `clickCount=1`, button 1, `modifiers=0`). For touch, send Moved before Pressed so the backend sees hover on the button.
- Keys: hardware keys map to AWT VK_ codes (Enter=10, Esc=27, Tab=9, Backspace=8, arrows 37-40, Ctrl-A etc. via modifiers). Soft-keyboard text: send `LxKeyEvent` Pressed+Typed+Released per character (`keyCode` unknown for most characters is allowed as `VK_UNDEFINED=0`, **Inferred**; verify).
- Close: send `LxWindowEvent(Closing)` when the user closes the Compose dialog, and also fire Esc.

Types you can skip: gradients beyond linear, `LxTexturePaint`, `LxXorComposite`, `LxCustomStroke`, `LxCustomCursor`, `LxInputMethodEvent` (until non-ASCII input), `LxLocalBeControl`, popups, `LxFrame`.

### Cost and risks

- Roughly: ~40 rd types to register (the generated model already exists in the jar you load), one Compose `Canvas` renderer (a few hundred lines), event mapping. The renderer is the bulk. Cheaper than a full widget layer because no layout code is needed.
- Fallback that is much cheaper but weaker: **Inferred** a "text only" mode that ignores shapes and only draws `LxDrawTextCommand` strings over a plain background. It would show labels and the typed name but not buttons; clicks still work if you also keep the pixel coordinates, so you would have to draw at least fills and strokes. Not recommended beyond a spike.

### What cannot be known without a recorded live session

1. Whether Rename, New > Java Class and Delete really arrive as `LxDialog` (and not `BeDialog` or the split "SplitComponent" path). Record `luxModel.components` and `uiAutomationInteractionModel.activeDialogs/modalCWMDialogs` during one run.
2. Whether the backend needs `RemoteControlSession.graphicsDevices` from Ideate before it binds, and which values (scale, bounds) give a correctly sized dialog.
3. Real operation sequence and size: first batch, caret blink rate, hover redraws, whether `size` must be written before the first draw batch.
4. Whether closing the client window sends `LxWindowEvent(Closing)` and whether the backend then cancels the dialog, or whether only Esc/key events do.
5. Which `keyCode` values the backend needs for typed characters (for example whether `Typed` alone fills a text field).
6. What happens to the backend EDT if the client disconnects mid-dialog (no code path found; likely the dialog is disposed with the session lifetime, `LuxHostConnection.getLifetime`).
7. Clipboard sync (`FrontendCopyPasteManagerHolder`) for paste into the name field.
8. Whether the UI thread on the backend needs focus events (`LxWindowEvent GainedFocus`) before key events are accepted; `LuxFrontendDialog` sends them automatically from Swing window focus, a Compose client must send them itself (**Inferred**).

## Key files

- Models: `/Users/safeuq/Applications/IntelliJ IDEA.app/Contents/lib/intellij.platform.split.protocol.jar` (`LuxModel`, `Lx*`, `RemoteControlSession`, `RemoteGraphics*Model`); `lib/intellij.rd.ide.model.generated.jar` (`BeDialog`, `BeControl*`, `UIAutomationInteractionModel`).
- Frontend: `plugins/remdev-plugin/lib/modules/intellij.platform.frontend.split.jar` -> `com.jetbrains.thinclient.lux.*` (`LuxClientService`, `LuxEventSynchronizer`, `swing/LuxFrontendDialog*`, `adapter/LuxFrontend*Adapter`, `rendering/LuxRenderer`).
- Shared event conversion: `plugins/remdev-plugin/lib/modules/intellij.platform.split.jar` -> `com.jetbrains.rd.platform.codeWithMe.lux.util.EventsKt`.
- Backend: `plugins/remdev-plugin/lib/modules/intellij.platform.backend.split.jar` -> `com.jetbrains.rdserver.lux.*` (`toolkit/RemoteToolkit`, `services/LuxHostService`, `services/LuxHostConnection`, `adapter/Lux*Adapter`, `awt/graphics/RemoteGraphicsEnvironment`, `awt/pipe/*`, `local/LuxBackendLocalBeControlBinder`) and `com.jetbrains.rdserver.ui.dialogs.*` (BeDialog route).
- Decompiled output: `/private/tmp/claude-501/-Users-safeuq-Files-XFlow-Claude/9a9f1a88-f9f2-49ac-8e20-09842dfad5e9/scratchpad/dec-lux/out/`.

## 6. Recording spike (2026-11-17)

A throwaway desktop build attached Lux and logged everything for Rename on `smoke.iml` (isolated Mac backend,
263.7307.200). The build wasn't kept; this is what it showed.

**Attach.** Setting `codeWithMeUnattendedHostControlModel.session.graphicsDevices` to one device was enough:
`RemoteGraphicsDeviceModel("ideate", [RemoteGraphicsConfigurationModel("ideate", LxRect(0, 0, 1200, 800),
identity, identity)], 0)` with identity = `LxAffineTransform([1, 0, 0, 1, 0, 0])`. The backend creates the
session; the client fills it once it appears.

**Timeline of one Rename** (ms after the dialog appeared):

| ms | What |
|---|---|
| −500 | `RdCallActionRequest(RenameElement)` sent (the item is greyed in the menu; the spike called it) |
| 0 | `luxModel.components[2] = LxDialog`, `modality = true`, `layoutSource = Backend`, info `className = "MyDialog"` |
| 0–4 | `title = "Rename"`, `position = (333, 257)`, `preferredSize = 358 × 254`. The spike wrote `size` = preferred size, a position and `graphicsConfiguration` back |
| 82–164 | `visible = true`; the first full frame: 57 operations (42 fill shape, 9 draw text, 5 draw image, 1 draw shape) and the same 57 again a few times |
| ~170 | small updates (2–8 operations) |
| 2 000 | spike sent `LxWindowEvent(Activated)`, `LxWindowEvent(GainedFocus)` (opposite window null) |
| 2 080 → | from then on a caret repaint every 500 ms (5 operations, texts `smoke`, `.iml`). **Before the focus events there was none: the client must send them** |
| 3 600 | `LxKeyEvent(Pressed, 88, 'x', 1, 0)`, `(Typed, 0, 'x', 0, 0)`, `(Released, 88, 'x', 1, 0)`; next frame draws `x`, `.iml`. The name was selected without its extension, as in IntelliJ, and typing replaced it |
| 5 600 | Escape as `LxKeyEvent(Pressed, 27, '\u001b', 1, 0)` + `Released` |
| 5 654 | `visible = false`, then the map entry was removed: the backend closed its dialog itself (no rename happened) |

**What the operations carry** (first frame, `LxDrawOperation(command, stateChanges)`):

- Colors are IntelliJ theme keys with fallbacks, not RGB: `LxColorPaint(NamedColor("Panel.background"))`,
  `LxGradientPaint(NamedColor("Button.default.startBackground", fallback "Button.darcula.defaultStartColor"
  → RgbaColor(56, 79, 107)), …)`. The client resolves them from its theme, so Ideate resolves them from the
  Islands Dark keys in `ui/theme` (with the `RgbaColor` fallback when a key is unknown).
- Fonts by name: `LxPlainFont("Inter", style 0, size 13)`.
- Text with its box: `LxDrawTextCommand("Rename file 'smoke.iml' and its usages to:", x = 0, y = 13, width = 255.0,
  height = 15.7)`, also "Refactor", "Preview", "Cancel", "Scope:", "Search in comments and strings",
  "Search for references".
- Shapes: `LxRectShape`, `LxRoundRectShape(arcWidth = 8)` for buttons; each operation usually brings its own
  `LxTransformStateChange` (component offset) and `LxClipStateChange`.
- Images: `LxCacheableImage` (data, sent once) and `LxCachedImage` (a reference to one sent before).

**Answered** (section 5's list): 1 Rename arrives as `LxDialog`; 2 `graphicsDevices` is needed and one plain
device works; 3 the order above, and writing `size` right away is accepted; 5 Pressed/Typed/Released with AWT
codes types into the field; 8 focus events are needed (no caret before them). **Still open:** 4 closing the
window (`LxWindowEvent(Closing)`), 6 a disconnect mid-dialog, 7 clipboard paste, and New/Delete dialogs (same
route expected).

## 7. The painter (2026-11-17)

`ui/lux/LuxPainter.kt` replays `drawOperations` onto a bitmap; `ui/lux/LuxImages.kt` keeps the images. The dialog
window, the attach and the events are the UI session's (`session/LuxDialogs.kt`, `ui/lux/LuxDialogView.kt`).

**Contract.** `LuxPainter(images, fonts, fontFamilyResolver, density)`, one per dialog, on the UI thread:
`paint(canvas, scale, operations)` draws one batch onto the dialog's bitmap, which is backend pixels × `scale`.
`LuxImages()`, one per session: `remove(ids)` for `cleanImagesFromCache`, thread-safe. PNGs are decoded by the
platform's `pngDecoder` (set at startup: Skia on the desktop, `BitmapFactory` on Android).

**Semantics, from the JetBrains Client's `LuxRenderer` and `LuxGraphicsState` (decompiled):**

- **State.** Each operation's state changes apply, then its command draws. The state lasts across batches
  until `LxClearStateCommand`, which resets it. The starting paint is yellow (`JBColor.YELLOW`), so a missing
  paint shows.
- **Transform.** `LxTransformStateChange` replaces the whole transform (`setTransform`); the matrix is AWT's flat
  order `m00 m10 m01 m11 m02 m12`.
- **Clip.** `LxClipStateChange` is in device space (the client maps it back through the inverse transform), so
  a later transform doesn't move it. A null shape removes the clip.
- **Text.** `LxDrawTextCommand(text, x, y, width, height)`: drawn at the baseline `y`. The client's default
  `lux.fonts.transform.bounds=shrink` scales text down only when it measures wider than the backend's box;
  Ideate does the same sideways, with 0.3 px of slack.
  - Fonts: a name with "Mono" in it uses `fonts.editor`, anything else `fonts.ui`.
  - AWT style bits: 1 bold, 2 italic. A sub-family (`SemiBold`, `Medium`, …) refines the weight.
- **Images.** `LxDrawImageCommand(image, dst, transform)`: the command's transform is added, then the image is
  drawn scaled into `dst`.
  - `LxCacheableImage` stores by id, `LxCachedImage` reads.
  - `keepForDiff` keeps the image as the dialog's diff base. `LxDiffImage(x, y, content)` copies the base with
    the content replacing pixels at (x, y), and becomes the new base (`ImageDiff.applyTo`).
- **Shapes and paints.**
  - Shapes: rect, round rect (AWT arcs are diameters), ellipse, line, arc (`Arc2D.OPEN`, angles negated for
    Compose), polygon, path (segment types 0–4, `WIND_EVEN_ODD` = 0), quad and cubic curves.
  - `LxGradientPaint` becomes a two-color linear gradient (cyclic = mirror), `LxLinearGradientPaint` a
    multi-stop one.
  - Stroke: width, cap, join, miter, dash. `LxAlphaComposite` gives alpha and the blend mode by AWT rule.
- **Colors.**
  - `NamedColor(name, fallback)` resolves through `ui/theme/ThemeKeys.kt`: the keys Islands Dark sets, then its
    `ui."*"` wildcard by suffix (`Panel.background` → `*.background` = tool-window-bg `#191A1C`), then down the
    fallback chain.
  - `RgbaColor` is used as is; `DualColor` gives its dark color.
  - All the keys of the recorded Rename frame resolve this way (`Button.default.startBackground` → `#3871E1`,
    `Component.borderColor` → `#40434A`, `Label.foreground` → `#D1D3D9`, …).

**Not drawn**, one `[lux] not drawn: …` line each:
- `LxCopyAreaCommand`: it needs the backing bitmap, which a `Canvas` doesn't expose. Lux uses it to scroll; the
  recorded Rename frames had none.
- `LxRadialGradientPaint`, `LxTexturePaint`, `LxXorComposite`, `LxCustomStroke`.
- A linear gradient's own transform.
- `LxBackgroundColorStateChange` (Lux sends clears as fills) and `LxAliasingStateChange` (text is always
  antialiased) are read and ignored.

**Checked.**
- `desktop/src/test/…/LuxPainterTest.kt` (6 pixel tests):
  - a default button's gradient from its theme key, under a transform at scale 2;
  - a device-space clip that a later transform doesn't move;
  - text shrunk into the backend's box;
  - an unknown key's fallback;
  - clear state;
  - an image cached, reused by id and removed.
- `CLIENT_GALLERY=<out.png>` also writes `<out>-lux.png`: a Rename dialog from hand-made operations with the
  recorded texts, text boxes, keys and button geometry (`desktop/…/LuxGallerySample.kt`).

## 8. Ideate shows backend dialogs (2026-11-17)

`session/LuxDialogs.kt` and `ui/lux/LuxDialogView.kt`, on the painter from section 7.

- **Attach:** once the backend creates `codeWithMeUnattendedHostControlModel.session`, Ideate sets
  `graphicsDevices` to one 1920 × 1200 screen at scale 1, so a backend pixel is a dp.
- **Which windows:** every `LxDialog`, and every `LxWindow` that isn't a frame (popups; none seen yet, see
  New below).
  - On the first `preferredSize`, Ideate writes `size` back, then a position and
    `graphicsConfiguration`.
  - On `visible = true` it sends `LxWindowEvent(Activated)` and `(GainedFocus)`. Without them there's
    no caret and no typing.
- **The window:** a Compose `Dialog` with IntelliJ's title row (left out for popups and for undecorated
  dialogs such as IntelliJ's alerts, which paint their own title) over the backend's content.
  - The content is a bitmap at screen density that the painter replays batches into, in order, on
    the UI thread.
  - A dialog wider than the screen is scaled down to fit, and the input is scaled back, but never below
    0.75 (`LEAST_FIT`, about 10 dp text). Past that a finger pans the content sideways; the title row
    stays put. Examples on a phone with 395 dp of room: Rename (358 dp) 1, IntelliJ's alert (440 dp)
    0.9, a Rename of a class with a 128-letter name (1175 dp) 0.75.
    - Why dialogs get that wide: IntelliJ doesn't wrap some messages. `RefactoringMessageDialog`
      (Refactoring's "Error", e.g. "File …/jackson-databind-2.22.0.jar!/…/HandlerInstantiator.class is
      located in a read-only container") and `RenameDialog`'s "Rename class '…' and its usages to:" are
      plain `JLabel`s. `DialogWrapperPeerImpl` only trims the dialog to the screen
      (`ScreenUtil.fitToScreen`), so a long path makes it 1920 dp, the screen Ideate reports. Reporting
      the phone's own width instead would only cut the text off at the phone's edge. IntelliJ's
      alerts (`AlertMessagesManager`) do wrap, at 450 px.
    - A pan doesn't click: once the content scrolls under the finger, Ideate drags the press off the
      window to (-10000, -10000) and releases it there, as dragging off a Swing button before letting
      go does. An `Exited` alone doesn't disarm the button, since it reaches the window, not the
      button. Mouse drags don't pan; they stay the backend's (text selection).
    - The pointer input sits outside the canvas that is rebuilt when the soft keyboard comes or goes.
      Before, pressing a checkbox while the name field had the focus rebuilt the canvas
      mid-gesture, and the release from the new canvas ticked the checkbox.
- **Input:**
  - Pointer: `LxMouseEvent` Moved / Pressed / Released / Clicked, button 1, with
    `BUTTON1_DOWN_MASK` while pressed and the click count. A finger sends Moved before Pressed, so
    the button under it is hovered first.
  - Hardware keys: AWT key codes plus Typed for characters; a shortcut held with Ctrl or ⌘ types
    nothing.
  - The soft keyboard goes through `EditorTextTarget` (`LocalEditorTextInput`): each character as a
    key stroke, Select all as Ctrl/⌘+A.
  - Back, or a click outside a non-modal one, sends `LxWindowEvent(Closing)` and Escape. The backend
    closes its own dialog, and the window goes when `components` drops it.
- **Un-greyed:** the dialog actions in `ActionMenus` (Rename, Delete, Reformat Code, Optimize Imports,
  Module Settings, …). Still greyed: what opens a popup, frame or tool window (Find Usages, Find/Replace
  in Files, Show History, Compare, Go To, Analyze, Run). New is un-greyed in section 10.

**New ▸ File, Java Class, …** don't use Lux. Their name popup arrives as
`uiAutomationInteractionModel.activePopups[1] = BeAbstractPopup`, the semantic BeControl popup route, and
`NewFile` returns at once (the popup isn't modal). Ideate shows them since section 10.

**Tested** against the isolated Mac backend:

| Where | Dialog | Result |
|---|---|---|
| desktop | Rename on `smoke.iml` | drawn like IntelliJ's; typing `tested` gave `tested.iml`; a click on Cancel closed it, nothing renamed |
| desktop | Delete on `.idea` (alert) | drawn; Escape cancelled, `.idea` kept |
| emulator | Rename on `smoke.iml` | drawn at density; Gboard typing `xy` gave `xy.iml`; a tap on Cancel closed it |
| emulator | Safe Delete on `smoke.iml` | drawn; Back closed it, the file kept |

Not done yet: none of these. Popups are in section 9; paste and the soft keyboard are in section 11.

## 9. A dialog's own popups (2026-11-17)

Tested with Rename on the class `Other` (Project tree, long press, Rename…) on the emulator against the
isolated backend. Its Scope combo opens a list window.

| What arrives | Value |
| --- | --- |
| The dialog | `LxDialog`, owner `LxIdeFrameRef`, `position` (282, 242), 459 × 283 |
| The Scope list | `LxWindow` (`HeavyWeightWindow`), `typePopup = true`, owner `LxNonLuxWindowRef`, `position` (290, 467), 423 × 268, `focusableWindowState = true` |

The backend places windows on the screen Ideate reported. The list's offset from the dialog, here (8, 225),
puts it just under the combo. JetBrains Client does the same: `LuxFrontendWindowAdapter` moves each window to
its `position`, and `unwrapLxRef` gives a `LxNonLuxWindowRef` popup the focused window as parent.

Three things kept a tap on a list item from doing anything, found one at a time with the backend's trace log
(`-Didea.log.trace.categories=#com.jetbrains.rdserver.lux.util.UnattendedHostEventHelper`):

1. **`xAbs` / `yAbs`** were the window-local point. They are now the window's `position` plus the point, e.g.
   (50, 165) in the list is (340, 632) on the screen.
2. **No `Entered`.** A finger has no hover, so the backend got `Pressed` in a window the pointer had never
   entered, and Swing ignored it. A mouse (`adb shell input mouse`) sends `Entered` first, and its drag worked.
   A touch press now sends `Entered` first, and `Exited` after the release.
3. **One move is not a move.** IntelliJ's list popups take the first `MOUSE_MOVED` only as a start
   (`ListPopupImpl.isMouseMoved` records `myLastMouseLocation`), so the item under the finger was never
   selected, and the release picked nothing. A touch press now sends two moves, 1 px apart along the row, e.g.
   (52, 140) then (53, 140).

The backend trace for a tap on "Open Files" after the change:
`MOUSE_ENTERED (53,140)`, `MOUSE_MOVED (52,140)`, `MOUSE_MOVED (53,140)`, `MOUSE_PRESSED`, `MOUSE_RELEASED`,
`MOUSE_CLICKED`, `MOUSE_EXITED`, then Scope reads "Open Files".

**How Ideate shows a popup:** over the top dialog, inside its window, as a Compose `Popup` at the backend's
offset from the dialog, scaled like the dialog. A popup with no dialog open still gets a window of its own.
A popup gets no `Activated` / `GainedFocus` (a real OS leaves the focus with the dialog, so the combo keeps
handling keys; Down moved the list's selection that way) and opens no soft keyboard. Back or a tap outside
sends it `Closing` and Escape.

Checked on the emulator: the list opens under the combo; a tap on "Open Files" sets Scope to it; Cancel
still closes the dialog and nothing is renamed.

## 10. Backend BeControl popups: New ▸ File and Directory (2026-11-17)

New ▸ File, Directory and the other name popups now show (`session/BackendPopups.kt`, `ui/popup/BackendPopupView.kt`), and New is no longer greyed. One popup arrives like this (recorded with New ▸ File on `empty/`):

```
activePopups[1] = BeAbstractPopup(
  title   = BeLabel("New File"),
  content = DefaultPopupContent(BeStyleControl(margin bottom 8 →
              BeBehaviorControl(behavior = [BeShortcutListener(["pressed ENTER"])] →
                BeTextBox(text = "", placeholder = "Name")))),
  settings = (isFocused = true, closeOnEnter = false, cancelKeyEnabled = true, cancelOnClickOutside = true, modality = MODAL),
  context  = BePopupPositionActiveWindow(position = TOP))
```

| Step | Client does (as JetBrains Client's `PopupViewControl`) |
|---|---|
| `loaded` fires | read the tree then: the Enter listener is added between the popup appearing and `loaded` (reading on add found `behavior = []`) |
| typing | `BeTextBox.text.set(...)` on every change |
| Enter | fire each `pressed ENTER` listener's `reaction` with `BeEmptyData()`; the backend creates the file and sets `result = CLOSE` |
| Escape, Back, a tap outside | `result = CANCEL`, then `CLOSE` |

**The "already exists" hint is a second popup with Lux inside.** Enter on a name that exists opens `activePopups[2]` with `isFocused = false` and content `BeneluxView(luxId = 10)`: a BeControl that only names an `LxPanel` the backend paints. JetBrains Client hosts it in `BeneluxViewControl` (`intellij.platform.frontend.split.jar`, `com.jetbrains.thinclient.unattendedHost`). The panel draws only after the client does the same handshake as for a Lux window:

| Panel property | Set to |
|---|---|
| `graphicsConfiguration` | Ideate's one screen (`LuxDialogs.CONFIGURATION`) |
| `position` | `(0, 0)` |
| `visible` | `true` |
| `size` | each `preferredSize` the backend sends, e.g. `291 × 25`, even though `layoutSource` is `Backend` (the client sets it unconditionally) |

Its colors are `ValidationTooltip.errorBackground` / `errorBorderColor`, which `ThemeKeys` now resolves as Islands Dark does (`#56272B` / `#80383E`; without them the painter used the light fallback, a pale pink). Ideate shows the hint under the name popup, and cancelling the name popup cancels the hint too (the backend doesn't close it on its own).

**New ▸ Java Class** wraps the name field in a `BeGrid` (its `items` are `BeGridElement(content)`), next to a `BeTreeGrid` listing the kinds (Class, Interface, Enum, …). Ideate shows both. Each kind is a `BeTreeGridLine` under the grid's `fakeRoot`, made of `BeStyleControl` → `BeGrid` [`BeIcon(expui/nodes/class.svg)`, `BeLabel("Class")`], with an `isSelected` property (Class starts selected).

**Chooser popups** (`PopupChooserBuilder`, e.g. Go To ▸ Test's "Choose Test for **Main** (0 found)") are a `DefaultPopupContent` whose only item is a `BeTreeGrid`, with `closeOnEnter = true` and no `BeShortcutListener` for Enter. Choosing a row is the row's `isSelected = true`, then what Enter sends: `accept` and `result = OK`. As in `PopupChooserBuilder.mouseReleased`, a click chooses at the mouse release, in lists that allow several selected rows too; with Shift, Ctrl or Meta held it only selects. The kinds under New ▸ Java Class's name field are only selected by a click (`NewItemWithTemplatesPopupPanel`).

| Input | What happens |
|---|---|
| Up / Down (also Ctrl+P / Ctrl+N) in the name field | the name field has `BeShortcutListener`s for `pressed UP` and `pressed DOWN`; Ideate fires them and the backend moves `isSelected` |
| a tap on a kind | Ideate sets that line's `isSelected` to true and the others' to false |
| Enter | the name field's Enter listener creates the selected kind |

Tested: Down moved the selection from Class to Interface; a tap on Enum, then `Kind` and Enter, created `src/Kind.java` with `public enum Kind`.

**Tested** on the emulator against the isolated Mac backend: New ▸ File `notes.txt` and New ▸ Directory `docs` in `empty/` created both; a second `notes.txt` showed "A file with the name 'notes.txt' already exists"; one Back (after the keyboard closed) cancelled both popups. The field takes focus, so the soft keyboard opens.

## 11. Paste and the soft keyboard in a dialog (2026-11-17)

**The soft keyboard opens only for a text field.** The backend reports where the focused text field's caret
is in `LxPanel.inputLocation` (an `LxRect`), and null when the focus isn't on text. JetBrains Client turns
input methods on and off with it (`LuxEventSynchronizer`: `panel.enableInputMethods(it != null)`). Ideate
connects the Android keyboard while it's set, and disconnects it when it goes back to null.

| Dialog | `inputLocation` | Keyboard |
| --- | --- | --- |
| Rename (name field focused) | set | shown (`mInputShown=true`) |
| Reformat Files (checkboxes only) | null | not shown (`mInputShown=false`); before, every dialog opened it |

**Pasted text goes in as one input method commit**, as JetBrains Client sends an input method's text:
`LxInputMethodEvent(Text, text, committedCount = text.length, caretPos = null, false)`. Before, it was typed
key by key, so a newline pressed Enter and a long text took one key stroke per character. The paste
shortcut (⌘V on a Mac, Ctrl+V elsewhere) and the keyboard's Paste read the device's clipboard. So a backend
on another machine (Termux, SSH) pastes what the device copied, not its own clipboard. JetBrains Client
syncs its clipboard to the backend on Ctrl+V instead (`syncClipboardIfNeeded`); a commit needs no clipboard
model.

Checked on the emulator with a test build whose paste text was fixed to `pasted⇥Text 123`, so neither
clipboard was touched (the Mac's is shared with the emulator). Ctrl+V in Rename's name field: the backend
got the one `LxInputMethodEvent` with all 15 characters. The field replaced the selected `Other` with
`pastedText 123` (it drops the tab) and showed its own "not a valid identifier" check.

## 12. A dialog's size follows every preferred size (2026-11-19)

The decompiler's licence dialog ("JetBrains Decompiler - …String.class") showed 555 × 158 with its buttons
cut off. The backend's log for that dialog:

```
DialogWrapper - The size of the dialog 'JetBrains Decompiler - …String.class' has changed after showing,
set width = 555, height = 158, now width = 555, height = 389, resetting it back
```

Ideate wrote `size` back only for the first `preferredSize` and drew the dialog at `size`. JetBrains Client
(`LuxFrontendPanelAdapter`, [Seen code]) handles every `preferredSize`: `panel.setPreferredSize`, then, for a
window, `pack()`, `ScreenUtil.fitToScreen` and `setBounds`; the resized panel writes its size back
(`updateSizeForModel`). It never takes its window size from `size`. Ideate now does the same: each
`preferredSize` sets the drawn width and height and is written back as `size`; `size` from the backend no
longer resizes the dialog.

Checked 2026-11-19 on the Mac backend: ⌘-click on `greeting.length()` opened the licence dialog in full,
text and the three buttons (Decide later, Decline and disable, Accept). The backend logged the same
"has changed after showing … 158 … 389" warning; Ideate first showed 555 × 158 and grew it to 389 on the next
`preferredSize`. "Decide later" closed it and `String.class` opened; no setting was saved.

How the decompiler asks ([Seen code], `IdeaDecompiler.LegalBurden`, a `FileEditorManagerListener.Before`):
`beforeFileOpened` returns early when its `showNotice` is false (true at every backend start), when the file
isn't a `.class`, when `decompiler.legal.notice.accepted` is set (saved only by Accept), or when the file's
decompiler isn't `IdeaDecompiler`. Answers: Accept saves the setting, "Decline and disable" disables the
plugin, "Decide later" saves nothing, so it asks again on the next `.class` open.

The test backend's settings folder (`scratchpad/mac-backend`) stopped calling any `beforeFileOpened` after
its restart at 18:40 on 2026-11-18, right after the first licence dialog: its log has the line for every
open before (e.g. `beforeFileOpened Main.java`), none after, while "Opening remote editor" still appears.
Same JVM options and plugins. A backend with empty config, system, log and plugins folders (only
`options/jdk.table.xml` copied, so the project's JDK resolves) calls it again. Cause in the old folder not
found; use a fresh folder when a test needs the decompiler's question.

## Addendum (2026-11-21): popups with no dialog open are windows of their own

**Cause of the blinking popups.** Hovering a button in a backend-painted panel (e.g. Rerun in the Run
window's toolbar) makes the backend open its tooltip as an `LxWindow` that is not an `LxDialog`
(`typePopup = true`, `focusableWindowState = true`, owner `LxIdeFrameRef`, position `LxPoint(431, 594)` in
window dp, 127 × 34, text "Rerun 'Main' ⌘R"). Ideate showed it in a Compose `Dialog`, which covers the
whole window. The panel under the still mouse got a pointer exit, Ideate sent `LxMouseEvent Exited`, the
backend hid the tooltip, the panel got `Entered` again and the backend showed a new tooltip about 0.5 s
later. This repeated about every 0.75 s (log: `Exited 15:54:05.021`, popup hidden `15:54:05.178`,
`Entered 15:54:05.214`, popup shown `15:54:05.730`).

**What JetBrains Client does** (`com.jetbrains.thinclient.lux.swing.LuxFrontendWindow` and
`LuxFrontendWindowAdapter`, `intellij.platform.frontend.split.jar`):

| Part | JetBrains Client |
|---|---|
| Window | a `JWindow` of the popup's own size, `Type.POPUP`, at `model.position` |
| Show / hide | follows `model.visible`, `toFront()` on show |
| Focus | `setFocusableWindowState(model.focusableWindowState)` |
| Outside click | does not close the popup |
| `LxWindowEvent` | `GainedFocus`, `LostFocus`, `Closed` only from real AWT window focus events |

So the popup never covers the panel and the hover stays on the panel.

**The fix.** A popup with no non-popup dialog open (`LuxOwnerlessPopup` in `LuxDialogView.kt`) is shown with
`AppPopup` at its backend position (window dp from the window's top left, as `LuxDialogs` is at the root of
the client screen). On the desktop `WindowPopupHost` gives it its own small borderless popup window.
- `focusable` is the backend's `focusableWindowState` (`LuxDialog.focusableWindowState`), for every popup. A
  popup over a dialog (`LuxPopup`, Rename's Scope list) follows the same rule.
- A focusable owner-less popup gets `LxWindowEvent(Activated)` and `(GainedFocus)` when it shows, as AWT
  does for a window on show. Sending them does not close the tooltip (checked live).
- No close on an outside click, as in JetBrains Client. A focusable popup closes when its window loses the
  focus (`closeWindow`: Closing and Escape, from `WindowPopupHost`'s `windowLostFocus`); a non-focusable
  popup gets `onDismissRequest = null` and the backend closes it (a tooltip when the mouse leaves).
- Note: Compose's in-window `Popup` (`WindowLayerPopupHost`, Android and the test harness) does call
  `onDismissRequest` on an outside click, also when it is not focusable (checked with a throwaway test);
  `WindowPopupHost` does not. A focusable popup in the in-window host also blocks hover under it, so the
  tooltip loop still shows there; the hover check needs a real window.

**Checked live** (`LuxPopupLiveTest`, `smoke` project on a git repo, backend port 5992): Git ▸ Branches is a
focusable popup (`inputLocation` stays null: its search is a speed search on the list, no caret), typing
"two" filters it to `feature-two`, and a click outside closes it. The Run toolbar's ⋮ menu is not a Lux
popup but a backend list popup (`BackendPopups`).

## Addendum (2026-11-22): screen scale and blurry images

**Why Lux icons are blurry on a Retina Mac.** Ideate reports one screen at scale 1 (`LuxDialogs.CONFIGURATION`: both transforms identity), so the backend sends every image as a 1x PNG and the 2x screen stretches it. JetBrains Client reports its real AWT screen instead (`ThinClientUnattendedHostControlHostKt.toModel(GraphicsConfiguration)`): id, bounds, `getDefaultTransform()` (scale 2 on Retina) and `getNormalizingTransform()`.

**Why simply reporting scale 2 is not enough.** Tried live on the Mac (`gradle-smoke`, Run window of the `hello` task): with both transforms at `[2, 0, 0, 2, 0, 0]` the Run toolbar's icons (Rerun, Run, Stop, the eye) came out twice their size and overlapped the tree. The backend's transforms then include the screen scale: `LxTransformStateChange` replaces the whole transform (AWT `setTransform`), as it does in a Graphics2D whose base transform is the 2x default transform. `LuxPainter.paint` scales the canvas by the density first, so the 2x counts twice.

**The fix (2026-11-22).** Ideate now reports the real scale, as JetBrains Client does: `luxScreenScale` (`ui/lux/LuxImages.kt`) is set at startup from the default screen's `defaultTransform` on the desktop (2 on a Retina Mac) and from `displayMetrics.density` on Android, and `LuxDialogs.CONFIGURATION` sends it as both transforms. `LuxPainter.paint` scales the canvas by `density / luxScreenScale` instead of `density`, so the backend's transforms carry the scale and its images are drawn at full resolution. Component bounds, positions and events stay in backend pixels (dp), as AWT keeps them in user space, so input and layout are unchanged. Checked on the Mac at 2x: the Run toolbar icons are sharp and the normal size, the Rename dialog looks the same as before (its shapes and text were already vector drawing), and clicks land on the right controls. A window moved to a screen of another density keeps the scale reported at startup; the factor `density / luxScreenScale` keeps the size right, only the sharpness differs. Not yet checked on Android (fractional densities such as 2.625).

## Addendum (2026-11-23): dialogs fit the phone screen

**What was wrong.** Ideate always reported a 1920 × 1200 screen (`LuxDialogs.CONFIGURATION`, and the same screen in `graphicsDevices`), so on a phone the backend laid dialogs out for a desktop, and Ideate wrote every preferred size back as the window size with no limit.

**What JetBrains Client does** (`LuxFrontendPanelAdapter`, in `intellij.platform.frontend.split.jar`): on each `preferredSize` it sets the Swing panel's preferred size, packs the window, calls `ScreenUtil.fitToScreen(bounds)` (move onto the screen, then crop to it) and writes the panel's real size back to `size`. On the backend, `LuxComponentAdapter.receiveSize` calls `Window.setSize`, `validate` and `repaint`, so the dialog is laid out again at that size.

**The fix.** Every Lux window now uses the same rule:

| | Before | Now |
|---|---|---|
| Reported screen (`luxScreenSize`) | 1920 × 1200 everywhere | Android: the app's screen in dp (e.g. 393 × 785 on a Pixel 3a); desktop: 1920 × 1200 |
| Size written back | `preferredSize` | `LuxDialogs.fitToScreen(preferredSize)`: each side cropped to the screen |
| Size drawn | `preferredSize` | the fitted size, but never below the window's `minimumSize` |

- `LuxDialogs` reports the screen (`graphicsConfiguration`) before it writes any size, and fits again when `preferredSize` or `minimumSize` changes. `BackendPopups` (a Lux panel in a popup) and `LuxPanelHost` crop the same way.
- Why never below the minimum: AWT's `Window.setSize` won't make a window smaller than its minimum size, so the backend keeps laying it out at the minimum. Drawing it smaller would cut off its right part with nothing to pan to.

**Dialogs opened after the client connects** fit the phone on the backend side too: the backend picks a new window's screen from the client's `graphicsDevices` (`LuxComponentAdapter.guessInitialGraphicsConfiguration` → `IdeGraphicsEnvironment.findGraphicsConfigurationFor`), `DialogWrapper.fitToScreen` fits the window to that screen, and `DialogWrapperPeerImpl.MyDialog.validate` caps the window's minimum size at it.

**Dialogs opened before any client connects stay wide.** Example: "Trust and Open Project", which remote-dev-server shows when it opens the project at startup. With no client, the backend's screen is `HeadlessDummyGraphicsEnvironment`'s fixed 1024 × 768 (there is no setting for it). The dialog was packed there with a minimum of 637 × 201. `MyDialog.validate` caps the minimum again only when the root pane's own minimum changes (`myLastMinimumSize`), and a new screen doesn't change it. So the client can't shrink it (checked on the Pixel 3a emulator: preferred 637 × 201, minimum 637 × 201). Ideate draws it at 637 dp, scaled to 0.75 and pannable (`dialogFit`), as before.

ponytail: the screen is reported once per connection; a rotation is not re-sent.

## Addendum (2026-11-23): a dialog that is cut off turns the phone sideways

For a dialog the client can't shrink (the startup trust dialog above), Ideate now turns the screen to landscape while the dialog is open and turns it back when it closes.

| Dialog on a 393 × 785 dp phone | Width | At the least scale (0.75) | Room on the short side (393 − 16) | Turns? |
|---|---|---|---|---|
| Rename | 358 dp | 269 dp | 377 dp | no |
| Trust and Open Project | 637 dp | 478 dp | 377 dp | yes; fits whole in landscape (769 dp) |

- `LuxDialogWindow` (not popups) calls `LocalLandscapeRequest.current(clipped(shortSide − 16, width))`. The test uses the screen's short side, so the answer stays the same after turning and the screen doesn't go back and forth.
- Android (`EditorActivity.kt`, `LandscapeRequest`): the first request saves `requestedOrientation` and sets `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`; when the last request leaves (the dialog closes), the saved value comes back. It does nothing on a device without `FEATURE_SCREEN_LANDSCAPE`, in a split screen (`isInMultiWindowMode`: Android ignores the request there), or when the screen is already landscape. The activities handle orientation changes themselves (`configChanges`), so turning keeps the session. Desktop: nothing.
- Checked on the Pixel 3a emulator with auto-rotate off: the trust dialog for a new folder turned the screen; all three buttons showed (Trust Project had been entirely off screen in portrait); Trust Project closed it and the screen went back to portrait.

## Addendum (2026-11-24): named colors resolve from JetBrains Client's own UIManager table

User report: a selected toggle in a Lux toolbar (the console's Soft-Wrap) showed as a light square. Measured on the emulator: (207,207,207) on a (25,26,28) toolbar.

**Cause.** Lux sends theme colors by name with IntelliJ's fallback, e.g. `NamedColor("ActionButton.pressedBackground", RgbaColor(207,207,207))`, which is `JBUI.CurrentTheme.ActionButton.pressedBackground()` = `JBColor.namedColor(key, Gray.xCF)`. The client resolves the name. Ideate's `ThemeKeys` was a hand-kept list without that key, so it drew the fallback. The backend itself was fine: probed in-process, it is Islands Dark and returns `#29FFFFFF`.

**What JetBrains Client does** (263.7307.200, `intellij.rd.platform.jar`, checked in the bytecode):
1. `ColorHostKt.toColor(AbstractColor)` sends a `NamedColor` to `ColorHost.getColor(NamedColor)`.
2. That returns `JBColor.namedColor(name, toColor(fallback))`, or `JBColor.namedColor(name)` when there is no fallback. `namedColorCache` only keeps those objects.
3. `JBColor.calculateColorOrNull` looks the key up in this order:
   - `UIManager.getColor(key)`;
   - otherwise the theme's `"*"` map: the first suffix, in map order, that the key ends with (plain `endsWith`, no dot);
   - otherwise the fallback. With no fallback the result is transparent (`Gray.TRANSPARENT`).

**Change.** Ideate now follows those same steps over the client's real table:

| Piece | What it is |
|---|---|
| `IslandsDarkUiColors.kt` | generated: 1,603 `key → ARGB` entries and 29 `"*"` suffixes in map order, dumped from a running JetBrains Client 263.7307.200 with Islands Dark |
| `ThemeKeys.color(key)` | `named[key] ?: first wildcard suffix the key ends with`; null lets the caller take the fallback |
| `resolveLuxColor` | a `NamedColor` without a fallback is now transparent, as in JBColor (it was `Color.Gray`) |

The table comes from the client, not the backend. Their Swing base defaults differ in 224 lines, for example `Button.shadow` is `44000000` in the client and `FFB8CFE5` in the backend. The `"*"` map is the same in both.

Checked on the emulator (Run window, Gradle `tasks`, Soft-Wrap on): the button went from (207,207,207) to (62,63,65), which is `#29FFFFFF` over (25,26,28).

**Regenerating** (after a JetBrains Client update; tools in `tools/ui-colors/`):
1. Start JetBrains Client with Islands Dark joined to any backend. A fresh join link is needed, because Ideate uses up a link's token when it joins.
2. Dump its table:
   ```
   javac -d out tools/ui-colors/UiColorsDump.java tools/ui-colors/Attach.java
   jar cfm dump.jar <(printf 'Agent-Class: UiColorsDump\n') -C out UiColorsDump.class
   java -cp out Attach <client pid> dump.jar colors.tsv
   ```
   An agent class already loaded into the target JVM is reused, so rename the class to load a changed one.
3. Generate the Kotlin file:
   ```
   java tools/ui-colors/GenerateUiColors.java colors.tsv compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/theme/IslandsDarkUiColors.kt <build>
   ```
   The table is split into string constants of at most 30 KB each, because a class-file constant holds at most 65,535 bytes.

## Addendum (2026-11-24): the Build/Run console–tree divider is 1 dp in Borders.color

Request (user, via the runtime session): the line was 1 device pixel. It is now 1 dp.
- **Width:** `OnePixelSplitter` calls `setDividerWidth(1)` unscaled. That is 1 Swing pixel, which is 1 pt (2 device px) on a Mac and 1 dp here, the same width as the editor's gutter line.
- **Colour:** `OnePixelDivider` paints `BACKGROUND = JBColor.border()`, which is `namedColor("Borders.color", …)`. It doesn't read `OnePixelDivider.background`, although both are #26282C in Islands Dark. The colour now comes from `ThemeKeys.color("Borders.color")`, as IntelliJ's code reads it.

Emulator (2.75 px per dp): the line went from 1 row (y 1436) to 3 rows (y 1434–1436) of (38,40,44).

## Addendum (2026-11-30): one table per theme, from one client (row 51)

`tools/ui-colors/tables/*.tsv` holds one table per theme that JetBrains Client 263.7307.200 lists in Theme ▾: `islands-dark`, `islands-light`, `islands-darcula`, `high-contrast`, `dark`, `light`, `light-with-light-header`, `darcula`. They were made on 2026-11-30 inside one scratch client with `tools/ui-colors/ThemeDumpAll.java`: it is built and attached as `UiColorsDump` is (above), with `Agent-Class: ThemeDumpAll`, and its argument names each theme and its output file, e.g. `Islands Darcula=/tmp/islands-darcula.tsv;Darcula=/tmp/darcula.tsv`. For each one it calls `QuickChangeLookAndFeel.switchLafAndUpdateUI` and then writes the table as `UiColorsDump` does.

The Kotlin files come from these tables; the fourth argument is the `val` name:
```
java tools/ui-colors/GenerateUiColors.java tools/ui-colors/tables/islands-darcula.tsv compose/src/commonMain/kotlin/io/github/safeuq/ideate/client/ui/theme/IslandsDarculaUiColors.kt 263.7307.200 ISLANDS_DARCULA
```
`IslandsDarkUiColors.kt`, `IslandsLightUiColors.kt` and `IslandsDarculaUiColors.kt` are all generated from this dump (the dark and light files came out the same as before). The five other tables wait for the non-Islands layout (phase B of `docs/plans/welcome-theme-keymap.md`).

## Addendum (2026-12-23, 13:53 IST): the soft keyboard over panels and dialogs (issues 554, 555)

**A pane lost the focus when its text field got it.** When `inputLocation` comes, Ideate connects the soft keyboard. It did so by building the panel's canvas anew, and only dialogs took the focus back. So in a Settings page or a tool window the first tap showed a caret but no keyboard, and typed keys went nowhere until a second tap. Now the canvas stays and only the keyboard's modifier comes and goes.

**A dialog gets the room the keyboard leaves.** Android moves a dialog's window over the keyboard but keeps its height, and tells it nothing about the keyboard. `KeyboardAwareDialog` (android) asks for a window over the whole screen (`decorFitsSystemWindows = false`) and keeps the content clear of the bars and the keyboard. Common code reaches it through `LocalDialog`; on desktop that is Compose's own `Dialog`.

What happens to the content on a phone 807 dp high with about 480 left:

| Content | While the keyboard is open |
| --- | --- |
| Ideate's own dialog | gets lower; its buttons stay, the part between scrolls |
| Backend dialog | keeps its size; Ideate scrolls it, to the caret first. Its buttons are in the backend's picture, so they may need a drag |
| Panel (Settings page, tool window) with the focus in a text field | the backend is told the height from before, and Ideate scrolls the panel to the caret. Made lower, the backend would lay it out again but not scroll to the field |

The backend is told the panel's scrolled place, so its popups open next to their fields.

Seen on a Redmi (Android 15, Gboard): Code Editing's "Autoreparse delay" and the "Working directory" of a new run configuration. Not checked: a sideways phone with the keyboard open.

## Addendum (2026-12-23, 14:00 IST): letter gaps on Android (issue 561)

The painter measures text at the backend's size (13 px) and the canvas enlarges it. On Android a text style has
`TextMotion.Static` unless it says otherwise: letters sit on whole pixels, here pixels of the small size, so the enlarging
makes the gaps uneven. `LuxPainter.textStyle` now asks for `TextMotion.Animated` (positions between pixels, no hinting).

Measured on an emulator (density 2.75, font size setting 1), Settings > Code Editing, gaps between the letters of
"Matched" and "brace" in pixels:

| | Matched | brace |
|---|---|---|
| Before | 7, 3, 4, 4, 6, 5 | 5, 4, 4, 3 |
| Now | 5, 4, 4, 5, 5, 4 | 5, 2, 5, 4 |

The desktop has no such setting: the pixels of a text at scales 1, 1.5 and 2 are the same with both.

## Addendum (2026-12-23, 14:05 IST): panels follow Android's font size setting (issue 561, D38)

One factor, `luxFactor` in `LuxScreen.kt`: the size of 13 sp divided by that of 13 dp. 1 on the desktop. It isn't the
setting itself, since from Android 14 on large text grows less than small text.

Example, a phone of 360 × 720 dp at density 2:

| Setting | Factor | Screen told to the backend | Scale told | 13 px text |
|---|---|---|---|---|
| 90 % | 0.9 | 400 × 800 | 1.8 | 11.7 dp |
| 100 % | 1 | 360 × 720 | 2 | 13 dp |
| 150 % | 1.5 | 240 × 480 | 3 | 19.5 dp |

- The images come at the scale told, so they stay sharp.
- `luxDensity` gives the density in which 1 dp is a backend pixel. `LuxSurface` and the stacked Build window's button rows
  are composed in it, so drawing, bounds and pointer positions change together. What Ideate draws inside a panel (console,
  build tree, commit message) keeps the normal density and is only placed by the factor.
- Places in the window change units where they go to the backend (`toBackendPixels`: a click on a button that opens a
  popup) and where they come back (`BackendPopups.anchorOf`, `pointAnchor`, `showBackendMenu`). Everything between is dp.
- Android starts the activities over for a new font size. Each one's `onCreate` calls `setLuxScreen`; on a new scale every
  component gets its `graphicsConfiguration` again.
- Unchanged: a status bar widget's click still sends window pixels, not dp.

## Addendum (2026-12-23, 14:15 IST): the image a change is made to (issue 565)

The last `keepForDiff` image belongs to the panel (`LuxDialog.diffBase`), no longer to its `LuxPainter`. Turning a phone
on a Settings page, or a new font size, makes a new painter; the backend doesn't send the whole image again. Example: Code
Editing's two radio buttons were gone after turning, with `[lux] not drawn: diff image without a base` in the log.

## Addendum (2026-12-23, 14:38 IST): popups while a dialog is open on Android (issues 564, 575, 576)

On Android a dialog is a window over the activity's, so a popup opened from the main window is under it. Example: the list
of a combo on Settings > Editor > Code Editing opened behind the Settings window and could not be used. `popupsInDialog`
(`LuxDialogView.kt`) names the window that draws the backend's popups:

| Open | The backend's popup windows (a combo's list) | `BackendPopups` and the backend's menu |
|---|---|---|
| a backend dialog | `LuxPopup` in that dialog | `BackendOverlays` in that dialog |
| Settings | `LuxPopup` in the page (`LuxPaneView`'s `popups`) | `BackendOverlays` in the Settings window |
| neither, or the desktop | `LuxOwnerlessPopup` | `BackendOverlays` over the screen |

The places the backend gives count from the window's top left, and a dialog's window covers the screen, so
`Modifier.overWindow` lays `BackendOverlays` out from there. Ideate's own combos and menus need nothing: they are composed
inside the dialog they belong to.

A choice in such a list is a press in the popup, not on the page. `RecheckAfterPopups` checks the page again when a popup or
a dialog over it opens or closes, so Apply gets enabled (IntelliJ: `ConfigurableEditor.isPopupOverEditor`).

## Addendum (2026-12-24, 15:51 IST): issue 695, characters of a hardware keyboard

`LuxKeyboard.key` dropped every key without an entry in its key code table, so `: ; ' " [ ] { }` never reached a
backend dialog (`462:23` arrived as `46223`). A key that types a character is now always sent:

| Key | Pressed (code, char, modifiers) | Typed (char, modifiers) |
|---|---|---|
| `:` US, ⇧+; | 59, `:`, shift | `:`, shift |
| `:` German, ⇧+. | 46, `:`, shift | `:`, shift |
| `ö` German, no code known | 0, `ö`, none | `ö`, none |
| `[` German, AltGr+8 | 56, `[`, ctrl+alt | `[`, none |
| `[` German Mac, ⌥5 | 53, `[`, alt | `[`, none |
| Alt+O, a button's shortcut | 79, `o`, alt | `o`, alt |

The typed event of an AltGr or ⌥ character carries no Alt or Ctrl: a Swing field ignores a character typed with Alt
alone. An Alt letter or digit (a–z, 0–9) stays a shortcut. Seen on macOS (`462:23`) and on the Redmi, whose key
events came from `input keycombination` with a shift state (`9:5[]';{"`); the German rows are from
`LuxPaneFocusTest` only.

## 2026-12-24 15:58 IST: a dialog under another one lost its picture (issue 694)

The backend paints a dialog whole once, when it opens, and then sends only the parts that change. So the client has to keep the picture for as long as the dialog is open.

`LuxDialogs` called the window of the top dialog in one place and those of the dialogs below in another. When a second dialog opened or closed, Compose took the first one for a new window, with an empty picture. Example: Conflicts, then Resolve Manually, then Save and Close: only the rows that changed were there. There is one call now.

## Addendum (2026-12-24 21:27 IST): the backend's frames (issue 697)

A window IntelliJ opens as a frame of its own (`WindowWrapper.Mode.FRAME`, a merge window for example) comes as an `LxFrame` in `luxModel.components`, like a dialog. Its `LxFrameInfo` says what it is:

| Frame | `isMainWindow` | `projectId` | Ideate |
|---|---|---|---|
| the backend's own main window | true | set | not shown, as before |
| its welcome screen | false | null | not shown, one line in the log |
| a merge window | false | the project's id | shown as a dialog that isn't modal |

The first two rows are from the code (`LuxFrameAdapter.create`), the third was seen live. JetBrains Client shows a frame as a dialog too: `LuxClientService.bindFrame` makes a `LuxFrontendFrame` with `IdeModalityType.MODELESS`. Before this, `LuxDialogs` dropped every `LxFrame`.

## Addendum (2026-12-24, 21:44 IST): clicks without a connection (issue 753)

rd keeps what is sent while the connection is down and delivers it after the reconnect. A test on the fake backend showed it for the mouse too: three clicks made on a dialog meanwhile all ran afterwards.

`PanelMouse` now decides, for every dialog, popup and panel the backend paints:

| Event | The backend gets |
|---|---|
| a press without a connection, its release and its click | nothing, also when the release comes after the reconnect |
| a release without a connection, its press was sent before | the release at -10000, -10000, outside the window, so the button is up and nothing runs |
| the click after that release | nothing |
| moves, the pointer entering, the wheel, without a connection | nothing |
| the pointer leaving | it is sent, so nothing stays highlighted |
| keys | everything, as before: lost text is worse |

JetBrains Client sends it all (`LuxEventSynchronizer.send`), so this is deviation D78. Not tried live.

## Addendum (2026-12-25, 00:16 IST): a finger scrolls the backend's texts (issue 698)

A finger's press on a painted panel is held back until it is clear what it is. This replaces what is said above about sending the press at once and turning a drag into wheel notches.

| The finger | The backend gets |
|---|---|
| lifts without moving | the press, the release and the click |
| stays still for a long press | a right click at that point, so the context menu opens; it doesn't start a selection |
| moves more than 8 dp from a text | touch wheel events in pixels, up, down and sideways, all at the point it started on |
| moves from a divider | the press and a mouse drag, at once |
| moves from anything else, e.g. a scroll bar's thumb | the press and a mouse drag, 200 ms after the touch |

The backend's mouse pointer shape (`LxPanel.cursor`) tells which it is: the text pointer, a custom shape or a resize arrow.

IntelliJ's side is `TouchScroll` (`platform-api`, `ui/scroll`): begin is 2, update 3 and end 4, and an update moves by its rotation in pixels. At the end `FlingManager` lets the text glide by the last update's pixels times 40 (`idea.inertial.touch.fling.multiplier`) if they are 3 or more. A slow drag of 100 pixels therefore went on for about 735. Ideate now sends one more update when the finger lifts: its speed in pixels for a sixtieth of a second, or, below 3, one pixel forth and one back, so nothing glides.

Checked on a tablet, in IntelliJ's merge window about 413 dp wide:

- Slow swipes up and down move the text as far as the finger, and a swipe of 200 pixels in 150 ms moves it 200. The three texts scroll together.
- A swipe sideways scrolls sideways. The scroll bar's thumb can be dragged. A long press opens the context menu.
- The keyboard stays closed on swipes and on the thumb, and opens on a tap in the editable text.

Not seen there: the glide after a fast swipe. The swipes were made with `adb`, whose last move came 137 ms before the lift, so the finger counted as standing still; only a test covers it. A divider and a slider weren't tried by finger.

Line numbers and lists show the plain arrow, as a thumb does, so they don't scroll by finger yet (issue 780). The keyboard also opens on a tap on the line numbers (issue 782).

## Addendum (2026-12-25, 00:47 IST): lists and line numbers scroll by finger, the keyboard after a tap on text (issues 780, 782)

A finger's drag in a painted panel scrolls whatever is under it, in dialogs as in tool windows. It
drags only a divider (the pointer's shape says it) and a painted thumb. The backend has the plain
arrow over a thumb as over a list or the line numbers, and nothing else in the protocol tells them
apart, so `LuxHandles` knows thumbs by their painting. Measured in the merge window of Resolve
Manually, in the backend's pixels:

| painted | shape | size | opacity |
| --- | --- | --- | --- |
| scroll bar's thumb (Mac) | `LxRoundRectShape`, filled | 7 × 162, in a bar 14 wide | 140 of 255 |
| scroll bar's thumb (elsewhere, from `ScrollBarPainter`) | rectangle | up to 14 wide | see-through |
| slider's thumb (from `DarculaSliderUI.paintThumb`) | `LxPathShape`, filled | about 14 × 20 | opaque |
| caret, separators | path or rectangle | 1 to 2 wide | opaque |

An opaque fill over the whole visible part of a thumb removes it: its control was painted again.

Known limits: a control with a handle of its own, e.g. the color picker's field, scrolls under a drag,
and a tap sets it. If a theme paints its thumbs in another shape or size, a drag on them scrolls as
well; nothing is pressed or changed by it.

The backend reports a caret (`inputLocation`) after a click on the line numbers as well. The soft
keyboard opens only after a tap where the pointer is the text one, which is known up to 200 ms after
the press. It also stays closed, once closed with Back, on a tap beside the text. One exception: a
dialog that opens with a text field in focus (e.g. a new name) opens the keyboard by itself, as
Ideate's own dialogs do. A tool window's panel never does.

## Addendum 2026-12-25 04:18 IST: a zoomed dialog shrinks further (issue 814)

The least scale of a dialog wider than the screen, 0.75, is meant for Zoom IDE at 100 %. At a larger zoom it is divided
by the zoom (`leastFit`), so the text is never smaller than about 10 dp of the device, and never needlessly larger while
the dialog is cut off. Example: Go to Line in a window 413 dp wide. At 150 % the window has 275 zoomed dp; at 0.75 the
dialog didn't fit and lost its OK button, now it may shrink to 0.5. Below 100 % the least scale stays 0.75.

## Addendum 2026-12-25 07:12 IST: the drawing state belongs to the panel (issue 839)

The backend compares every command with the state of the one before (`LuxGraphicsAdapter.lastGraphicsState`) and sends
only what differs. That state lasts as long as the panel, and so does the one in JetBrains Client's `LuxRenderer`. Ideate
kept it in the painter, which is new each time a panel is shown again. Settings > Appearance & Behavior > System
Settings, another page, and back: the whole frame that Ideate asks for then started without a paint, so its background
was the starting paint, yellow. The first visit was right.

Now paint, clip, transform, font, stroke and composite are in `LuxDialog.graphicsState`, beside `diffBase` and `handles`,
for panels, dialogs and popups. A clip left from the last drawing doesn't cut the new frame: the backend compares with
the same clip, and sends a change if the frame needs another one.

Seen on the desktop, dark theme: System Settings and Notifications come back right. Not looked at: Android, tool windows
and popups by themselves; they use the same painter and state.

## Addendum 2026-12-25 08:00 IST: the keys a page has no use for (issue 846)

A page the backend paints gets every key first. `LuxContentPaneWrapper.processKeyBinding` sits around the page's content; a
key that reaches it was used by nothing inside, and `LuxComponentAdapter.receiveEvent` sends it back in
`LxPanel.unprocessedKeyEvents`. JetBrains Client (`LuxEventSynchronizer.attachPanel`) then runs it through its own key
bindings, where the dialog's Escape and default button are.

Ideate didn't listen to that signal, so Escape and Enter were lost while the focus was in such a Settings page. Now
`LuxPanelHost` hands these keys on (`LuxDialog.unusedKeys`), and the Settings window takes two of them:

| Key sent back | What happens |
|---|---|
| Escape, with a text in the search field | the field is emptied (`SettingsEditor.cancel`) |
| Escape otherwise | the window closes as with Cancel |
| Enter | the default button, OK |

The first row holds wherever the focus is in the window, as in IntelliJ. JetBrains Client's order is read from its code,
not tried. Tool windows the backend paints don't use the keys sent back yet.

## Addendum (2026-12-25, 10:14 IST): a popup is laid out no higher than Ideate's window (issue 865)

The backend takes a smaller size for a popup it paints, the same way as for a dialog: the client writes
`LxPanel.size`, the backend lays its window out at that size, and its own list scrolls. There are two kinds:

| Popup | Example | Where Ideate writes the size |
|---|---|---|
| a window of its own, `LxWindow` in `luxModel.components` | Run/Debug Configurations, "Add New Configuration" (252 × 539) | `LuxDialogs`, `fit()` |
| a panel in a `BeAbstractPopup` | Settings > Live Templates, "+" (180 × 63) | `PopupLux.fit()` |

JetBrains Client fits both to the screen (`ScreenUtil.fitToScreen`), as its popups are windows on that screen. On
the desktop Ideate tells the backend a screen of 1920 × 1200, but draws these popups inside its own window, so the
window's height is the limit there. Before, 539 dp in a window 480 dp high lost its lower 59 dp and the last row
could not be reached.

Seen live on the desktop with "Add New Configuration":

| Window | Size told | Result |
|---|---|---|
| 1300 × 480 | 252 × 480 | scrolls to its last row, "utPLSQL Test" |
| 850 × 390, as a phone held sideways | 252 × 390 | the same |
| 1300 × 800, made higher while the list is open | 252 × 539 | whole, and under its "+" again |

The "+" list of Live Templates was laid out again at 48 dp in a window 48 dp high. Not limited: a popup that is a
desktop window of its own (`LuxOwnerlessPopup`), which may reach over the main window. Not looked at on Android.

## Addendum 2026-12-25 11:03 IST: no move for a still mouse (issue 873)

Compose repeats a move at the same place when something under the still pointer changes. AWT sends a move only when the mouse
moved, so IntelliJ takes ours for a new one: `HelpTooltip.mouseMoved` shows a button's tooltip again. Example, Settings > Editor >
Live Templates, a click on "+" with the pointer left there. Ideate sent this, times in ms after the click:

| Time | Event | Place |
|---|---|---|
| 0 | Pressed, Released, Clicked | 30,64 |
| 245, 257, 802 | Moved | 30,64 |

What followed, against JetBrains Client 263.7307.200 on the same page:

| Step | JetBrains Client | Ideate before | Ideate now |
|---|---|---|---|
| hover "+" | tooltip "Add" | the same | the same |
| click it, pointer still | only the list | the list, 0.55 s later the tooltip over its first row | only the list |
| Escape then | not tried | closes the tooltip, which comes back | closes the list, Settings stays |
| move the pointer on the button while the list is open | the tooltip comes over the list | not tried | not tried |

`Modifier.luxPointer` now leaves out a move to the place where the mouse already is, for everything the backend paints. The first
move after the pointer came in is always sent. The last row is IntelliJ's own behaviour, so nothing holds the tooltip back there.
By its code (`StackingPopupDispatcherImpl.findPopup`) Escape goes to the newest popup in its stack, as in Ideate.

A list that scrolls under a still mouse, checked in Ideate at 11:12 IST with the wheel turned three notches and then a click
without a move. The click takes the row under the pointer in both, as the press carries its own place:

| List | Row under the pointer before the wheel | After it | Marked after the wheel | Chosen by the click |
|---|---|---|---|---|
| tree of Live Templates | Groovy | HTML/XML | no mark on hover | HTML/XML |
| "Project bytecode version" of Java Compiler | 25 | 24 | 25, the same without this change | 24 |

## Addendum (2026-12-25, 11:46 IST): a dialog wider than the window (issue 887)

A dialog the backend paints is scaled down to the window, to 0.75 at the least. One wider than that was cut off at the right and had to
be panned. That holds for every such dialog, not only the decompiler's question, which asks for 555. The room is the window's width
less 16:

| Window | Room | Widest dialog that fits at 0.75 | The question at 0.75 | Size sent to the backend before | Now |
|---|---|---|---|---|---|
| 1400 | 1384 | 1845 | not scaled | 555 × 389 | 555 × 389 |
| 413 | 397 | 529 | 416, cut off by 19 | 555 × 389 | 397 wide |
| 360 | 344 | 458 | 416, cut off by 72 | 555 × 389 | 344 wide |

`LuxDialogs` now treats the window as the screen for such a dialog, as it does for a popup's height (issue 865): it writes the room
back as the dialog's width. The backend lays it out again, wraps the text and asks for a new height. Checked in a desktop window: at 413
and at 360 dp the whole text and the three buttons are in the window.

- A dialog that fits at 0.75 or more keeps its own width, e.g. 440 in a window of 413.
- The backend's minimum still wins. A dialog whose minimum is wider than the room, e.g. a message that can't wrap, is panned as before.
- A phone was not affected in full screen: the backend is told its width as the screen's.
- Once narrowed, a dialog stays narrow when the window gets wider, because the backend then asks for the narrow width itself.
- Ideate's own dialogs (`DialogWrapper`, `MessageDialog`) were inside the window at both widths already; `NarrowDialogTest` holds that.

## Addendum (2026-12-26, 22:05 IST): a swipe chooses no row, a tap on a rolling list only stops it (issue 894)

Two causes for a row chosen by a finger that scrolls, both in the pointer code that all backend panels share (`luxPointer`):

| The finger | What arrived | What was sent before | Now |
|---|---|---|---|
| a quick swipe, e.g. 40 to 260 ms | sometimes only a press and a release far from it, no move | the long press, 0.4 s after the finger had left: a left press, which chooses a row in some lists | nothing is pressed; a release always cancels the long press |
| a tap while the list still rolls | a press and a release at one place | two moves, a press, a release and a click: the row was chosen | the scroll begins on the press, which stops the roll; no move and no press |

The second is what an Android list does. Moving on from that touch scrolls at once, without the 8 dp a finger at rest has to move first.
A list counts as rolling for up to 1.5 s after a throw (IntelliJ's own duration), as long as the panel was painted in the last 0.2 s.
A list that came to its end paints no more, so a tap there chooses at once.

- Limit: a panel that paints by itself, e.g. a spinner, counts as rolling until the 1.5 s are over.
- A thumb of a scroll bar and other handles are still dragged, also while the list rolls.

## Addendum (2026-12-27 15:24 IST): a dialog turns the phone only when something is cut off (issue 929)

Replaces the rule of 2026-11-23, by which every dialog too wide for an upright screen turned it. Since
the bottom row of buttons moves into the window (issue 908), many of these dialogs fit.

What the backend sends on a phone 393 dp wide (room for 502 of its pixels at the least scale):

| Dialog | Asks for, at least | Beyond 502 besides the bottom row | Screen |
|---|---|---|---|
| Update Project | 594 | nothing | stays upright |
| Tag, Reset Head with a long path in Git Root | 665 | the text fields, the Validate button | turns sideways |
| Tag, Reset Head with a short path | 387 | fits as it is | stays upright |
| Run/Debug Configurations | 389, asks for 393 | fits as it is | stays upright, as before |

- The backend caps the width a dialog asks for at the phone's, but not the least width.
- `isCutOff` (`LuxDialogView.kt`) decides when the backend has painted the dialog at the width it
  has in the window (`LuxButtons.paintedWidth`), so a dialog that will turn the screen is seen upright for
  a moment. `fitsWithMovedButtons` (`DialogButtonRow.kt`) looks at what was painted. A row of buttons that isn't
  recognised counts as cut off.
- It decides only in an upright window. Once turned, the screen stays so until the dialog closes.
- Not seen by it: text a component cuts off inside itself, e.g. in the right half of Run/Debug
  Configurations at 389.
- Checked on an emulator (Pixel 3a, Mac backend): the table's rows but the short path; upright again
  after closing; held sideways, Update Project and Tag leave the screen as it is.

## Addendum (2026-12-27 23:20 IST): balloons at a place (issue 884)

Go To, Related Symbol without a result answers with the balloon "No related symbols" at the caret. The
backend sends every such balloon (`JBPopupFactory`'s balloon builders) in
`UIAutomationInteractionModel.beBalloons`, a map from a number to a `BeBalloon`. Ideate didn't read it, so
none of them was seen. Notifications take another way and were never missing.

What came for "No related symbols":

| Part | Value |
|---|---|
| `content` | `BeBehaviorControl` > `BeStyleControl` > `BeHtmlViewer` with the text "No related symbols"; no icon and no text colour |
| `context` | `BePopupPositionEditorContext`, position TOP |
| `fillColor` | `ThemeColorId(PopupErrorBg)`, the theme's `Notification.ToolWindow.errorBackground` |
| `borderColor` | `NamedColor("Notification.ToolWindow.errorBorderColor")` |
| `fadeoutTime` | 3000 |
| `hideOnClickOutside`, `hideOnKeyOutside` | true |

- `BackendPopups` keeps them, `BackendBalloonView` draws them with the measures of `BalloonImpl`: pointer
  14 wide and 10 long, corners 4. A dialog's balloon has 24, 16 and 6.
- The time stops while the pointer is in the balloon. Shift, Ctrl, Alt and Cmd don't close it.
- When it closes here, `hideWithResult` is fired and the backend takes its entry back.
- A link in the text goes to the backend (`BeHtmlViewer.linkClicked`); Ideate opens nothing itself.
- At an unknown place it stands at the window's lower left corner.
- Not done: another line than the caret's, the close button, a key pressed outside an editor.

## Addendum (2026-12-28, 00:45 IST): hints at the caret (issue 964)

What the platform shows through `HintManagerImpl` (Type Info, "Cannot find declaration to go to", …) comes as an entry
of `BeHintCollection` in `UIAutomationInteractionModel.hintCollection`. **The client has to set the collection**: the
backend writes into the one it finds and drops the hint when there is none. That is why these actions seemed to do
nothing.

| Field | Seen | Meaning |
|---|---|---|
| position | `BePopupPositionEditorContext` | at the caret of that editor |
| flags | `HideByAnyKey`, `HideByTextChange`, `HideByScrolling`, `HideByMouseover`, `HideByOtherHint`, … (`BeHintDisplayFlags`) | what closes it; the client does the closing and fires `onHidden` |
| content | `BeHintLabel` | HTML, a background colour id, an icon only when the backend has one |

- The HTML brings a `<style>` in its head (`HintUtil`). It is not text; `htmlText` takes it out for every caller.
- The background is a colour id (`InformationHint`, `WarningHint`, `ErrorHint`), which Ideate maps to the theme's
  `Editor.ToolTip` colours.
- `hideHints` and `hideAllHints` come from the backend and close them too.

Not compared with JetBrains Client yet: the border of the hints, and the insets of one with an icon. Known limits:
a hint for the gutter or another line stands at the caret, and editors outside the tabs show none.

## Addendum (2026-12-28, 03:46 IST): a panel fills a popup wider than it (issue 883)

Show Diagram Popup asks for a popup of at least 750 x 525 (`minimumSize`), but its panel's own size is 480 x 480. In
IntelliJ the content fills the popup. Ideate told the backend 480, so the diagram stopped there.

`PopupLux.giveRoom` now takes both values in one call: the width the popup keeps free, which the panel gets at least,
and the height it can have at most. The diagram's panel is told 730 x 480: the popup's width without its margins.

- Show Diagram Popup is no longer greyed in the editor's menu. Show Diagram stays greyed.
- The panel is first told its own 480 and the popup's width right after. The class stands left of the middle; probably
  the backend places it for the first width. Not compared with JetBrains Client.

## Addendum (2026-12-28, 04:20 IST): a painted panel says when it gets and loses the focus (issue 848)

A search field in Structure (an SVG's, painted by the backend) stayed open and its row blue after a click in Problems:
Ideate never told the backend that the focus had left the panel. `LuxFocus` does now, as JetBrains Client's
`LuxEventSynchronizer`:

| The focus goes | Sent for the panel | `oppositeWindow` |
|---|---|---|
| to an editor, or a tool window Ideate draws | `LostFocus` | `LxIdeFrameRef` |
| to a list the backend opened (`BeAbstractPopup`), e.g. Amend's commits | `LostFocus` | `LxPopupWindowRef(id)`, the id being the control's `dataId` |
| to another painted panel, dialog or popup | nothing | |
| to another app or project | `LostFocus` | null |
| back to the panel | `GainedFocus`, before the press or key | `LxIdeFrameRef`; null from another app |

- **The popup must be named.** On a window's `LostFocus` the backend closes its popups if it finds no focused window
  (`IdePopupManager.maybeCloseAllPopups`). With the frame named, Amend's list closed about 40 ms after it opened. The
  key of the popup in `activePopups` is another number: the backend then logs "Popup with id 1 not found" and closes it
  too.
- Leaving for another app closes a tree's search field, in IntelliJ too (`SpeedSearchBase` closes it on every loss).
- Under Ideate's Settings dialog the tool window keeps Compose's focus; the first press or key after it reports the panel
  again.
- Known limit: while a painted dialog that isn't modal stays open, a panel's loss to the editor isn't sent.

Checked on macOS: Structure's search, its context menu, two Settings pages (a drop-down, a half-filled field), the commit
message and back, Amend's list, Rollback opened and closed, two projects. Not checked: Android, JetBrains Client side by
side, and the switch to another app, which only a test covers.

## Addendum (2026-12-28, 06:31 IST): Escape leaves a painted tool window (issue 852)

The backend sends a key that nothing in the panel used back in `LxPanel.unprocessedKeyEvents`. When that is the Escape
pressed there, `leavesOnUnusedEscape` gives the editor the focus, as `EditorsSplitters`'
`ACTIVATE_EDITOR_ON_ESCAPE_HANDLER` does with an Escape nobody consumed. The tool window stays open.

| Escape in Git ▸ Log | What happens |
|---|---|
| on a commit, or in the branch tree | the editor has the focus |
| with the branch tree's search open | only the search closes |
| with the tree's context menu open | only the menu closes; the next Escape leaves |
| with the Branch filter's popup open | only the popup closes; after it no key works until a click (issue 993) |

In Ideate's own Terminal Escape stays with the shell. An Escape that comes back after the focus went elsewhere moves
nothing (a test only).

Checked on macOS with a real backend. Not checked: JetBrains Client side by side, and a terminal the backend paints.
On Android the Back key takes its own way, unchanged.

## Addendum (2026-12-28, 08:20 IST): the focus after a painted popup (issue 993)

A focusable popup with no dialog open gets `GainedFocus` when it shows. When it closes, the frame has to say
that it has the focus again (`windowGainedFocus`), else the backend gives the keys to nothing until the next
click. Example: Git's log, the Branch filter's popup, Escape, Down.

| | The selected commit |
|---|---|
| before | stays |
| now | the next one |

`LuxDialogs.close` tells it with `onFocusReturned` once no focusable window is left, and
`ClientSession.returnFocusToFrame` sends `GainedFocus` for the frame and for the painted panel.

| How the popup closed | What is sent |
|---|---|
| Escape or a choice, the panel still has the focus | both events |
| a click into the editor or another window: the panel has no focus any more | nothing |
| the user is in another app | nothing; coming back sends the focus as always |

Tried on macOS with a real backend, in a build that counts its window as focused: with the change "start" is
selected, without it "Page" stays. Not checked yet: whether a painted dialog leaves the same gap when it
closes.

## Addendum (2026-12-28, 13:52 IST): the focus from one dialog to the next (issue 1007)

Two dialogs one after the other, e.g. "Non-Project Files Protection" and then "Clear Read-Only Status". The
backend's focus trace shows this order:

| Step | The backend's focus |
|---|---|
| the first dialog closes | the project's frame, moved by the backend itself |
| Ideate sends `Activated` and `GainedFocus` for the second dialog | that dialog, then its OK button |
| Escape | the dialog closes, the frame has the focus |

So a closed dialog needs no `LostFocus` from Ideate. The lost first Escape of issue 1007 did not come back in 125
tries, and its cause is not known; the issue lists what was tried.

## Addendum (2026-12-28, 21:32 IST): keys in a painted popup (issue 1043)

Some popups are one panel that the backend paints, with a text field inside the picture: Run Inspection by Name,
Run Anything. Until now Ideate only showed the panel, so the field took no letters.

| The popup | Who gets the keys |
|---|---|
| `isFocused = true` and the panel is focusable (`focusableOnFrontend`), e.g. Run Inspection by Name | the panel: `GainedFocus`, then each key |
| `isFocused = false`, e.g. its result list, a toolbar's hidden buttons, a hint | what had them before |

Escape and Back don't go to the panel but close the popup, press and release, as in IntelliJ's
`StackingPopupDispatcherImpl`. A popup with `cancelKeyEnabled = false` (Run Anything) closes itself, so there the
panel gets Escape. The setting is about the key only: a click outside closes such a popup too.

The soft keyboard opens only once the panel has reported a caret (`inputLocation`), i.e. there is text to type.

Tried on macOS with a real backend: letters, Down and Enter in Run Inspection by Name, Escape, and the next arrow
key moves the editor's caret; the same in Run Anything, and a click outside closes it. With Parameter Info or Quick
Documentation open, letters go to the editor. The soft keyboard and a painted popup without the focus have a test only. The results of an inspection have no tab in
Ideate yet (issue 1044), so the menu item stays grey.

## Addendum (2026-12-28, 23:05 IST): an editor the backend paints whole (issue 1046)

Show Diagram opens an editor that is one painted panel, toolbar included. Ideate gave it no tab. It does now, for any
editor of this kind:

| In the composite | Example | In Ideate |
|---|---|---|
| `fileId` | `RdFileIdOld("uml", "JAVA/Circle")`: no file of the VFS | the tab's path is `JAVA/Circle`, its URL `uml://JAVA/Circle` |
| `editors` | one, `UmlEditorProvider`, a `BeFileEditorModel` | `selectionChanged` names this provider and index |
| its `content` | `BeneluxView(luxId)` | the panel fills the editor area (`PictureFile.Painted`) |
| its `content`, anything else | | no tab; one log line with the provider's name |

A composite with a text editor, a diff or a picture goes its old way.

- The tab's icon comes from the same request as a file's (`getFileIcon`).
- A diagram in two parts of a split has an editor, and so a panel, for each part: one panel can't have two sizes. The
  second is asked for with `requestComposite`, also when a saved split comes back at connect.
- The backend places the classes in the second part's panel badly: too far right, or in boxes that are too tall. In
  JetBrains Client they were out of view altogether. Ideate paints what it gets.
- The path at the bottom is asked for with the diagram's editor, as for a picture: it shows the diagram's own name and
  icon ("Circle"), as in JetBrains Client.
- A right click on a class opens the menu the backend sends, at the click, with the same rows as in JetBrains Client. Its
  actions get the panel's `dataId` and the point (`BeContextIdTimestampModel`), as in a tool window's panel.
- Show Implementations and Show Parents did nothing when tried, and do nothing in JetBrains Client either: the
  backend's Diagrams plugin fails before the action runs ("WriteIntentReadAction can not be called from ReadAction").
  Nothing to do in Ideate.
- After the backend restarts, a diagram that was open comes back with its toolbar but without its classes, until Show
  Diagram opens it anew. JetBrains Client shows the same empty grid for the diagram opened from Recent Files after a
  restart; it brought back no tabs of its own there (issue 1068).

Tried on macOS with a real backend. Not tried on a phone or tablet.

## Addendum (2026-12-29, 00:34 IST): a finger scrolls a diagram (issue 1076)

A finger's own events (`TouchScrollUtil`, scroll types 2 to 4) move what is in a `JBScrollPane`. A diagram's canvas is
none: it did nothing with them. Measured with a real backend, a diagram open at its first zoom and at 125 %:

| Sent to the diagram | What it does |
|---|---|
| wheel, type 0, rotation 3, amount 1 | moves 60 units down |
| wheel, type 0, rotation 1, amount 5 | moves 100 units down |
| the same with Shift (modifier 64) | moves sideways |
| rotation 1 with a precise value of 0.25 | moves a whole step of 20: the precise value isn't used |
| rotation 0 with a precise value of 0.25 | nothing |
| a drag with the middle button | nothing |

So a step is rotation × amount × 20 units of the view, at any zoom. Ideate sends a diagram (`UmlEditorProvider`) one
wheel turn of amount 1 for each 20 units the finger moved and keeps the rest for the next turn. The point is where the
finger went down. All other panels get a finger's own events, as before.

- The diagram stops with the finger; it doesn't roll on.
- On a phone a swipe sideways turns the page only when the panel under the finger has nothing more to show that way. The
  painted scroll bar tells: the room between its thumb and the ends of its track. This holds for the tool windows the
  backend paints too. Measured on the diagram's: at the end of its way the thumb is 2 or 3 units from the track's end.

Not tried with a finger on a phone or tablet; the tests send the touches.

## Addendum (2026-12-29, 00:31 IST): a key closes a balloon anywhere (issue 1082)

"Nothing found" of Find Usages stands beside the Find button, not at a caret, and stayed open while typing. In
JetBrains Client the next key closed it and still did its own work: the right arrow also moved the caret. `BalloonImpl`
listens to every key of the application, so the window's own key handler (`editorFrame`) closes the balloons now.

- Only balloons with `hideOnKeyOutside`. Many turn it off, e.g. `NotificationPopup`, `ProcessBalloon` and Got It.
- Shift, Ctrl, Alt and Meta alone close nothing.
- Android's Back closes none either: the same key would go on and leave the screen.
- Ideate's own balloons (notifications, the breakpoint editor) aren't `BeBalloon`s and stay as they were.

**Addendum, 29 Dec 2026, 01:06 IST.** When the theme changes while a diagram is open, its class names keep the old
theme's colour until it is closed and opened again. JetBrains Client does the same (issue 1077), so it stays.
