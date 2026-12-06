package tn.fss.blockwave.engine;

import static tn.fss.blockwave.engine.Db.*;

import java.sql.*;
import java.util.*;
import tn.fss.blockwave.blockchain.*;
import tn.fss.blockwave.common.*;
import tn.fss.blockwave.messaging.Bus;
import tn.fss.blockwave.node.PeerTransport;

public final class Mining {

  private final Db db;
  private final String issuer;
  private final Bus bus;
  private final List<String> peers;
  private final PeerTransport tcp;

  record Entry(String id, String kind, String owner, String to, long sat, long cash) {}

  public Mining(Db db, String issuer, Bus bus, List<String> peers, PeerTransport tcp) {
    if (
      peers.isEmpty() || new HashSet<>(peers).size() != peers.size()
    ) throw new IllegalArgumentException("Pairs distincts requis");
    this.db = db;
    this.issuer = issuer;
    this.bus = bus;
    this.peers = List.copyOf(peers);
    this.tcp = tcp;
    db.tx(c -> {
      store(c, Blockchain.genesis());
      load(c);
      for (String p : peers)
        exec(c, "INSERT INTO peer_cursor(name) VALUES(?) ON CONFLICT DO NOTHING", p);
      return null;
    });
  }

  private static void store(Connection c, Block b) throws SQLException {
    exec(
      c,
      "INSERT INTO ledger_block(height,hash,previous_hash,merkle,nonce,stamp,tx_count,payload) VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(height) DO NOTHING",
      b.getIndex(),
      b.getHash(),
      b.getPreviousHash(),
      b.getMerkleRoot(),
      b.getNonce(),
      b.getTimestamp(),
      b.getTransactions().size(),
      BlockWire.encode(b)
    );
  }

  private Blockchain load(Connection c) throws SQLException {
    var chain = new Blockchain(issuer);
    for (String wire : rows(c, "SELECT payload FROM ledger_block ORDER BY height", r ->
      r.getString(1)
    )) {
      var b = BlockWire.decode(wire);
      if (b.getIndex() == 0) {
        if (!wire.equals(BlockWire.encode(Blockchain.genesis()))) throw new IllegalStateException(
          "Genèse invalide"
        );
      } else if (!chain.addBlock(b)) throw new IllegalStateException("Chaîne persistée invalide");
    }
    return chain;
  }

  public void mine(List<String> ids) {
    db.tx(c -> {
      one(c, "SELECT pg_advisory_xact_lock(31415926)", r -> true);
      var candidates = new ArrayList<Transaction>();
      for (String id : new LinkedHashSet<>(ids)) {
        if (id == null || !id.matches("[0-9a-f]{64}")) continue;
        String wire = one(
          c,
          "SELECT wire FROM ledger_tx WHERE id=? AND status='QUEUED' FOR UPDATE",
          r -> r.getString(1),
          id
        );
        if (wire != null) {
          var tx = Transaction.fromWire(wire);
          if (!tx.getId().equals(id)) throw new IllegalStateException("ID incohérent");
          candidates.add(tx);
        }
      }
      if (candidates.isEmpty()) return null;
      var chain = load(c);
      var valid = chain.filterValid(candidates);
      for (Transaction t : candidates)
        if (!valid.contains(t)) {
          var e = entry(c, t.getId());
          release(c, e);
          exec(c, "UPDATE ledger_tx SET status='REJECTED' WHERE id=?", e.id);
        }
      if (valid.isEmpty()) return null;
      var txs = new ArrayList<Transaction>();
      txs.add(Transaction.system(Transaction.COINBASE, "MINER", Blockchain.REWARD));
      txs.addAll(valid);
      Block block = new Block(
        chain.length(),
        chain.last().getHash(),
        System.currentTimeMillis(),
        txs
      );
      block.mine(Blockchain.DIFFICULTY);
      if (!chain.addBlock(block)) throw new IllegalStateException("Bloc refusé par le consensus");
      store(c, block);
      for (var t : valid)
        exec(
          c,
          "UPDATE ledger_tx SET height=?, status='MINED' WHERE id=?",
          block.getIndex(),
          t.getId()
        );
      return null;
    });
  }

  private static Entry entry(Connection c, String id) throws SQLException {
    return one(
      c,
      "SELECT id,kind,owner,recipient,sats,cents FROM ledger_tx WHERE id=?",
      r ->
        new Entry(
          r.getString(1),
          r.getString(2),
          r.getString(3),
          r.getString(4),
          r.getLong(5),
          r.getLong(6)
        ),
      id
    );
  }

