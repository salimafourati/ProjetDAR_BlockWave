package tn.fss.blockwave.engine;

import static tn.fss.blockwave.engine.Db.*;

import java.math.*;
import java.net.URI;
import java.net.http.*;
import java.rmi.*;
import java.rmi.server.UnicastRemoteObject;
import java.security.KeyPair;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import tn.fss.blockwave.common.*;

public final class Payments extends UnicastRemoteObject implements PaymentService {

  public static final long MAX_SATS = 2_100_000_000_000_000L;
  final Db db;
  final Auth auth;
  final KeyPair issuer;
  private final HttpClient riskHttp = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(2))
    .build();

  public Payments(Db db, Auth auth, KeyPair issuer) throws RemoteException {
    super(1100);
    this.db = db;
    this.auth = auth;
    this.issuer = issuer;
  }

  public static long cents(long sats, long price, boolean buy) {
    if (
      sats <= 0 || sats > MAX_SATS || price <= 0 || price > 100_000_000_000L
    ) throw new IllegalArgumentException("Montant hors limites.");
    try {
      long n = BigDecimal.valueOf(sats)
        .multiply(BigDecimal.valueOf(price))
        .divide(
          BigDecimal.valueOf(Transaction.SATS),
          0,
          buy ? RoundingMode.CEILING : RoundingMode.FLOOR
        )
        .longValueExact();
      if (n < 1) throw new IllegalArgumentException("Montant inférieur à un centime.");
      return n;
    } catch (ArithmeticException e) {
      throw new IllegalArgumentException("Montant hors limites.");
    }
  }

  static long price(Connection c) throws SQLException {
    return one(c, "SELECT price_cents FROM price_tick ORDER BY id DESC LIMIT 1", r -> r.getLong(1));
  }

  record Funds(long sat, long cash) {}

  static Funds funds(Connection c, String owner) throws SQLException {
    var f = one(
      c,
      "SELECT sat-held_sat,cash-held_cash FROM wallet WHERE address=? FOR UPDATE",
      r -> new Funds(r.getLong(1), r.getLong(2)),
      owner
    );
    if (f == null) throw new IllegalArgumentException("Portefeuille inconnu.");
    return f;
  }

  private int risk(long exposure, long available, boolean trading) {
    long ratio = BigDecimal.valueOf(exposure)
      .multiply(BigDecimal.valueOf(10000))
      .divide(BigDecimal.valueOf(Math.max(1, available)), 0, RoundingMode.CEILING)
      .min(BigDecimal.valueOf(10000))
      .longValue();
    try {
      URI url = URI.create(
        env("RISK_URL") + "/risk?bps=" + ratio + "&trading=" + (trading ? 1 : 0)
      );
      var response = riskHttp.send(
        HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(3)).GET().build(),
        HttpResponse.BodyHandlers.ofString()
      );
      if (response.statusCode() != 200) throw new IllegalStateException();
      int n = Integer.parseInt(response.body().trim());
      if (n < 0 || n > 100) throw new IllegalStateException();
      return n;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Service de risque interrompu", e);
    } catch (Exception e) {
      throw new IllegalStateException("Service de risque indisponible", e);
    }
  }

  public int assess(String token, long sats, String kind) throws ServiceException {
    String me = auth.addressOf(token);
    if (
      sats <= 0 || sats > MAX_SATS || !Set.of("BUY", "SELL", "TRANSFER").contains(kind)
    ) throw new ServiceException("Paramètres de risque invalides.");
    try {
      return db.tx(c -> {
        Funds f = funds(c, me);
        return kind.equals("BUY")
          ? risk(cents(sats, price(c), true), f.cash(), true)
          : risk(sats, f.sat(), kind.equals("SELL"));
      });
    } catch (IllegalArgumentException e) {
      throw new ServiceException(e.getMessage());
    }
  }

  public String send(String token, Transaction signed) throws ServiceException {
    return signed(token, signed, false);
  }

  String signed(String token, Transaction t, boolean sale) throws ServiceException {
    String owner = auth.addressOf(token);
    if (
      t == null ||
      t.isSystem() ||
      !owner.equals(t.getFrom()) ||
      !t.verifySignature() ||
      t.getAmount() > MAX_SATS ||
      sale != Transaction.EXCHANGE.equals(t.getTo())
    ) throw new ServiceException("Signature, montant ou destinataire invalide.");
    UUID request = UUID.nameUUIDFromBytes(
      t.getId().getBytes(java.nio.charset.StandardCharsets.US_ASCII)
    );
    try {
      return db.tx(c -> accept(c, owner, t, request, sale ? "SELL" : "TRANSFER", price(c)));
    } catch (IllegalArgumentException e) {
      throw new ServiceException(e.getMessage());
    }
  }

  /** Point unique d'admission, utilisé aussi par les achats marché et limite. */
  String accept(
    Connection c,
    String owner,
    Transaction t,
    UUID request,
    String kind,
    long price
  ) throws SQLException {
    Funds f = funds(c, owner);
    record Old(String id, String kind, long sats) {}
    Old old = one(
      c,
      "SELECT id,kind,sats FROM ledger_tx WHERE owner=? AND client_id=?",
      r -> new Old(r.getString(1), r.getString(2), r.getLong(3)),
      owner,
      request
    );
    if (old != null) {
      if (
        !kind.equals(old.kind()) || old.sats() != t.getAmount()
      ) throw new IllegalArgumentException("Identifiant de requête déjà utilisé.");
      return old.id();
    }
    boolean buy = kind.equals("BUY"),
      trade = !kind.equals("TRANSFER");
    long sat = t.getAmount(),
      fiat = trade ? cents(sat, price, buy) : 0;
    if (
      sat <= 0 ||
      sat > MAX_SATS ||
      !t.verifySignature() ||
      (buy && !t.verifyIssuer(CryptoUtil.encodePublic(issuer.getPublic())))
    ) throw new IllegalArgumentException("Transaction invalide.");
    if (buy ? fiat > f.cash() : sat > f.sat()) throw new IllegalArgumentException(
      "Solde disponible insuffisant."
    );
    int score = risk(buy ? fiat : sat, buy ? f.cash() : f.sat(), trade);
    exec(
      c,
      "UPDATE wallet SET held_sat=held_sat+?,held_cash=held_cash+? WHERE address=?",
      buy ? 0 : sat,
      buy ? fiat : 0,
      owner
    );
    exec(
      c,
      "INSERT INTO ledger_tx(id,owner,client_id,kind,sender,recipient,sats,cents,price_cents,risk,wire,status) VALUES(?,?,?,?,?,?,?,?,?,?,?,'QUEUED')",
      t.getId(),
      owner,
      request,
      kind,
      t.getFrom(),
      t.getTo(),
      sat,
      fiat,
      price,
      score,
      t.toWire()
    );
    event(c, "txPending", null, t.getId());
    return t.getId();
  }
}
