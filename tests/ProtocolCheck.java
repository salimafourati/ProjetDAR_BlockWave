import java.io.*;
import java.net.ServerSocket;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import tn.fss.blockwave.blockchain.*;
import tn.fss.blockwave.common.*;
import tn.fss.blockwave.node.*;

public final class ProtocolCheck {

  static void expect(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }

  static Block make(Blockchain c, Transaction... extras) {
    var txs = new ArrayList<Transaction>();
    txs.add(Transaction.system(Transaction.COINBASE, "MINER", Blockchain.REWARD));
    txs.addAll(List.of(extras));
    Block b = new Block(c.length(), c.last().getHash(), System.currentTimeMillis(), txs);
    b.mine(4);
    return b;
  }

  static int port() throws Exception {
    try (var s = new ServerSocket(0)) {
      return s.getLocalPort();
    }
  }

  static Process node(Path dir, int port, int sibling, String key, Path pub) throws Exception {
    var pb = new ProcessBuilder(
      Path.of(System.getProperty("java.home"), "bin", "java").toString(),
      "-cp",
      System.getProperty("java.class.path"),
      "tn.fss.blockwave.node.NodeMain"
    );
    var env = pb.environment();
    env.put("NODE_DATA", dir.toString());
    env.put("NODE_PORT", String.valueOf(port));
    env.put("ISSUER_PUBLIC", pub.toString());
    env.put("PEER_SECRET", key);
    env.put("SIBLING", sibling == 0 ? "" : "127.0.0.1:" + sibling);
    pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
    pb.redirectError(ProcessBuilder.Redirect.DISCARD);
    return pb.start();
  }

  static void awaitTip(PeerTransport tcp, String peer, String tip, int seconds) throws Exception {
    long until = System.nanoTime() + seconds * 1_000_000_000L;
    do {
      try {
        if (tcp.request(peer, "TIP").equals(tip)) return;
      } catch (IOException waiting) {}
      Thread.sleep(100);
    } while (System.nanoTime() < until);
    throw new AssertionError("Pointe inaccessible ou différente · " + peer);
  }

  public static void main(String[] args) throws Exception {
    Path dir = Path.of(args[0]);
    char[] pass = "Coffre de démonstration 21!".toCharArray();
    var web = Vault.open(Files.readString(dir.resolve("web.bw")), pass);
    var wire = Transaction.fromWire(Files.readString(dir.resolve("web.wire")));
    expect(
      wire.verifySignature() &&
        wire.getFrom().equals(CryptoUtil.addressOf(CryptoUtil.encodePublic(web.getPublic()))),
      "Signature Web Crypto"
    );
    var issuer = CryptoUtil.generateKeyPair();
    String pub = CryptoUtil.encodePublic(issuer.getPublic());
    Files.writeString(dir.resolve("java.bw"), Vault.seal(issuer, pass));
    Files.writeString(dir.resolve("java.address"), CryptoUtil.addressOf(pub));
    var c = new Blockchain(pub);
    var funded = Transaction.exchange(wire.getFrom(), 4_000_000, issuer);
    var unauthorized = Transaction.exchange(wire.getFrom(), 8_000_000, web);
    expect(
      c.filterValid(List.of(unauthorized, wire)).isEmpty(),
      "Émission étrangère et fonds insuffisants"
    );
    var first = make(c, funded);
    expect(c.addBlock(first), "Première émission");
    var second = make(c, wire);
    expect(c.addBlock(second), "Paiement signé");
    expect(
      c.balanceOf(wire.getTo()) == 2_000_001 && c.balanceOf(wire.getFrom()) == 1_999_999,
      "Soldes exacts"
    );
    expect(!c.addBlock(make(c, wire)), "Rejeu");
    expect(c.isValid(), "Chaîne valide");
    String altered = BlockWire.encode(second).replace(second.getMerkleRoot(), "0".repeat(64));
    try {
      BlockWire.decode(altered);
      throw new AssertionError("Merkle altéré accepté");
    } catch (IllegalArgumentException expected) {}
    var wrongProof = make(c);
    wrongProof.forceNonce(wrongProof.getNonce() + 1);
    expect(!c.addBlock(wrongProof), "Preuve altérée");
    var fork = new Blockchain(pub);
    expect(
      fork.replaceIfLonger(c.snapshot()) && !c.replaceIfLonger(fork.snapshot()),
      "Branche la plus longue"
    );
    System.out.println(
      "OK · ECDSA navigateur → Java, PoW, Merkle, émission, soldes, rejeu et branche"
    );
    var pubFile = dir.resolve("issuer.pub");
    Files.writeString(pubFile, pub);
    byte[] raw = new byte[32];
    new SecureRandom().nextBytes(raw);
    String key = HexFormat.of().formatHex(raw);
    var tcp = new PeerTransport(key);
    int a = port(),
      b = port();
    while (b == a) b = port();
    String ap = "127.0.0.1:" + a,
      bp = "127.0.0.1:" + b;
    var children = new ArrayList<Process>();
    try {
      var pa = node(dir.resolve("a"), a, 0, key, pubFile);
      children.add(pa);
      awaitTip(tcp, ap, "0 " + Blockchain.genesis().getHash(), 8);
      expect(
        tcp.request(ap, "PUSH\n" + BlockWire.encode(first)).equals("ACK " + first.getHash()),
        "Accusé du premier bloc"
      );
      expect(
        tcp.request(ap, "PUSH\n" + BlockWire.encode(second)).equals("ACK " + second.getHash()),
        "Accusé du second bloc"
      );
      expect(
        tcp.request(ap, "PUSH\n" + BlockWire.encode(second)).equals("ACK " + second.getHash()),
        "Accusé idempotent"
      );
      var pb = node(dir.resolve("b"), b, a, key, pubFile);
      children.add(pb);
      var tip = "2 " + second.getHash();
      awaitTip(tcp, bp, tip, 24);
      expect(
        BlockWire.decode(tcp.request(bp, "GET 2")).getHash().equals(second.getHash()),
        "Rattrapage par TCP"
      );
      try {
        new PeerTransport("00".repeat(32)).request(bp, "TIP");
        throw new AssertionError("HMAC incorrect accepté");
      } catch (IOException expected) {}
      pb.destroyForcibly().waitFor();
      children.add(node(dir.resolve("b"), b, 0, key, pubFile));
      awaitTip(tcp, bp, tip, 8);
      System.out.println(
        "OK · deux processus TCP, HMAC, accusé répété, rattrapage et redémarrage sur disque"
      );
    } finally {
      for (var p : children) p.destroyForcibly();
      for (var p : children) p.waitFor();
    }
  }
}
