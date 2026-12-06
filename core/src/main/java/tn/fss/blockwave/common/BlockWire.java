package tn.fss.blockwave.common;

import java.util.*;
import tn.fss.blockwave.blockchain.Block;

/** Codage délimité, borné et indépendant de la sérialisation native Java. */
public final class BlockWire {

  private BlockWire() {}

  public static String encode(Block b) {
    List<String> fields = new ArrayList<>(
      List.of(
        Integer.toString(b.getIndex()),
        b.getPreviousHash(),
        Long.toString(b.getTimestamp()),
        Long.toString(b.getNonce()),
        b.getHash(),
        b.getMerkleRoot()
      )
    );
    b.getTransactions().forEach(t -> fields.add(t.toWire()));
    return String.join("\n", fields);
  }

  public static Block decode(String text) {
    if (text == null || text.length() > 16_384) throw new IllegalArgumentException(
      "Taille du bloc"
    );
    String[] f = text.split("\n", -1);
    if (f.length < 6 || f.length > 12) throw new IllegalArgumentException("Format du bloc");
    var transfers = Arrays.stream(f, 6, f.length).map(Transaction::fromWire).toList();
    var b = Block.restore(
      Integer.parseInt(f[0]),
      f[1],
      Long.parseLong(f[2]),
      Long.parseLong(f[3]),
      transfers
    );
    if (
      !b.getHash().equals(f[4]) || !b.getMerkleRoot().equals(f[5])
    ) throw new IllegalArgumentException("Empreinte ou racine Merkle invalide");
    return b;
  }
}