  private static void release(Connection c, Entry e) throws SQLException {
    boolean buy = e.kind.equals("BUY");
    exec(
      c,
      "UPDATE wallet SET held_sat=held_sat-?,held_cash=held_cash-? WHERE address=?",
      buy ? 0 : e.sat,
      buy ? e.cash : 0,
      e.owner
    );
  }

  private static void notice(Connection c, Entry e, String addr, int height) throws SQLException {
    String msg =
      (e.kind.equals("BUY")
        ? "Achat"
        : e.kind.equals("SELL")
          ? "Vente"
          : addr.equals(e.owner)
            ? "Envoi"
            : "Réception") +
      " confirmé · bloc " +
      height;
    Long n = one(
      c,
      "INSERT INTO member_notice(owner,tx_id,message) VALUES(?,?,?) ON CONFLICT DO NOTHING RETURNING id",
      r -> r.getLong(1),
      addr,
      e.id,
      msg
    );
    if (n != null) event(c, "notifications", addr, n.toString());
  }

  private static void settle(Connection c, Entry e, int h) throws SQLException {
    release(c, e);
    if (e.kind.equals("BUY")) exec(
      c,
      "UPDATE wallet SET sat=sat+?,cash=cash-? WHERE address=?",
      e.sat,
      e.cash,
      e.owner
    );
    else {
      exec(
        c,
        "UPDATE wallet SET sat=sat-?,cash=cash+? WHERE address=?",
        e.sat,
        e.kind.equals("SELL") ? e.cash : 0,
        e.owner
      );
      if (e.kind.equals("TRANSFER")) {
        exec(
          c,
          "INSERT INTO wallet(address,sat) VALUES(?,?) ON CONFLICT(address) DO UPDATE SET sat=wallet.sat+EXCLUDED.sat",
          e.to,
          e.sat
        );
        notice(c, e, e.to, h);
      }
    }
    exec(c, "UPDATE ledger_tx SET status='CONFIRMED' WHERE id=?", e.id);
    notice(c, e, e.owner, h);
  }

  private void sync(String peer) throws Exception {
    String[] tip = tcp.request(peer, "TIP").split(" ");
    int n = Integer.parseInt(tip[0]);
    String hash = db.tx(c ->
      one(c, "SELECT hash FROM ledger_block WHERE height=?", r -> r.getString(1), n)
    );
    if (hash == null || !hash.equals(tip[1])) throw new IllegalStateException(
      "Branche du pair différente du registre canonique"
    );
    int height = n;
    var blocks = db.tx(c ->
      rows(
        c,
        "SELECT payload FROM ledger_block WHERE height>? ORDER BY height LIMIT 24",
        r -> r.getString(1),
        n
      )
    );
    for (String raw : blocks) {
      Block b = BlockWire.decode(raw);
      if (
        !tcp.request(peer, "PUSH\n" + raw).equals("ACK " + b.getHash())
      ) throw new IllegalStateException("Bloc refusé");
      height = b.getIndex();
    }
    final int ack = height;
    db.tx(c -> exec(c, "UPDATE peer_cursor SET height=?,seen_at=now() WHERE name=?", ack, peer));
  }

  public void replicate() {
    for (String peer : peers)
      try {
        sync(peer);
      } catch (Exception e) {
        System.err.println("Réplication " + peer + " : " + e.getMessage());
      }
    db.tx(c -> {
      int h = Integer.MAX_VALUE;
      for (String p : peers)
        h = Math.min(h, one(c, "SELECT height FROM peer_cursor WHERE name=?", r -> r.getInt(1), p));
      var ids = rows(
        c,
        "SELECT id,height FROM ledger_tx WHERE status='MINED' AND height<=? ORDER BY height,created_at,id LIMIT 100 FOR UPDATE",
        r -> Map.entry(r.getString(1), r.getInt(2)),
        h
      );
      for (var row : ids) settle(c, entry(c, row.getKey()), row.getValue());
      return null;
    });
  }

  public void dispatch() {
    db.tx(c -> {
      record Event(long id, String name, String who, String body) {}
      var batch = rows(
        c,
        "SELECT id,destination,audience,body FROM outbox ORDER BY id LIMIT 50 FOR UPDATE SKIP LOCKED",
        r -> new Event(r.getLong(1), r.getString(2), r.getString(3), r.getString(4))
      );
      for (var e : batch) {
        bus.send(e.name, e.who, e.body);
        exec(c, "DELETE FROM outbox WHERE id=?", e.id);
      }
      return null;
    });
  }
}
