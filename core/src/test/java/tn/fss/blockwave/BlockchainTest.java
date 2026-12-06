package tn.fss.blockwave;

import static org.junit.jupiter.api.Assertions.*;

import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tn.fss.blockwave.blockchain.Block;
import tn.fss.blockwave.blockchain.Blockchain;
import tn.fss.blockwave.common.CryptoUtil;
import tn.fss.blockwave.common.Transaction;

class BlockchainTest {

  private final KeyPair issuer = CryptoUtil.generateKeyPair();
  private final String authority = CryptoUtil.encodePublic(issuer.getPublic());
  private static final String BOB = "b".repeat(40);

  private static Block mine(Blockchain c, List<Transaction> txs) {
    List<Transaction> all = new ArrayList<>();
    all.add(Transaction.system(Transaction.COINBASE, "MINER", Blockchain.REWARD));
    all.addAll(txs);
    Block b = new Block(c.length(), c.last().getHash(), System.currentTimeMillis(), all);
    b.mine(Blockchain.DIFFICULTY);
    return b;
  }

  @Test
  void minedHashStartsWithZeros() {
    Block b = new Block(1, "0", 1L, new ArrayList<>());
    b.mine(3);
    assertTrue(b.getHash().startsWith("000"));
  }

  @Test
  void paymentMovesBalance() {
    KeyPair kp = CryptoUtil.generateKeyPair();
    String pub = CryptoUtil.encodePublic(kp.getPublic()),
      alice = CryptoUtil.addressOf(pub);
    Blockchain c = new Blockchain(authority);
    assertTrue(
      c.addBlock(mine(c, List.of(Transaction.exchange(alice, 5 * Transaction.SATS, issuer))))
    );
    Transaction t = Transaction.unsigned(alice, BOB, 2 * Transaction.SATS, pub);
    t.sign(kp.getPrivate());
    assertTrue(c.addBlock(mine(c, List.of(t))));
    assertEquals(3 * Transaction.SATS, c.balanceOf(alice));
  }

  @Test
  void doubleSpendIsRejected() {
    KeyPair kp = CryptoUtil.generateKeyPair();
    String pub = CryptoUtil.encodePublic(kp.getPublic()),
      alice = CryptoUtil.addressOf(pub);
    Blockchain c = new Blockchain(authority);
    c.addBlock(mine(c, List.of(Transaction.exchange(alice, 5 * Transaction.SATS, issuer))));
    Transaction t = Transaction.unsigned(alice, BOB, 2 * Transaction.SATS, pub);
    t.sign(kp.getPrivate());
    assertTrue(c.addBlock(mine(c, List.of(t))));
    assertFalse(c.addBlock(mine(c, List.of(t))), "la meme transaction ne peut pas etre rejouee");
  }

  @Test
  void tamperedBlockIsRejected() {
    Blockchain c = new Blockchain(authority);
    Block b = mine(c, List.of());
    b.forceNonce(b.getNonce() + 1);
    assertFalse(c.addBlock(b));
  }

  @Test
  void unsignedOrForeignIssuanceIsRejected() {
    var chain = new Blockchain(authority);
    assertTrue(
      chain
        .filterValid(
          List.of(
            Transaction.system(Transaction.EXCHANGE, BOB, 5),
            Transaction.exchange(BOB, 4, CryptoUtil.generateKeyPair())
          )
        )
        .isEmpty()
    );
  }

  @Test
  void oddMerkleDuplicatesFinalLeaf() {
    var a = Transaction.exchange(BOB, 1, issuer);
    var b = Transaction.exchange(BOB, 2, issuer);
    var c = Transaction.exchange(BOB, 3, issuer);
    String left = CryptoUtil.sha256Hex(a.getId() + b.getId()),
      right = CryptoUtil.sha256Hex(c.getId() + c.getId());
    assertEquals(CryptoUtil.sha256Hex(left + right), Block.computeMerkleRoot(List.of(a, b, c)));
  }

  @Test
  void longestChainWins() {
    Blockchain a = new Blockchain(authority),
      b = new Blockchain(authority);
    a.addBlock(mine(a, List.of()));
    assertTrue(b.replaceIfLonger(a.snapshot()));
    assertEquals(a.length(), b.length());
  }
}
