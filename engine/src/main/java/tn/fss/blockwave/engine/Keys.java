package tn.fss.blockwave.engine;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import tn.fss.blockwave.common.CryptoUtil;

public final class Keys {

  private static final Path PRIV = Path.of(
    System.getenv().getOrDefault("ISSUER_PRIVATE", "/keys/issuer.pk8")
  );
  private static final Path PUB = Path.of(
    System.getenv().getOrDefault("ISSUER_PUBLIC", "/trust/issuer.pub")
  );

  public static KeyPair load() throws Exception {
    var pair = new KeyPair(
      CryptoUtil.decodePublic(Files.readString(PUB).trim()),
      CryptoUtil.decodePrivate(Files.readString(PRIV).trim())
    );
    if (
      !CryptoUtil.verify(
        CryptoUtil.encodePublic(pair.getPublic()),
        "boot",
        CryptoUtil.sign(pair.getPrivate(), "boot")
      )
    ) throw new IllegalStateException("Clés d'émission incohérentes");
    return pair;
  }

  public static void main(String[] args) throws Exception {
    if (!Files.exists(PRIV) && !Files.exists(PUB)) {
      Files.createDirectories(PRIV.getParent());
      Files.createDirectories(PUB.getParent());
      var kp = CryptoUtil.generateKeyPair();
      Files.createFile(
        PRIV,
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
      );
      Files.writeString(PRIV, CryptoUtil.encodePrivate(kp.getPrivate()));
      Files.writeString(
        PUB,
        CryptoUtil.encodePublic(kp.getPublic()),
        StandardOpenOption.CREATE_NEW
      );
    }
    load();
    System.out.println("Clé d'émission prête.");
  }
}
