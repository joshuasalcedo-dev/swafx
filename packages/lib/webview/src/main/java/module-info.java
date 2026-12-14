/**
 * swaswa-webview: the FFM binding, client and runtime for the native webview in
 * packages/crates/webview, and its Spring Boot starter.
 *
 * <p>Spring is optional for the module ({@code requires static}): the binding, client and runtime
 * need only Jackson and slf4j; the starter's classes are used only when Spring Boot is there.
 *
 * <p>FFM needs native access. On the class path: {@code --enable-native-access=ALL-UNNAMED} (or the
 * jar manifest's {@code Enable-Native-Access: ALL-UNNAMED} for {@code java -jar}). On the module
 * path: {@code --enable-native-access=io.joshuasalcedo.swafx.webview}.
 */
module io.joshuasalcedo.swafx.webview {
  // WebviewClient's API returns Jackson's JsonNode
  requires transitive tools.jackson.databind;
  requires tools.jackson.core;
  requires org.slf4j;
  requires static org.jspecify;

  // the Spring Boot starter: only when the application has Spring Boot
  requires static spring.boot.autoconfigure;
  requires static spring.boot;
  requires static spring.context;
  requires static spring.core;

  exports io.joshuasalcedo.swafx.webview;
  exports io.joshuasalcedo.swafx.webview.bridge;
  exports io.joshuasalcedo.swafx.webview.client;
  exports io.joshuasalcedo.swafx.webview.dock;
  exports io.joshuasalcedo.swafx.webview.event;
  exports io.joshuasalcedo.swafx.webview.exception;
  exports io.joshuasalcedo.swafx.webview.ffi;
  exports io.joshuasalcedo.swafx.webview.protocol;
  exports io.joshuasalcedo.swafx.webview.runtime;

  // Spring instantiates the package-private OnSupportedPlatformCondition reflectively
  opens io.joshuasalcedo.swafx.webview to spring.core, spring.beans;
}
