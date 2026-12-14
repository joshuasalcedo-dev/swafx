package io.joshuasalcedo.swafx.webview.event;

/**
 * Something the native side reported about a view (PROTOCOL.md §2.2). Each kind is a record;
 * {@link #view()} is the view it is about. Windows an extension opened report nothing but {@link
 * Closed}.
 */
public sealed interface WebviewEvent
    permits Closed, CloseRequested, Resized, Moved, Focused, ScaleChanged, SystemThemeChanged, WindowState, FileDrop,
        PageLoad, TitleChanged, NewWindowRequested, Download, ViewReparented, WindowMove, Shortcut {

  /** The view the event is about, e.g. {@code wv-1}. */
  String view();
}
