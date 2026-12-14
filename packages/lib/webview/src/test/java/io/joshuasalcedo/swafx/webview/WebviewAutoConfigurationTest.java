package io.joshuasalcedo.swafx.webview;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.exception.WebviewConfigurationException;
import io.joshuasalcedo.swafx.webview.ffi.WebviewNative;
import io.joshuasalcedo.swafx.webview.runtime.Event;
import io.joshuasalcedo.swafx.webview.runtime.Reply;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import io.joshuasalcedo.swafx.webview.runtime.WebviewChannel;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;
import io.joshuasalcedo.swafx.webview.support.FakeNative;

class WebviewAutoConfigurationTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(WebviewAutoConfiguration.class));

  private final ApplicationContextRunner enabled = runner.withPropertyValues(
      "swaswa.webview.enabled=true", "swaswa.webview.library.name=acme_browser", "swaswa.webview.start-timeout=5s");

  /**
   * The smoke test is switched on with {@code -Dswaswa.webview.library.path=...}, which is also this
   * starter's property: Spring reads system properties, so without this every context here would
   * be configured with the real library.
   */
  private static final String SMOKE_PROPERTY = "swaswa.webview.library.path";
  private String smokeLibrary;

  @BeforeEach
  void hideTheSmokeTestsLibrary() {
    smokeLibrary = System.clearProperty(SMOKE_PROPERTY);
  }

  @AfterEach
  void restoreTheSmokeTestsLibrary() {
    if (smokeLibrary != null) System.setProperty(SMOKE_PROPERTY, smokeLibrary);
  }

  @Test
  void offByDefault() {
    runner.run(context -> assertThat(context).hasNotFailed()
        .doesNotHaveBean(WebviewNative.class).doesNotHaveBean(WebviewRuntime.class)
        .doesNotHaveBean(WebviewChannel.class).doesNotHaveBean(WebviewClient.class)
        .doesNotHaveBean(WebviewLifecycle.class).doesNotHaveBean(WebviewProperties.class));
  }

  @Test
  void onMacOsNothingIsConfiguredEvenWhenEnabled() {
    enabled.withSystemProperties("os.name=Mac OS X")
        .run(context -> assertThat(context).hasNotFailed()
            .doesNotHaveBean(WebviewNative.class).doesNotHaveBean(WebviewRuntime.class).doesNotHaveBean(WebviewClient.class));
  }

  @Test
  void enabledStartsTheRuntimeWithTheContextAndQuitsItOnClose() throws Exception {
    FakeNative fake = new FakeNative().on("app.list", frame -> FakeNative.ok("[]"));
    AtomicReference<CompletableFuture<Integer>> stopped = new AtomicReference<>();
    enabled.withPropertyValues("swaswa.webview.request-timeout=7s")
        .withBean(WebviewNative.class, () -> fake)
        .run(context -> {
          assertThat(context).hasNotFailed().hasSingleBean(WebviewRuntime.class).hasSingleBean(WebviewChannel.class)
              .hasSingleBean(WebviewClient.class).hasSingleBean(WebviewLifecycle.class);
          WebviewRuntime runtime = context.getBean(WebviewRuntime.class);
          assertThat(runtime.isRunning()).as("started by the lifecycle").isTrue();
          assertThat(context.getBean(WebviewChannel.class)).isSameAs(runtime.channel());
          assertThat(context.getBean(WebviewClient.class).list()).isEmpty();
          WebviewProperties properties = context.getBean(WebviewProperties.class);
          assertThat(properties.requestTimeout()).isEqualTo(Duration.ofSeconds(7));
          assertThat(properties.library().name()).isEqualTo("acme_browser");
          stopped.set(runtime.whenStopped());
        });
    assertThat(stopped.get().get(5, TimeUnit.SECONDS)).as("quit on shutdown").isZero();
    assertThat(fake.subjects()).containsExactly("app.list", "app.quit");
  }

  @Test
  void theAutoConfiguredLibraryLoadsNothingUntilTheRuntimeStarts() {
    enabled.withPropertyValues("swaswa.webview.library.path=" + System.getProperty("java.io.tmpdir") + "/no-such-library.dll")
        .withBean(WebviewLifecycle.class, () -> new WebviewLifecycle(new WebviewRuntime(FakeNative::new, Duration.ofSeconds(1))) {
          @Override
          public void start() {} // nothing starts in this test
        })
        .run(context -> assertThat(context).hasNotFailed().hasSingleBean(WebviewNative.class).hasSingleBean(WebviewRuntime.class));
  }

  @Test
  void enabledWithoutALibraryFailsWithTheProperties() {
    runner.withPropertyValues("swaswa.webview.enabled=true").run(context -> assertThat(context).hasFailed()
        .getFailure().rootCause().isInstanceOf(WebviewConfigurationException.class)
        .hasMessageContaining("swaswa.webview.library.name").hasMessageContaining("swaswa.webview.library.path"));
  }

  @Test
  void aBadTimeoutNamesItsProperty() {
    enabled.withPropertyValues("swaswa.webview.request-timeout=0s").run(context -> assertThat(context).hasFailed()
        .getFailure().rootCause().hasMessageContaining("swaswa.webview.request-timeout"));
  }

  @Test
  void applicationBeansReplaceTheirAutoConfiguredOnes() {
    WebviewChannel channel = new WebviewChannel() {
      @Override
      public CompletableFuture<Reply> request(String subject, byte[] payload, String contentType, Duration timeout) {
        return CompletableFuture.completedFuture(FakeNative.ok("[]"));
      }

      @Override
      public Subscription subscribe(String prefix, Consumer<Event> listener) {
        return () -> {};
      }
    };
    WebviewClient client = new WebviewClient(channel, Duration.ofSeconds(1));
    enabled.withBean(WebviewNative.class, FakeNative::new)
        .withBean("myChannel", WebviewChannel.class, () -> channel)
        .withBean("myClient", WebviewClient.class, () -> client)
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBean(WebviewChannel.class)).isSameAs(channel);
          assertThat(context.getBean(WebviewClient.class)).isSameAs(client);
          assertThat(context.getBean(WebviewRuntime.class).isRunning()).isTrue();
        });
  }

  @Test
  void anApplicationRuntimeIsTheOneStarted() {
    FakeNative fake = new FakeNative();
    WebviewRuntime mine = new WebviewRuntime(() -> fake, Duration.ofSeconds(5));
    enabled.withBean(WebviewRuntime.class, () -> mine).run(context -> {
      assertThat(context).hasNotFailed().hasSingleBean(WebviewRuntime.class);
      assertThat(context.getBean(WebviewRuntime.class)).isSameAs(mine);
      assertThat(mine.isRunning()).isTrue();
      assertThat(context.getBean(WebviewChannel.class)).isSameAs(mine.channel());
    });
    assertThat(mine.whenStopped()).succeedsWithin(Duration.ofSeconds(5));
  }
}
