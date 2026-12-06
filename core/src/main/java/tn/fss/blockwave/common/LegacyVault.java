package tn.fss.blockwave.common;

import java.nio.file.*;
import java.security.KeyPair;
import java.util.Arrays;

/** Conversion locale facultative du format de clé à deux lignes du prototype. */
public final class LegacyVault {

  public static void main(String[] args) throws Exception {
    if (args.length != 2 || System.console() == null) throw new IllegalArgumentException(
      "Usage dans un terminal : LegacyVault ancien.key nouveau.bw"
    );
    Path old = Path.of(args[0]),
      out = Path.of(args[1]);
    if (Files.size(old) > 4096) throw new IllegalArgumentException("Clé trop grande");
    var lines = Files.readAllLines(old);
    if (lines.size() != 2) throw new IllegalArgumentException(
      "Ancien format à deux lignes attendu"
    );
    var key = new KeyPair(
      CryptoUtil.decodePublic(lines.get(0)),
      CryptoUtil.decodePrivate(lines.get(1))
    );
    if (
      !CryptoUtil.verify(lines.get(0), "migration", CryptoUtil.sign(key.getPrivate(), "migration"))
    ) throw new IllegalArgumentException("Paire de clés incohérente");
    char[] pass = System.console().readPassword(
      "Mot de passe du nouveau coffre (12 caractères minimum) : "
    );
    if (pass == null || pass.length < 12) throw new IllegalArgumentException(
      "Mot de passe trop court"
    );
    try {
      Files.writeString(out, Vault.seal(key, pass), StandardOpenOption.CREATE_NEW);
    } finally {
      Arrays.fill(pass, '\0');
    }
    System.out.println("Coffre créé. Adresse conservée : " + CryptoUtil.addressOf(lines.get(0)));
  }
}
