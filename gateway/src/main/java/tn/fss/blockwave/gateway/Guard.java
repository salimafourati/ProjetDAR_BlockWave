package tn.fss.blockwave.gateway;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tn.fss.blockwave.common.ServiceException;

@Component
public class Guard extends OncePerRequestFilter {

  public static final String COOKIE = "BWSESSION";
  private final RemoteApi remote;
  private final Map<String, Window> attempts = new HashMap<>();

  private record Window(long start, int count) {}

  public Guard(RemoteApi remote) {
    this.remote = remote;
  }

  private synchronized boolean allowed(String ip) {
    long now = System.currentTimeMillis();
    attempts.entrySet().removeIf(e -> now - e.getValue().start > 300_000);
    var w = attempts.getOrDefault(ip, new Window(now, 0));
    if (w.count >= 30 || (!attempts.containsKey(ip) && attempts.size() >= 20000)) return false;
    attempts.put(ip, new Window(w.start, w.count + 1));
    return true;
  }

  static String session(HttpServletRequest r) {
    if (r.getCookies() != null) for (Cookie c : r.getCookies())
      if (COOKIE.equals(c.getName())) return c.getValue();
    return null;
  }

  private static void error(HttpServletResponse r, int code, String text) throws IOException {
    r.setStatus(code);
    r.setContentType("application/json;charset=UTF-8");
    r.getWriter().write("{\"error\":\"" + text + "\"}");
  }

  protected void doFilterInternal(HttpServletRequest q, HttpServletResponse r, FilterChain chain)
    throws IOException, ServletException
  {
    r.setHeader("X-Content-Type-Options", "nosniff");
    r.setHeader("Referrer-Policy", "no-referrer");
    r.setHeader("X-Frame-Options", "DENY");
    r.setHeader(
      "Content-Security-Policy",
      "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'"
    );
    String path = q.getRequestURI();
    boolean api = path.startsWith("/api/") || path.equals("/events");
    if (!api) {
      chain.doFilter(q, r);
      return;
    }
    r.setHeader("Cache-Control", "no-store");
    String origin = q.getHeader("Origin");
    String external = System.getenv().getOrDefault("PUBLIC_ORIGIN", "http://localhost:8080");
    if (origin != null && !origin.equals(external)) {
      error(r, 403, "Origine refusée.");
      return;
    }
    if (!Set.of("GET", "HEAD").contains(q.getMethod()) && !"1".equals(q.getHeader("X-BlockWave"))) {
      error(r, 403, "En-tête de requête manquant.");
      return;
    }
    boolean login = Set.of("/api/auth/login", "/api/auth/register").contains(path);
    if (login && !allowed(q.getRemoteAddr())) {
      r.setHeader("Retry-After", "300");
      error(r, 429, "Trop de tentatives. Réessayez dans cinq minutes.");
      return;
    }
    if (!login && !path.equals("/api/health")) {
      String t = session(q);
      if (t == null || !t.matches("[0-9a-f]{64}")) {
        error(r, 401, "Connexion requise.");
        return;
      }
      try {
        q.setAttribute("wallet", remote.auth().addressOf(t));
        q.setAttribute("token", t);
      } catch (ServiceException e) {
        error(r, 401, "Session expirée.");
        return;
      } catch (Exception e) {
        error(r, 503, "Service indisponible.");
        return;
      }
    }
    chain.doFilter(q, r);
  }
}
