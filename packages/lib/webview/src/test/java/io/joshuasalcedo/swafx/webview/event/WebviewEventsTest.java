package io.joshuasalcedo.swafx.webview.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import io.joshuasalcedo.swafx.webview.client.Theme;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.runtime.Event;
import io.joshuasalcedo.swafx.webview.support.Payloads;
import tools.jackson.databind.JsonNode;

/** Every event of {@code payloads.json} decodes into its record; anything else is empty, never an exception. */
class WebviewEventsTest {

  private static Event event(String subject, JsonNode payload) {
    byte[] bytes = payload.isNull() ? new byte[0] : payload.toString().getBytes(StandardCharsets.UTF_8);
    return new Event(subject, List.<Frame.Header>of(), bytes);
  }

  private static Event event(String subject, String json) {
    return new Event(subject, List.<Frame.Header>of(), json.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void everyFixtureEventDecodesIntoItsRecord() {
    int decoded = 0;
    for (JsonNode fixture : Payloads.all().path("events")) {
      String subject = fixture.path("subject").asString();
      for (JsonNode example : fixture.path("examples")) {
        WebviewEvent record = WebviewEvents.decode(event(subject, example)).orElseThrow(() -> new AssertionError(subject + " " + example));
        assertThat(record.getClass().getSimpleName()).as(subject).isEqualTo(fixture.path("java").asString());
        assertThat(record.view()).isEqualTo("wv-1");
        decoded++;
      }
    }
    assertThat(decoded).isGreaterThanOrEqualTo(13);
  }

  @Test
  void recordsCarryWhatThePayloadSays() {
    assertThat(WebviewEvents.decode(event("view.wv-2.resized", "{\"width\":800.0,\"height\":600.0}")))
        .contains(new Resized("wv-2", 800, 600));
    assertThat(WebviewEvents.decode(event("view.wv-2.system-theme", "{\"theme\":\"dark\"}")))
        .contains(new SystemThemeChanged("wv-2", Theme.DARK));
    assertThat(WebviewEvents.decode(event("view.wv-2.file-drop", "{\"kind\":\"drop\",\"paths\":[\"a.txt\"],\"x\":4,\"y\":8}")))
        .contains(new FileDrop("wv-2", FileDrop.Kind.DROP, List.of(Path.of("a.txt")), 4, 8));
    assertThat(WebviewEvents.decode(event("view.wv-2.download", "{\"state\":\"failed\",\"url\":\"https://x.org/f\",\"path\":null}")))
        .contains(new Download("wv-2", Download.State.FAILED, "https://x.org/f", null));
    assertThat(new WindowState("wv-2", false, false, false).restored()).isTrue();
  }

  @Test
  void whatIsNotAKnownViewEventIsEmpty() {
    assertThat(WebviewEvents.decode(event("app.log", "{}"))).isEmpty();
    assertThat(WebviewEvents.decode(event("view.wv-1.something-new", "{}"))).isEmpty();
    assertThat(WebviewEvents.decode(event("view.wv-1.resized", "{\"width\":\"wide\"}"))).isEmpty();
    assertThat(WebviewEvents.decode(event("view.wv-1.resized", "not json"))).isEmpty();
    assertThat(WebviewEvents.decode(event("view.wv-1.page-load", "{\"state\":\"paused\",\"url\":\"x\"}"))).isEmpty();
    assertThat(WebviewEvents.decode(event("acme.wv-1.resized", "{\"width\":1,\"height\":1}"))).isEmpty();
  }

  @Test
  void printedEventsShowNoQueryNoPathAndNoFiles() {
    String secret = "https://example.com/callback?token=s3cret#frag";
    assertThat(new PageLoad("wv-1", PageLoad.State.STARTED, secret).toString()).doesNotContain("s3cret", "callback").contains("https://example.com");
    assertThat(new NewWindowRequested("wv-1", secret).toString()).doesNotContain("s3cret");
    assertThat(new Download("wv-1", Download.State.STARTED, secret, Path.of("C:/Users/jane/secret.zip")).toString())
        .doesNotContain("s3cret", "jane");
    assertThat(new FileDrop("wv-1", FileDrop.Kind.DROP, List.of(Path.of("/home/jane/x")), 0, 0).toString()).doesNotContain("jane");
    assertThat(new PageLoad("wv-1", PageLoad.State.STARTED, "about:blank").toString()).contains("<url>");
  }
}
