package io.joshuasalcedo.swafx.webview;

import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import io.joshuasalcedo.swafx.webview.runtime.Platform;

/** Matches where the native event loop can run on a thread of its own: not on macOS. */
class OnSupportedPlatformCondition extends SpringBootCondition {

  @Override
  public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
    String os = System.getProperty("os.name", "");
    return Platform.supported()
        ? ConditionOutcome.match("the webview event loop can run on " + os)
        : ConditionOutcome.noMatch("the webview event loop needs the main thread on " + os
            + ", which a JVM application does not give away; macOS is not supported");
  }
}
