package io.joshuasalcedo.swafx.webview;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** What the smoke test asks Windows itself, through FFM (user32). Windows only. */
final class Win32 {

  private static final Linker LINKER = Linker.nativeLinker();
  private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32", Arena.global());

  private static MethodHandle fn(String name, FunctionDescriptor descriptor) {
    return LINKER.downcallHandle(USER32.find(name).orElseThrow(), descriptor);
  }

  private static final MethodHandle GET_FOREGROUND = fn("GetForegroundWindow", FunctionDescriptor.of(ADDRESS));
  private static final MethodHandle IS_VISIBLE = fn("IsWindowVisible", FunctionDescriptor.of(JAVA_INT, ADDRESS));
  private static final MethodHandle FIND = fn("FindWindowW", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
  private static final MethodHandle CREATE = fn("CreateWindowExW", FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS,
      ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS));
  private static final MethodHandle DESTROY = fn("DestroyWindow", FunctionDescriptor.of(JAVA_INT, ADDRESS));
  private static final MethodHandle PEEK = fn("PeekMessageW", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT,
      JAVA_INT, JAVA_INT));
  private static final MethodHandle TRANSLATE = fn("TranslateMessage", FunctionDescriptor.of(JAVA_INT, ADDRESS));
  private static final MethodHandle DISPATCH = fn("DispatchMessageW", FunctionDescriptor.of(JAVA_LONG, ADDRESS));

  private static final MethodHandle CLASS_NAME = fn("GetClassNameW", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT));
  private static final MethodHandle THREAD_PROCESS = fn("GetWindowThreadProcessId", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
  private static final MethodHandle ANCESTOR = fn("GetAncestor", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT));
  private static final MethodHandle OWNER = fn("GetWindow", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT));

  private static final MethodHandle FIND_CHILD = fn("FindWindowExW", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS));
  private static final MethodHandle WINDOW_RECT = fn("GetWindowRect", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
  private static final MethodHandle CLIENT_TO_SCREEN = fn("ClientToScreen", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
  private static final MethodHandle DPI = fn("GetDpiForWindow", FunctionDescriptor.of(JAVA_INT, ADDRESS));
  private static final MethodHandle IS_WINDOW = fn("IsWindow", FunctionDescriptor.of(JAVA_INT, ADDRESS));

  private Win32() {}

  /** The first child of {@code parent} of window class {@code className}; 0 if none. */
  static long child(long parent, String className) throws Throwable {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment found = (MemorySegment) FIND_CHILD.invokeExact(MemorySegment.ofAddress(parent), MemorySegment.NULL,
          wide(arena, className), MemorySegment.NULL);
      return found.address();
    }
  }

  /** {@code hwnd}'s outer rectangle relative to {@code parent}'s client area: x, y, width, height (physical pixels). */
  static int[] rectIn(long hwnd, long parent) throws Throwable {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment rect = arena.allocate(16);
      int got = (int) WINDOW_RECT.invokeExact(MemorySegment.ofAddress(hwnd), rect);
      MemorySegment origin = arena.allocate(8);
      int mapped = (int) CLIENT_TO_SCREEN.invokeExact(MemorySegment.ofAddress(parent), origin);
      int left = rect.get(JAVA_INT, 0), top = rect.get(JAVA_INT, 4), right = rect.get(JAVA_INT, 8), bottom = rect.get(JAVA_INT, 12);
      int ox = origin.get(JAVA_INT, 0), oy = origin.get(JAVA_INT, 4);
      return new int[] {left - ox, top - oy, right - left, bottom - top};
    }
  }

  /** Physical pixels per logical one of {@code hwnd}'s monitor. */
  static double scale(long hwnd) throws Throwable {
    return (int) DPI.invokeExact(MemorySegment.ofAddress(hwnd)) / 96.0;
  }

  static boolean isWindow(long hwnd) throws Throwable {
    return hwnd != 0 && (int) IS_WINDOW.invokeExact(MemorySegment.ofAddress(hwnd)) != 0;
  }

  /** Whether {@code hwnd} is a window of this process. */
  static boolean ofThisProcess(long hwnd) throws Throwable {
    if (hwnd == 0) return false;
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment pid = arena.allocate(JAVA_INT);
      int thread = (int) THREAD_PROCESS.invokeExact(MemorySegment.ofAddress(hwnd), pid);
      return pid.get(JAVA_INT, 0) == ProcessHandle.current().pid();
    }
  }

  /** What {@code hwnd} is, for a failure message: its class, process, root and owner. */
  static String describe(long hwnd) throws Throwable {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment window = MemorySegment.ofAddress(hwnd);
      MemorySegment name = arena.allocate(512);
      int length = (int) CLASS_NAME.invokeExact(window, name, 256);
      MemorySegment pid = arena.allocate(JAVA_INT);
      int thread = (int) THREAD_PROCESS.invokeExact(window, pid);
      long root = ((MemorySegment) ANCESTOR.invokeExact(window, 3)).address(); // GA_ROOTOWNER
      long owner = ((MemorySegment) OWNER.invokeExact(window, 4)).address(); // GW_OWNER
      String cls = new String(name.asSlice(0, length * 2L).toArray(java.lang.foreign.ValueLayout.JAVA_BYTE),
          java.nio.charset.StandardCharsets.UTF_16LE);
      return hwnd + "[class " + cls + ", pid " + pid.get(JAVA_INT, 0) + (pid.get(JAVA_INT, 0) == ProcessHandle.current().pid() ? " (this)" : "")
          + ", thread " + thread + ", root owner " + root + ", owner " + owner + "]";
    }
  }

  static long foreground() throws Throwable {
    return ((MemorySegment) GET_FOREGROUND.invokeExact()).address();
  }

  static boolean isVisible(long hwnd) throws Throwable {
    return hwnd != 0 && (int) IS_VISIBLE.invokeExact(MemorySegment.ofAddress(hwnd)) != 0;
  }

  static long findWindow(String title) throws Throwable {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment hwnd = (MemorySegment) FIND.invokeExact(MemorySegment.NULL, wide(arena, title));
      return hwnd.address();
    }
  }

  private static MemorySegment wide(Arena arena, String text) {
    return arena.allocateFrom(text, java.nio.charset.StandardCharsets.UTF_16LE);
  }

  /**
   * A top-level window made and pumped by a thread of its own, as a JavaFX stage is by the FX
   * thread; {@link #busyFor} stops the pumping for a while, as a busy FX thread does.
   */
  static final class OwnerThread implements AutoCloseable {

    private final Thread thread;
    private final CompletableFuture<Long> created = new CompletableFuture<>();
    private volatile long busyUntil;
    private volatile boolean running = true;

    private OwnerThread(String title) {
      thread = Thread.ofPlatform().name("smoke-owner").daemon().start(() -> pump(title));
    }

    static OwnerThread start(String title) throws Exception {
      OwnerThread owner = new OwnerThread(title);
      owner.created.get(10, TimeUnit.SECONDS);
      return owner;
    }

    long hwnd() {
      return created.join();
    }

    /** The thread stops pumping messages for {@code duration}, from now. */
    void busyFor(Duration duration) {
      busyUntil = System.nanoTime() + duration.toNanos();
    }

    boolean isBusy() {
      return System.nanoTime() < busyUntil;
    }

    void awaitIdle() throws InterruptedException {
      while (isBusy()) Thread.sleep(50);
      Thread.sleep(300); // a few rounds of pumping
    }

    private void pump(String title) {
      long hwnd = 0;
      try (Arena arena = Arena.ofConfined()) {
        int style = 0x00CF0000 | 0x10000000; // WS_OVERLAPPEDWINDOW | WS_VISIBLE
        MemorySegment window = (MemorySegment) CREATE.invokeExact(0, wide(arena, "STATIC"), wide(arena, title), style,
            200, 200, 640, 480, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL);
        hwnd = window.address();
        if (hwnd == 0) throw new IllegalStateException("CreateWindowExW failed");
        created.complete(hwnd);
        MemorySegment msg = arena.allocate(48);
        while (running) {
          if (isBusy()) {
            Thread.sleep(10); // blocked: nothing sent to this thread is handled
            continue;
          }
          if ((int) PEEK.invokeExact(msg, MemorySegment.NULL, 0, 0, 1) != 0) { // PM_REMOVE
            int translated = (int) TRANSLATE.invokeExact(msg);
            long dispatched = (long) DISPATCH.invokeExact(msg);
          } else {
            Thread.sleep(5);
          }
        }
      } catch (Throwable t) {
        created.completeExceptionally(t);
      } finally {
        if (hwnd != 0) {
          try {
            int destroyed = (int) DESTROY.invokeExact(MemorySegment.ofAddress(hwnd));
          } catch (Throwable ignored) {
            // the thread ends anyway
          }
        }
      }
    }

    /** Stops pumping and destroys the window, on its own thread; again is harmless. */
    @Override
    public void close() throws InterruptedException {
      busyUntil = 0;
      running = false;
      thread.join(5000);
    }
  }
}
