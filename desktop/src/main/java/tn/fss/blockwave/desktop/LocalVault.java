package tn.fss.blockwave.desktop;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.KeyPair;
import java.util.*;
import tn.fss.blockwave.common.*;

final class LocalVault {

  private static final Path DIR = Path.of(System.getProperty("user.home"), ".blockwave2");

  private static Path file(String user) {
    if (!user.matches("[a-z0-9_-]{3,40}")) throw new IllegalArgumentException(
      "Identifiant invalide."
    );
    return DIR.resolve(user + ".bw");
  }

  static boolean exists(String user) {
    return Files.isRegularFile(file(user));
  }

  static String read(String user) throws IOException {
    return bounded(file(user));
  }

  static String bounded(Path path) throws IOException {
    if (Files.size(path) > 4096) throw new IOException("Fichier de clé trop grand.");
    return Files.readString(path).strip();
  }

  static KeyPair open(String encoded, String pass) throws Exception {
    char[] chars = pass.toCharArray();
    try {
      return Vault.open(encoded, chars);
    } finally {
      Arrays.fill(chars, '\0');
    }
  }

  static KeyPair prepare(String user, String pass) throws Exception {
    if (exists(user)) return open(read(user), pass);
    var keys = CryptoUtil.generateKeyPair();
    char[] chars = pass.toCharArray();
    try {
      write(user, Vault.seal(keys, chars));
    } finally {
      Arrays.fill(chars, '\0');
    }
    return keys;
  }

  static void write(String user, String safe) throws IOException {
    Path path = file(user);
    Files.createDirectories(DIR);
    var temp = Files.createTempFile(DIR, "coffre-", ".tmp");
    try {
      if (
        Files.getFileAttributeView(temp, PosixFileAttributeView.class) != null
      ) Files.setPosixFilePermissions(temp, PosixFilePermissions.fromString("rw-------"));
      Files.writeString(temp, safe);
      try {
        Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  static String address(KeyPair k) {
    return CryptoUtil.addressOf(CryptoUtil.encodePublic(k.getPublic()));
  }
}
