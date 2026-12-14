package io.joshuasalcedo.swafx.webview.bridge;

/**
 * Answers the pages' requests to routes ({@link PageBridge#onRequest}), as a server would. Runs on a
 * virtual thread of its own, so it may block. Its answer: a value, sent as JSON with 200 ({@code
 * null}: 204, nothing); a {@code CompletionStage} of one; an {@link HttpException} thrown for another
 * status, an {@code IllegalArgumentException} for 400, anything else for 500. The controllers ({@code
 * io.joshuasalcedo.swafx.webview.controller.Controllers}) are one such handler.
 */
@FunctionalInterface
public interface PageRequestHandler {
  Object handle(PageRequest request) throws Exception;
}
