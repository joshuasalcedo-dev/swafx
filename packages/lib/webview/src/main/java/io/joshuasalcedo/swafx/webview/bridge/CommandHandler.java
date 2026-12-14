package io.joshuasalcedo.swafx.webview.bridge;

/**
 * Answers a command the page invokes ({@link PageBridge#handle}). Runs on a virtual thread of its
 * own, so it may block. Returns the result: anything Jackson writes as JSON (a record, a map, a
 * list, text, a number, a boolean, an enum, null), or a {@code CompletionStage} of it. A thrown
 * {@link HttpException} rejects the page's promise with its status, an {@code
 * IllegalArgumentException} with 400, anything else with 500; each with the exception's message.
 */
@FunctionalInterface
public interface CommandHandler {
  Object handle(Invocation call) throws Exception;
}
