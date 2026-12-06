package tn.fss.blockwave.engine;

import static tn.fss.blockwave.engine.Db.*;

import java.math.*;
import java.rmi.*;
import java.rmi.server.UnicastRemoteObject;
import java.sql.*;
import java.util.*;
import tn.fss.blockwave.common.*;

public final class Trades extends UnicastRemoteObject implements TradingService {

  private final Payments pay;

  private record Order(UUID id, String owner, long sats, long limit, long hold, String status) {}

  public Trades(Payments p) throws RemoteException {
    super(1100);
    pay = p;
  }

  public double getPrice() {
    return pay.db.tx(Payments::price) / 100.0;
  }

  public double getUsdBalance(String token) throws ServiceException {
    String a = pay.auth.addressOf(token);
    return (
      pay.db.tx(c -> one(c, "SELECT cash FROM wallet WHERE address=?", r -> r.getLong(1), a)) /
      100.0
    );
  }

  private static long scale(double n, int scale) throws ServiceException {
    try {
      return BigDecimal.valueOf(n).movePointRight(scale).longValueExact();
    } catch (IllegalArgumentException | ArithmeticException e) {
      throw new ServiceException("Précision ou montant invalide.");
    }
  }

  public String buy(String token, double btc) throws ServiceException {
    return place(token, scale(btc, 8), 0, UUID.randomUUID().toString());
  }

  public String limitBuy(String token, double btc, double usd) throws ServiceException {
    long limit = scale(usd, 2);
    if (limit <= 0) throw new ServiceException("Limite positive requise.");
    return place(token, scale(btc, 8), limit, UUID.randomUUID().toString());
  }

  public String sell(String token, Transaction t) throws ServiceException {
    return pay.signed(token, t, true);
  }

  public String place(
    String token,
    long sats,
    long limit,
    String requestId
  ) throws ServiceException {
    String owner = pay.auth.addressOf(token);
    try {
      UUID request = UUID.fromString(requestId);
      if (sats < 1 || sats > Payments.MAX_SATS || limit < 0) throw new IllegalArgumentException(
        "Montant ou limite invalide."
      );
      return pay.db.tx(c -> {
        var f = Payments.funds(c, owner);
        Order old = one(
          c,
          "SELECT id,owner,sats,limit_cents,hold_cents,status FROM limit_order WHERE owner=? AND client_id=?",
          Trades::order,
          owner,
          request
        );
        if (old != null) {
          if (old.sats != sats || old.limit != limit) throw new IllegalArgumentException(
            "Requête déjà utilisée."
          );
          return old.id.toString();
        }
        if (limit == 0) return pay.accept(
          c,
          owner,
          Transaction.exchange(owner, sats, pay.issuer),
          request,
          "BUY",
          Payments.price(c)
        );
        if (
          one(
            c,
            "SELECT id FROM ledger_tx WHERE owner=? AND client_id=?",
            r -> r.getString(1),
            owner,
            request
          ) != null
        ) throw new IllegalArgumentException("Requête déjà utilisée.");
        long hold = Payments.cents(sats, limit, true);
        if (hold > f.cash()) throw new IllegalArgumentException(
          "Solde USD disponible insuffisant."
        );
        UUID id = UUID.randomUUID();
        exec(c, "UPDATE wallet SET held_cash=held_cash+? WHERE address=?", hold, owner);
        exec(
          c,
          "INSERT INTO limit_order(id,owner,client_id,sats,limit_cents,hold_cents,status) VALUES(?,?,?,?,?,?,'OPEN')",
          id,
          owner,
          request,
          sats,
          limit,
          hold
        );
        return id.toString();
      });
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new ServiceException(e.getMessage() == null ? "Requête invalide." : e.getMessage());
    }
  }

  private static Order order(ResultSet r) throws SQLException {
    return new Order(
      r.getObject(1, UUID.class),
      r.getString(2),
      r.getLong(3),
      r.getLong(4),
      r.getLong(5),
      r.getString(6)
    );
  }

  private Order load(Connection c, UUID id, String owner) throws SQLException {
    Payments.funds(c, owner);
    return one(
      c,
      "SELECT id,owner,sats,limit_cents,hold_cents,status FROM limit_order WHERE id=? AND owner=? FOR UPDATE",
      Trades::order,
      id,
      owner
    );
  }

  public void cancel(String token, String id) throws ServiceException {
    String owner = pay.auth.addressOf(token);
    try {
      pay.db.tx(c -> {
        Order o = load(c, UUID.fromString(id), owner);
        if (o == null || !o.status.equals("OPEN")) throw new IllegalArgumentException(
          "Ordre absent ou déjà traité."
        );
        exec(c, "UPDATE wallet SET held_cash=held_cash-? WHERE address=?", o.hold, owner);
        exec(c, "UPDATE limit_order SET status='CANCELLED' WHERE id=?", o.id);
        return null;
      });
    } catch (IllegalArgumentException e) {
      throw new ServiceException(e.getMessage());
    }
  }

  public void match() {
    var open = pay.db.tx(c ->
      rows(
        c,
        "SELECT id,owner,sats,limit_cents,hold_cents,status FROM limit_order WHERE status='OPEN' AND limit_cents>=? ORDER BY created_at LIMIT 50",
        Trades::order,
        Payments.price(c)
      )
    );
    for (Order row : open)
      pay.db.tx(c -> {
        Order o = load(c, row.id, row.owner);
        long p = Payments.price(c);
        if (o != null && o.status.equals("OPEN") && p <= o.limit) {
          exec(c, "UPDATE wallet SET held_cash=held_cash-? WHERE address=?", o.hold, o.owner);
          String id = pay.accept(
            c,
            o.owner,
            Transaction.exchange(o.owner, o.sats, pay.issuer),
            o.id,
            "BUY",
            p
          );
          exec(c, "UPDATE limit_order SET status='EXECUTED',tx_id=? WHERE id=?", id, o.id);
        }
        return null;
      });
  }
}
