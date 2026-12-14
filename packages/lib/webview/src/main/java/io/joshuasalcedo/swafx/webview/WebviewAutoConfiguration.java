package io.joshuasalcedo.swafx.webview;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.ffi.FfmWebviewNative;
import io.joshuasalcedo.swafx.webview.ffi.WebviewNative;
import io.joshuasalcedo.swafx.webview.runtime.WebviewChannel;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;

/**
 * The native webview runtime, when {@code swaswa.webview.enabled=true} on a supported platform (not
 * macOS). Off, or on macOS: no beans, and the native library is never loaded.
 *
 * <p>Beans, each replaced by an application bean of its type: the {@link WebviewNative} library
 * (loaded only when the runtime starts), the {@link WebviewRuntime}, its {@link WebviewChannel}
 * (for any subject, including a product extension's), the typed {@link WebviewClient}, and the
 * {@link WebviewLifecycle} that starts the runtime with the context and quits it on shutdown.
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "swaswa.webview", name = "enabled", havingValue = "true")
@Conditional(OnSupportedPlatformCondition.class)
@EnableConfigurationProperties(WebviewProperties.class)
public class WebviewAutoConfiguration {

  /** The library the properties name; loaded on first use, i.e. when the runtime starts. */
  @Bean
  @ConditionalOnMissingBean
  WebviewNative webviewNative(WebviewProperties properties) {
    return FfmWebviewNative.lazy(properties.library().name(), properties.library().path());
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnMissingBean
  WebviewRuntime webviewRuntime(WebviewNative webviewNative, WebviewProperties properties) {
    return new WebviewRuntime(() -> webviewNative, properties.startTimeout());
  }

  @Bean
  @ConditionalOnMissingBean
  WebviewChannel webviewChannel(WebviewRuntime runtime) {
    return runtime.channel();
  }

  @Bean
  @ConditionalOnMissingBean
  WebviewClient webviewClient(WebviewChannel channel, WebviewProperties properties) {
    return new WebviewClient(channel, properties.requestTimeout());
  }

  @Bean
  @ConditionalOnMissingBean
  WebviewLifecycle webviewLifecycle(WebviewRuntime runtime) {
    return new WebviewLifecycle(runtime);
  }
}
