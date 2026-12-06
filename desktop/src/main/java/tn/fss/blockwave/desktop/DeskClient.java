package tn.fss.blockwave.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

final class DeskClient {

  static final ObjectMapper JSON = new ObjectMapper();
  final URI base = URI.create(
    System.getenv().getOrDefault("BLOCKWAVE_URL", "http://localhost:8080")
  );
  private final CookieManager cookies = new CookieManager(
    null,
    CookiePolicy.ACCEPT_ORIGINAL_SERVER
  );
  private final HttpClient http = HttpClient.newBuilder()
    .cookieHandler(cookies)
    .connectTimeout(Duration.ofSeconds(4))
    .build();

  DeskClient() {
    if (
      !"https".equals(base.getScheme()) &&
      !(
        "http".equals(base.getScheme()) &&
        java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(base.getHost())
      )
    ) {
      throw new IllegalArgumentException("HTTPS requis pour un serveur distant.");
    }
  }

  static final class Failure extends Exception {

    final int status;

    Failure(int code, String message) {
      super(message);
      status = code;
    }
  }

  byte[] request(String method, String route, Object body) throws Exception {
    var req = HttpRequest.newBuilder(base.resolve("/api" + route))
      .timeout(Duration.ofSeconds(10))
      .header("X-BlockWave", "1");
    if (body != null) req.header("Content-Type", "application/json");
    req.method(
      method,
      body == null
        ? HttpRequest.BodyPublishers.noBody()
        : HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body))
    );
    var res = http.send(req.build(), HttpResponse.BodyHandlers.ofByteArray());
    if (res.statusCode() >= 400) {
      String message = "Service indisponible (HTTP " + res.statusCode() + ").";
      try {
        var err = JSON.readTree(res.body());
        message = err.path("error").asText(message);
      } catch (Exception ignored) {}
      throw new Failure(res.statusCode(), message);
    }
    return res.body();
  }

  JsonNode call(String method, String path, Object body) throws Exception {
    byte[] data = request(method, path, body);
    return data.length == 0 ? JSON.nullNode() : JSON.readTree(data);
  }

  JsonNode get(String path) throws Exception {
    return call("GET", path, null);
  }

  JsonNode post(String path, Map<String, ?> body) throws Exception {
    return call("POST", path, body);
  }

  void clear() {
    cookies.getCookieStore().removeAll();
  }

  WebSocket listen(Consumer<JsonNode> event, Runnable closed) {
    String target = base.toString().replaceFirst("^http", "ws").replaceAll("/$", "") + "/events";
    return http
      .newWebSocketBuilder()
      .connectTimeout(Duration.ofSeconds(4))
      .buildAsync(
        URI.create(target),
        new WebSocket.Listener() {
          private final StringBuilder message = new StringBuilder();

          public void onOpen(WebSocket socket) {
            socket.request(1);
          }

          public CompletionStage<?> onText(WebSocket socket, CharSequence part, boolean last) {
            message.append(part);
            if (last) {
              try {
                event.accept(JSON.readTree(message.toString()));
              } catch (Exception ignored) {}
              message.setLength(0);
            }
            socket.request(1);
            return null;
          }

          public CompletionStage<?> onClose(WebSocket s, int status, String reason) {
            closed.run();
            return null;
          }

          public void onError(WebSocket s, Throwable e) {
            closed.run();
          }
        }
      )
      .join();
  }
}
