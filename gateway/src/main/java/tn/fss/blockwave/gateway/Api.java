package tn.fss.blockwave.gateway;

import com.google.zxing.*;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import jakarta.servlet.http.*;
import java.io.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tn.fss.blockwave.common.*;

@RestController
@RequestMapping("/api")
public class Api {

  record Credentials(String username, String password, String publicKey, String proof) {}

  record Wire(String wire) {}

  record Trade(
          String side,
          long sats,
          long limitCents,
          String requestId,
          String wire
  ) {}

  record Risk(long sats, String kind) {}

  private final ReadModel read;
  private final RemoteApi remote;
  private final Live live;

  public Api(ReadModel read, RemoteApi remote, Live live) {
    this.read = read;
    this.remote = remote;
    this.live = live;
  }

  private static String me(HttpServletRequest q) {
    return (String) q.getAttribute("wallet");
  }

  private static String token(HttpServletRequest q) {
    return (String) q.getAttribute("token");
  }

  private static void cookie(HttpServletResponse response, String value, int age) {
    boolean secure = Boolean.parseBoolean(System.getenv().getOrDefault("COOKIE_SECURE", "true"));
    response.addHeader(
      "Set-Cookie",
      ResponseCookie.from(Guard.COOKIE, value)
        .path("/")
        .httpOnly(true)
        .secure(secure)
        .sameSite("Strict")
        .maxAge(age)
        .build()
        .toString()
    );
  }

  @GetMapping("/health")
  public Map<String, Object> health() throws Exception {
    return Map.of("status", "up", "height", remote.wallet().getChainHeight());
  }

  @PostMapping("/auth/register")
  @ResponseStatus(HttpStatus.CREATED)
  public Map<String, String> register(@RequestBody Credentials p) throws Exception {
    remote.auth().register(p.username, p.password, p.publicKey, p.proof);
    return Map.of("address", CryptoUtil.addressOf(p.publicKey));
  }

  @PostMapping("/auth/login")
  public Map<String, String> login(
    @RequestBody Credentials p,
    HttpServletResponse r
  ) throws Exception {
    var auth = remote.auth();
    String t;
    try {
      t = auth.login(p.username, p.password);
    } catch (ServiceException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
    }
    String addr = auth.addressOf(t);
    cookie(r, t, 28800);
    return Map.of("address", addr, "username", p.username.strip().toLowerCase(Locale.ROOT));
  }

  @PostMapping("/auth/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(HttpServletRequest q, HttpServletResponse r) throws Exception {
    var t = token(q);
    remote.auth().logout(t);
    live.revoke(t);
    cookie(r, "", 0);
  }

  @GetMapping("/wallet")
  public Object wallet(HttpServletRequest q) {
    return read.wallet(me(q));
  }

  @GetMapping(value = "/wallet/qr.png", produces = "image/png")
  public byte[] qr(HttpServletRequest q) throws Exception {
    var png = new ByteArrayOutputStream();
    var matrix = new MultiFormatWriter().encode(me(q), BarcodeFormat.QR_CODE, 280, 280);
    MatrixToImageWriter.writeToStream(matrix, "PNG", png);
    return png.toByteArray();
  }

  @GetMapping("/transactions")
  public Object history(
    HttpServletRequest q,
    @RequestParam(defaultValue = "0") int offset,
    @RequestParam(defaultValue = "30") int limit
  ) {
    return read.history(me(q), offset, limit);
  }

  @GetMapping("/orders")
  public Object orders(HttpServletRequest q) {
    return read.orders(me(q));
  }

  @GetMapping("/notifications")
  public Object notices(HttpServletRequest q, @RequestParam(defaultValue = "0") long after) {
    return read.notices(me(q), after);
  }

  @GetMapping("/network")
  public Object network() {
    return read.network();
  }

  @GetMapping("/market")
  public Object market(@RequestParam(defaultValue = "1h") String range) {
    return read.market(range);
  }

  @PostMapping("/payments")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Object send(HttpServletRequest q, @RequestBody Wire p) throws Exception {
    return Map.of("id", remote.pay().send(token(q), Transaction.fromWire(p.wire)));
  }

  @PostMapping("/risk")
  public Object risk(HttpServletRequest q, @RequestBody Risk r) throws Exception {
    return Map.of("score", remote.pay().assess(token(q), r.sats, r.kind));
  }

  @PostMapping("/trades")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Object trade(HttpServletRequest q, @RequestBody Trade p) throws Exception {
    String id = switch (p.side == null ? "" : p.side) {
      case "BUY" -> remote.trade().place(token(q), p.sats, 0, p.requestId);
      case "LIMIT_BUY" -> {
        if (p.limitCents <= 0) throw new IllegalArgumentException("Prix limite positif requis.");
        yield remote.trade().place(token(q), p.sats, p.limitCents, p.requestId);
      }
      case "SELL" -> remote.trade().sell(token(q), Transaction.fromWire(p.wire));
      default -> throw new IllegalArgumentException("Type d'ordre invalide.");
    };
    return Map.of("id", id);
  }

  @DeleteMapping("/orders/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void cancel(HttpServletRequest q, @PathVariable String id) throws Exception {
    remote.trade().cancel(token(q), id);
  }

  @GetMapping(value = "/reports/wallet", produces = "text/xml")
  public String report(
    HttpServletRequest q,
    @RequestParam LocalDate from,
    @RequestParam LocalDate to
  ) throws Exception {
    if (to.isBefore(from) || to.isAfter(from.plusDays(366))) throw new IllegalArgumentException(
      "Période invalide."
    );
    String xml =
      "<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/' xmlns:r='urn:tn:fss:blockwave:reporting:v1'><s:Body><r:GetWalletReportRequest><r:from>" +
      from +
      "</r:from><r:to>" +
      to +
      "</r:to></r:GetWalletReportRequest></s:Body></s:Envelope>";
    var req = HttpRequest.newBuilder(URI.create(System.getenv("REPORT_URL")))
      .timeout(Duration.ofSeconds(5))
      .header("Content-Type", "text/xml; charset=UTF-8")
      .header("SOAPAction", "\"urn:blockwave:GetWalletReport\"")
      .header("Authorization", "Bearer " + token(q))
      .POST(HttpRequest.BodyPublishers.ofString(xml))
      .build();
    var result = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(2))
      .build()
      .send(req, HttpResponse.BodyHandlers.ofString());
    if (result.statusCode() != 200) throw new ResponseStatusException(
      HttpStatus.BAD_GATEWAY,
      "Reporting SOAP indisponible."
    );
    return result.body();
  }
}
