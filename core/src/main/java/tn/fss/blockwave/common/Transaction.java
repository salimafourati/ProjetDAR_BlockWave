package tn.fss.blockwave.common;

import java.io.Serializable;
import java.security.PrivateKey;
import java.security.SecureRandom;

/**
 * Transaction : "from" envoie "amount" satoshis a "to".
 * Elle est signee (ECDSA) par le proprietaire de "from". Les montants sont en satoshis (1 BTC = 10^8).
 * Deux emetteurs speciaux : COINBASE (recompense de minage) et EXCHANGE (la plateforme "cree" les BTC achetes).
 */
public class Transaction implements Serializable {

  private static final long serialVersionUID = 1L;
  public static final String COINBASE = "COINBASE";
  public static final String EXCHANGE = "EXCHANGE";
  public static final long SATS = 100_000_000L;

  private final String from, to, pubKey;
  private final long amount, timestamp, nonce;
  private final String id;
  private String signature;

  private Transaction(
    String from,
    String to,
    long amount,
    String pubKey,
    long timestamp,
    long nonce,
    String signature
  ) {
    this.from = from;
    this.to = to;
    this.amount = amount;
    this.pubKey = pubKey;
    this.timestamp = timestamp;
    this.nonce = nonce;
    this.signature = signature;
    this.id = CryptoUtil.sha256Hex(
      from + "|" + to + "|" + amount + "|" + timestamp + "|" + nonce + "|" + pubKey
    );
  }

  /** Transaction utilisateur, a signer ensuite avec sign(). */
  public static Transaction unsigned(String from, String to, long amount, String pubKeyB64) {
    return new Transaction(
      from,
      to,
      amount,
      pubKeyB64,
      System.currentTimeMillis(),
      new SecureRandom().nextLong(),
      null
    );
  }

  /** Transaction systeme (COINBASE ou EXCHANGE), sans signature. */
  public static Transaction system(String from, String to, long amount) {
    return new Transaction(
      from,
      to,
      amount,
      "",
      System.currentTimeMillis(),
      new SecureRandom().nextLong(),
      null
    );
  }

  public static Transaction exchange(String to, long amount, java.security.KeyPair issuer) {
    Transaction t = unsigned(EXCHANGE, to, amount, CryptoUtil.encodePublic(issuer.getPublic()));
    t.sign(issuer.getPrivate());
    return t;
  }

  public boolean verifyIssuer(String expected) {
    return (
      EXCHANGE.equals(from) &&
      expected != null &&
      expected.equals(pubKey) &&
      signature != null &&
      CryptoUtil.verify(pubKey, id, signature)
    );
  }

  public void sign(PrivateKey key) {
    this.signature = CryptoUtil.sign(key, id);
  }

  public boolean isSystem() {
    return COINBASE.equals(from) || EXCHANGE.equals(from);
  }

  /** Verifie montant, adresse (= hash de la cle publique) et signature ECDSA. */
  public boolean verifySignature() {
    if (
      amount <= 0 || from == null || to == null || pubKey == null || from.equals(to)
    ) return false;
    if (
      !id.equals(
        CryptoUtil.sha256Hex(
          from + "|" + to + "|" + amount + "|" + timestamp + "|" + nonce + "|" + pubKey
        )
      )
    ) return false;
    if (
      !(
        to.matches("[0-9a-f]{40}") ||
        EXCHANGE.equals(to) ||
        (COINBASE.equals(from) && "MINER".equals(to))
      )
    ) return false;
    if (isSystem()) return true;
    return (
      signature != null &&
      from.equals(CryptoUtil.addressOf(pubKey)) &&
      CryptoUtil.verify(pubKey, id, signature)
    );
  }

  /** Format texte pour les messages JMS (TextMessage). */
  public String toWire() {
    return String.join(
      ";",
      from,
      to,
      Long.toString(amount),
      Long.toString(timestamp),
      Long.toString(nonce),
      pubKey.isEmpty() ? "-" : pubKey,
      signature == null ? "-" : signature
    );
  }

  public static Transaction fromWire(String s) {
    if (s == null || s.length() > 1800) throw new IllegalArgumentException(
      "Transaction trop longue"
    );
    String[] p = s.split(";", -1);
    if (p.length != 7) throw new IllegalArgumentException("Transaction mal formee");
    return new Transaction(
      p[0],
      p[1],
      Long.parseLong(p[2]),
      "-".equals(p[5]) ? "" : p[5],
      Long.parseLong(p[3]),
      Long.parseLong(p[4]),
      "-".equals(p[6]) ? null : p[6]
    );
  }

  public String getId() {
    return id;
  }

  public String getFrom() {
    return from;
  }

  public String getTo() {
    return to;
  }

  public long getAmount() {
    return amount;
  }

  public long getTimestamp() {
    return timestamp;
  }

  public double getAmountBtc() {
    return amount / (double) SATS;
  }

  @Override
  public String toString() {
    return (
      from.substring(0, Math.min(8, from.length())) +
      " -> " +
      to.substring(0, Math.min(8, to.length())) +
      " : " +
      getAmountBtc() +
      " BTC"
    );
  }
}
