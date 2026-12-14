package io.joshuasalcedo.swafx.webview.ffi;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.joshuasalcedo.swafx.webview.exception.WebviewStartException;

/**
 * The native library through FFM (PROTOCOL.md §6): one downcall handle per function and one upcall
 * stub, all static constants (which keeps them visible to GraalVM native-image). A process loads one
 * library: the first {@link #load} chooses it, and asking for another one later fails.
 *
 * <p>Memory: a frame sent is copied into a confined arena that lives for the {@code wv_send} call,
 * and the native side copies it before returning. A frame received is copied out of the native
 * buffer before the upcall returns; the native side frees its buffer afterwards. Nothing else
 * crosses.
 *
 * <p>{@link #lazy} defers finding and loading the library until it is first used, so creating one
 * (e.g. a Spring bean) loads nothing.
 */
public final class FfmWebviewNative implements WebviewNative {

  private static final Logger log = LoggerFactory.getLogger(FfmWebviewNative.class);

  /** The library this process loaded (or is loading); set once. */
  private static final AtomicReference<@Nullable Path> LOADED = new AtomicReference<>();

  /** Where the upcall hands frames while {@link #run} runs. */
  private static volatile @Nullable Consumer<byte[]> listener;

  /** True while a thread is inside {@link #run}. */
  private static final AtomicBoolean RUNNING = new AtomicBoolean();

  private static final FfmWebviewNative INSTANCE = new FfmWebviewNative();

  private FfmWebviewNative() {}

  /**
   * The library named {@code name}, or the file at {@code path} (which wins), loaded now.
   *
   * @throws WebviewStartException if it cannot be found or loaded, or this process already loaded a
   *     different library
   */
  public static WebviewNative load(@Nullable String name, @Nullable Path path) {
    Path file = NativeLibrary.locate(name, path).toAbsolutePath().normalize();
    if (!LOADED.compareAndSet(null, file) && !file.equals(LOADED.get())) {
      throw new WebviewStartException("this process already loaded another native webview library;"
          + " a process loads one");
    }
    try {
      Handles.touch();
    } catch (ExceptionInInitializerError | NoClassDefFoundError e) {
      Throwable cause = e.getCause() != null ? e.getCause() : e;
      throw new WebviewStartException("could not load the native webview library: " + cause.getMessage(), cause);
    }
    return INSTANCE;
  }

  /** Like {@link #load}, but only when the returned object is first used. */
  public static WebviewNative lazy(@Nullable String name, @Nullable Path path) {
    return new WebviewNative() {
      private volatile @Nullable WebviewNative loaded;

      private WebviewNative loaded() {
        WebviewNative it = loaded;
        if (it == null) {
          synchronized (this) {
            it = loaded;
            if (it == null) loaded = it = load(name, path);
          }
        }
        return it;
      }

      @Override
      public String version() {
        return loaded().version();
      }

      @Override
      public int run(Consumer<byte[]> onMessage) {
        return loaded().run(onMessage);
      }

      @Override
      public int send(byte[] frame) {
        return loaded().send(frame);
      }

      @Override
      public String toString() {
        return "FfmWebviewNative.lazy[" + (name != null ? name : "<path>") + "]";
      }
    };
  }

  /** The handles; initialized (and the library loaded) the first time {@link #load} touches it. */
  private static final class Handles {
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LOOKUP = SymbolLookup.libraryLookup(LOADED.get(), Arena.global());
    static final MethodHandle WV_VERSION = downcall("wv_version", FunctionDescriptor.of(ValueLayout.ADDRESS));
    static final MethodHandle WV_RUN =
        downcall("wv_run", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    static final MethodHandle WV_SEND =
        downcall("wv_send", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
    /** The C function pointer the loop calls with each frame: {@link #onMessage}. */
    static final MemorySegment ON_MESSAGE = upcall();

    static void touch() {}

    private static MethodHandle downcall(String name, FunctionDescriptor descriptor) {
      return LINKER.downcallHandle(LOOKUP.findOrThrow(name), descriptor);
    }

    private static MemorySegment upcall() {
      try {
        MethodHandle target = MethodHandles.lookup().findStatic(FfmWebviewNative.class, "onMessage",
            MethodType.methodType(void.class, MemorySegment.class, long.class));
        return LINKER.upcallStub(target,
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG), Arena.global());
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  @Override
  public String version() {
    try {
      return ((MemorySegment) Handles.WV_VERSION.invokeExact()).reinterpret(Long.MAX_VALUE).getString(0);
    } catch (Throwable e) {
      throw new IllegalStateException("wv_version failed", e);
    }
  }

  @Override
  public int run(Consumer<byte[]> onMessage) {
    // Refused before the listener is touched: a second run must not take the first one's frames.
    if (!RUNNING.compareAndSet(false, true)) throw new IllegalStateException("the event loop is already running");
    listener = onMessage;
    try {
      int code = (int) Handles.WV_RUN.invokeExact(Handles.ON_MESSAGE);
      if (code == -1) throw new IllegalStateException("the native event loop is already running, or it failed");
      return code;
    } catch (IllegalStateException e) {
      throw e;
    } catch (Throwable e) {
      throw new IllegalStateException("wv_run failed", e);
    } finally {
      listener = null;
      RUNNING.set(false);
    }
  }

  @Override
  public int send(byte[] frame) {
    try (Arena arena = Arena.ofConfined()) {
      MemorySegment bytes = arena.allocate(Math.max(frame.length, 1));
      MemorySegment.copy(frame, 0, bytes, ValueLayout.JAVA_BYTE, 0, frame.length);
      return (int) Handles.WV_SEND.invokeExact(bytes, (long) frame.length);
    } catch (Throwable e) {
      throw new IllegalStateException("wv_send failed", e);
    }
  }

  /** Called by the native loop. An exception escaping an upcall kills the JVM, so none may. */
  private static void onMessage(MemorySegment frame, long length) {
    try {
      Consumer<byte[]> consumer = listener;
      if (consumer != null) consumer.accept(frame.reinterpret(length).toArray(ValueLayout.JAVA_BYTE));
    } catch (Throwable e) {
      // Never the frame: replies may carry credentials.
      log.error("a native frame could not be handed on: {}", e.getClass().getName());
    }
  }

  @Override
  public String toString() {
    return "FfmWebviewNative";
  }
}
