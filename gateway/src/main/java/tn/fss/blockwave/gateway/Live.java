package tn.fss.blockwave.gateway;

import jakarta.annotation.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tn.fss.blockwave.messaging.Bus;

@Component
public class Live extends TextWebSocketHandler {

  private final RemoteApi remotes;
  private final Set<WebSocketSession> clients = ConcurrentHashMap.newKeySet();
  private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
  private Bus bus;

  public Live(RemoteApi remotes) {
    this.remotes = remotes;
  }

  @PostConstruct
  void start() {
    worker.scheduleWithFixedDelay(
      () -> {
        if (bus == null) try {
          Bus b = new Bus();
          try {
            b.subscribe("prixBtc", (who, p) -> {
              if (p.matches("[0-9]{1,12}")) broadcast(
                null,
                "{\"type\":\"price\",\"cents\":" + p + "}"
              );
            });
            b.subscribe("notifications", (who, id) -> {
              if (id.matches("[0-9]+")) broadcast(who, "{\"type\":\"notice\",\"id\":" + id + "}");
            });
            bus = b;
          } catch (Exception e) {
            b.close();
            throw e;
          }
        } catch (Exception e) {
          System.err.println("WebSocket : abonnement JMS en reprise");
        }
        for (var s : clients) if (!valid(s)) close(s);
      },
      0,
      15,
      TimeUnit.SECONDS
    );
  }

  private boolean valid(WebSocketSession s) {
    try {
      return Objects.equals(
        s.getAttributes().get("wallet"),
        remotes.auth().addressOf((String) s.getAttributes().get("token"))
      );
    } catch (Exception e) {
      return false;
    }
  }

  private void close(WebSocketSession s) {
    clients.remove(s);
    try {
      s.close(CloseStatus.POLICY_VIOLATION);
    } catch (Exception ignored) {}
  }

  private void send(WebSocketSession s, String json) {
    try {
      synchronized (s) {
        if (s.isOpen()) s.sendMessage(new TextMessage(json));
      }
    } catch (Exception e) {
      close(s);
    }
  }

  private void broadcast(String owner, String json) {
    for (var s : clients)
      if (owner == null || owner.equals(s.getAttributes().get("wallet"))) {
        if (owner != null && !valid(s)) {
          close(s);
          continue;
        }
        send(s, json);
      }
  }

  public void revoke(String token) {
    for (var s : clients) if (token.equals(s.getAttributes().get("token"))) close(s);
  }

  public void afterConnectionEstablished(WebSocketSession s) {
    clients.add(s);
    send(s, "{\"type\":\"ready\"}");
  }

  public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
    clients.remove(s);
  }

  @PreDestroy
  void stop() throws Exception {
    worker.shutdownNow();
    if (bus != null) bus.close();
  }
}
