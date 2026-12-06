package tn.fss.blockwave.blockchain;

import java.util.*;
import tn.fss.blockwave.common.Transaction;

/**
 * La chaine de blocs d'un noeud. Toutes les methodes publiques sont synchronisees
 * (plusieurs threads : mineur, reseau P2P, services RMI).
 * Regles : PoW valide, chainage des hash, Merkle correct, signatures valides,
 * solde suffisant, pas de double depense (id de transaction unique), une seule recompense par bloc.
 */
public class Blockchain {

  public static final int DIFFICULTY = 4; // 4 zeros hexa : ~65 000 essais, quelques ms
  public static final long REWARD = Transaction.SATS; // 1 BTC par bloc

  /** Etat derive de la chaine : soldes et ids de transactions deja vus. */
  private static final class State {

    final Map<String, Long> bal = new HashMap<>();
    final Set<String> ids = new HashSet<>();

    State copy() {
      State s = new State();
      s.bal.putAll(bal);
      s.ids.addAll(ids);
      return s;
    }
  }

  private final List<Block> chain = new ArrayList<>();
  private State state = new State();

  private final String issuer;

  public Blockchain(String issuer) {
    this.issuer = java.util.Objects.requireNonNull(issuer);
    chain.add(genesis());
  }

  /** Bloc genesis identique sur tous les noeuds (timestamp fixe, pas de transaction). */
  public static Block genesis() {
    return new Block(0, "0", 1_700_000_000_000L, new ArrayList<>());
  }

  // ---------- regles de validation ----------

  private boolean applyTx(Transaction tx, State st) {
    if (!tx.verifySignature() || st.ids.contains(tx.getId())) return false;
    if (Transaction.EXCHANGE.equals(tx.getFrom()) && !tx.verifyIssuer(issuer)) return false;
    if (st.bal.getOrDefault(tx.getTo(), 0L) > Long.MAX_VALUE - tx.getAmount()) return false;
    if (!tx.isSystem()) {
      long b = st.bal.getOrDefault(tx.getFrom(), 0L);
      if (b < tx.getAmount()) return false; // solde insuffisant
      st.bal.put(tx.getFrom(), b - tx.getAmount());
    }
    st.bal.merge(tx.getTo(), tx.getAmount(), Long::sum);
    st.ids.add(tx.getId());
    return true;
  }

  private boolean applyBlock(Block b, Block prev, State st) {
    if (b.getIndex() != prev.getIndex() + 1) return false;
    if (!b.getPreviousHash().equals(prev.getHash())) return false;
    if (!b.getHash().equals(b.computeHash())) return false;
    if (!b.getHash().startsWith("0".repeat(DIFFICULTY))) return false;
    if (!b.getMerkleRoot().equals(Block.computeMerkleRoot(b.getTransactions()))) return false;
    if (
      b.getTransactions().isEmpty() ||
      b.getTransactions().size() > 6 ||
      !Transaction.COINBASE.equals(b.getTransactions().get(0).getFrom())
    ) return false;
    int coinbase = 0;
    for (Transaction tx : b.getTransactions()) {
      if (Transaction.COINBASE.equals(tx.getFrom())) {
        if (++coinbase > 1 || tx.getAmount() != REWARD || !"MINER".equals(tx.getTo())) return false;
      }
      if (!applyTx(tx, st)) return false;
    }
    return true;
  }

  // ---------- operations ----------

  public synchronized boolean canAppend(Block b) {
    return applyBlock(b, last(), state.copy());
  }

  /** Ajoute un bloc s'il prolonge la chaine et respecte toutes les regles. */
  public synchronized boolean addBlock(Block b) {
    State st = state.copy();
    if (!applyBlock(b, last(), st)) return false;
    chain.add(b);
    state = st;
    return true;
  }

  /** Filtre les transactions qui seraient valides (dans l'ordre) si on minait maintenant. */
  public synchronized List<Transaction> filterValid(List<Transaction> candidates) {
    State st = state.copy();
    List<Transaction> ok = new ArrayList<>();
    for (Transaction t : candidates)
      if (!t.isSystem() || Transaction.EXCHANGE.equals(t.getFrom())) {
        if (applyTx(t, st)) ok.add(t);
      }
    return ok;
  }

  /** Regle de consensus : on adopte la chaine valide la plus longue. */
  public synchronized boolean replaceIfLonger(List<Block> other) {
    if (other == null || other.size() <= chain.size()) return false;
    Block g = other.get(0);
    if (
      !g.getHash().equals(genesis().getHash()) ||
      !g.getHash().equals(g.computeHash()) ||
      !g.getTransactions().isEmpty()
    ) return false;
    State st = new State();
    for (int i = 1; i < other.size(); i++) {
      if (!applyBlock(other.get(i), other.get(i - 1), st)) return false;
    }
    chain.clear();
    chain.addAll(other);
    state = st;
    return true;
  }

  public synchronized boolean isValid() {
    State st = new State();
    for (int i = 1; i < chain.size(); i++) if (
      !applyBlock(chain.get(i), chain.get(i - 1), st)
    ) return false;
    return true;
  }

  public synchronized long balanceOf(String address) {
    return state.bal.getOrDefault(address, 0L);
  }

  public synchronized boolean contains(String txId) {
    return state.ids.contains(txId);
  }

  public synchronized Block last() {
    return chain.get(chain.size() - 1);
  }

  public synchronized int length() {
    return chain.size();
  }

  public synchronized ArrayList<Block> snapshot() {
    return new ArrayList<>(chain);
  }

  public synchronized List<Transaction> historyOf(String address) {
    List<Transaction> out = new ArrayList<>();
    for (Block b : chain)
      for (Transaction t : b.getTransactions())
        if (address.equals(t.getFrom()) || address.equals(t.getTo())) out.add(t);
    return out;
  }
}
