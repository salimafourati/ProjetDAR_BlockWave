package tn.fss.blockwave.node;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import tn.fss.blockwave.blockchain.*;
import tn.fss.blockwave.common.*;

public final class Replica {

  private final Path directory;
  private final String issuer;
  private Blockchain chain;

  public Replica(Path directory, String issuer) throws IOException {
    this.directory = directory;
    this.issuer = issuer;
    chain = new Blockchain(issuer);
    Files.createDirectories(directory);
    if (!Files.exists(directory.resolve("HEAD"))) return;
    var back = new ArrayList<Block>();
    String hash = Files.readString(directory.resolve("HEAD")).trim();
    while (!hash.equals(Blockchain.genesis().getHash())) {
      if (!hash.matches("[0-9a-f]{64}")) throw new IOException("HEAD invalide");
      Block b = BlockWire.decode(Files.readString(directory.resolve(hash + ".bw")));
      if (
        !b.getHash().equals(hash) ||
        (!back.isEmpty() && b.getIndex() != back.getLast().getIndex() - 1)
      ) throw new IOException("Historique local incohérent");
      back.add(b);
      hash = b.getPreviousHash();
    }
    Collections.reverse(back);
    for (Block b : back) if (!chain.addBlock(b)) throw new IOException("Chaîne locale invalide");
  }

  private void atomic(Path file, String data) throws IOException {
    Path temp = Files.createTempFile(directory, "write-", ".tmp");
    try {
      Files.writeString(temp, data);
      try (FileChannel handle = FileChannel.open(temp, StandardOpenOption.WRITE)) {
        handle.force(true);
      }
      Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      try (FileChannel parent = FileChannel.open(directory, StandardOpenOption.READ)) {
        parent.force(true);
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  private void save(Block b) throws IOException {
    Path content = directory.resolve(b.getHash() + ".bw");
    if (!Files.exists(content)) atomic(content, BlockWire.encode(b));
  }

  public synchronized int height() {
    return chain.length() - 1;
  }

  public synchronized String command(String request) throws IOException {
    if (request.equals("TIP")) return height() + " " + chain.last().getHash();
    if (request.startsWith("GET ")) {
      int h = Integer.parseInt(request.substring(4));
      return h < 0 || h > height() ? "MISSING" : BlockWire.encode(chain.snapshot().get(h));
    }
    if (!request.startsWith("PUSH\n")) return "REJECT";
    Block b = BlockWire.decode(request.substring(5));
    if (b.getIndex() <= height()) {
      return b.getIndex() >= 0 && chain.snapshot().get(b.getIndex()).getHash().equals(b.getHash())
        ? "ACK " + b.getHash()
        : "REJECT";
    }
    if (!chain.canAppend(b)) return "REJECT";
    save(b);
    atomic(directory.resolve("HEAD"), b.getHash());
    if (!chain.addBlock(b)) throw new IllegalStateException("Validation concurrente");
    return "ACK " + b.getHash();
  }

  /** Reprise P2P, y compris une branche divergente, uniquement après validation intégrale. */
  public void catchUp(PeerTransport tcp, String peer) throws IOException {
    String[] tip = tcp.request(peer, "TIP").split(" ");
    int target = Integer.parseInt(tip[0]);
    if (target <= height()) return;
    Blockchain candidate = new Blockchain(issuer);
    for (int n = 1; n <= target; n++) {
      Block b = BlockWire.decode(tcp.request(peer, "GET " + n));
      if (!candidate.addBlock(b)) throw new IOException("Branche distante invalide");
    }
    if (!candidate.last().getHash().equals(tip[1])) return;
    synchronized (this) {
      if (candidate.length() <= chain.length()) return;
      for (Block b : candidate.snapshot()) if (b.getIndex() > 0) save(b);
      atomic(directory.resolve("HEAD"), candidate.last().getHash());
      chain = candidate;
    }
  }
}
