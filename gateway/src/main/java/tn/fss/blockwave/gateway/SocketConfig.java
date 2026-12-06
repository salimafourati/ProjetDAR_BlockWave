package tn.fss.blockwave.gateway;

import java.util.Map;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.*;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Configuration
@EnableWebSocket
public class SocketConfig implements WebSocketConfigurer {

  private final Live live;

  public SocketConfig(Live live) {
    this.live = live;
  }

  public void registerWebSocketHandlers(WebSocketHandlerRegistry r) {
    r.addHandler(live, "/events")
      .setAllowedOrigins(System.getenv().getOrDefault("PUBLIC_ORIGIN", "http://localhost:8080"))
      .addInterceptors(
        new HandshakeInterceptor() {
          public boolean beforeHandshake(
            ServerHttpRequest req,
            ServerHttpResponse res,
            WebSocketHandler ws,
            Map<String, Object> data
          ) {
            if (!(req instanceof ServletServerHttpRequest sr)) return false;
            var q = sr.getServletRequest();
            if (q.getAttribute("wallet") == null) return false;
            data.put("wallet", q.getAttribute("wallet"));
            data.put("token", q.getAttribute("token"));
            return true;
          }

          public void afterHandshake(
            ServerHttpRequest req,
            ServerHttpResponse res,
            WebSocketHandler ws,
            Exception e
          ) {}
        }
      );
  }
}
