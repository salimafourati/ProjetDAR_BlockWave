package tn.fss.blockwave.blockchain;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import tn.fss.blockwave.common.CryptoUtil;
import tn.fss.blockwave.common.Transaction;

/** Un bloc : transactions + racine de Merkle + hash du bloc precedent + preuve de travail (nonce). */
public class Block implements Serializable {

  private static final long serialVersionUID = 1L;

  private final int index;
  private final String previousHash;
  private final long timestamp;
  private final ArrayList<Transaction> transactions;
  private final String merkleRoot;
  private long nonce;
  private String hash;

  public Block(int index, String previousHash, long timestamp, List<Transaction> txs) {
    this.index = index;
    this.previousHash = previousHash;
    this.timestamp = timestamp;
    this.transactions = new ArrayList<>(txs);
    this.merkleRoot = computeMerkleRoot(this.transactions);
    this.hash = computeHash();
  }

  public static Block restore(
    int height,
    String previous,
    long time,
    long nonce,
    List<Transaction> txs
  ) {
    Block b = new Block(height, previous, time, txs);
    b.nonce = nonce;
    b.hash = b.computeHash();
    return b;
  }

  public String computeHash() {
    return CryptoUtil.sha256Hex(
      index + "|" + previousHash + "|" + timestamp + "|" + merkleRoot + "|" + nonce
    );
  }

  /** Preuve de travail : on cherche un nonce tel que le hash commence par 'difficulty' zeros. */
  public void mine(int difficulty) {
    String target = "0".repeat(difficulty);
    while (!hash.startsWith(target)) {
      nonce++;
      hash = computeHash();
    }
  }

  /** Arbre de Merkle : hash des paires de hash de transactions, jusqu'a une racine unique. */
  public static String computeMerkleRoot(List<Transaction> txs) {
    if (txs.isEmpty()) return CryptoUtil.sha256Hex("");
    List<String> layer = new ArrayList<>();
    for (Transaction t : txs) layer.add(t.getId());
    while (layer.size() > 1) {
      List<String> next = new ArrayList<>();
      for (int i = 0; i < layer.size(); i += 2) {
        String a = layer.get(i);
        String b = i + 1 < layer.size() ? layer.get(i + 1) : a;
        next.add(CryptoUtil.sha256Hex(a + b));
      }
      layer = next;
    }
    return layer.get(0);
  }

  public int getIndex() {
    return index;
  }

  public String getPreviousHash() {
    return previousHash;
  }

  public long getTimestamp() {
    return timestamp;
  }

  public List<Transaction> getTransactions() {
    return List.copyOf(transactions);
  }

  public String getMerkleRoot() {
    return merkleRoot;
  }

  public long getNonce() {
    return nonce;
  }

  public String getHash() {
    return hash;
  }

  /** Pour les tests uniquement : simule une falsification. */
  public void forceNonce(long n) {
    this.nonce = n;
  }
}
