package tn.fss.blockwave.common;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Format BW1 partagé par JavaFX et Web Crypto. Seule cette chaîne chiffrée est exportable. */
public final class Vault {

  private static final SecureRandom RANDOM = new SecureRandom();

  private static byte[] bytes(int n) {
    byte[] b = new byte[n];
    RANDOM.nextBytes(b);
    return b;
  }

  private static Cipher cipher(
    int mode,
    char[] password,
    byte[] salt,
    byte[] iv,
    String pub
  ) throws GeneralSecurityException {
    var spec = new PBEKeySpec(password, salt, 600_000, 256);
    byte[] key;
    try {
      key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    } finally {
      spec.clearPassword();
    }
    try {
      Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
      aes.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
      aes.updateAAD(("BlockWave|" + pub).getBytes(StandardCharsets.UTF_8));
      return aes;
    } finally {
      Arrays.fill(key, (byte) 0);
    }
  }

  public static String seal(KeyPair pair, char[] pass) throws GeneralSecurityException {
    byte[] salt = bytes(16),
      iv = bytes(12);
    String pub = CryptoUtil.encodePublic(pair.getPublic());
    var e = Base64.getEncoder();
    return String.join(
      ".",
      "BW1",
      pub,
      e.encodeToString(salt),
      e.encodeToString(iv),
      e.encodeToString(
        cipher(Cipher.ENCRYPT_MODE, pass, salt, iv, pub).doFinal(pair.getPrivate().getEncoded())
      )
    );
  }

  public static KeyPair open(String file, char[] pass) throws GeneralSecurityException {
    if (file == null || file.length() > 4096) throw new InvalidKeyException("Coffre invalide");
    String[] f = file.trim().split("\\.", -1);
    if (f.length != 5 || !f[0].equals("BW1")) throw new InvalidKeyException("Format BW1 requis");
    var d = Base64.getDecoder();
    byte[] plain = cipher(Cipher.DECRYPT_MODE, pass, d.decode(f[2]), d.decode(f[3]), f[1]).doFinal(
      d.decode(f[4])
    );
    try {
      var pair = new KeyPair(
        CryptoUtil.decodePublic(f[1]),
        KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(plain))
      );
      if (
        !CryptoUtil.verify(f[1], "vault", CryptoUtil.sign(pair.getPrivate(), "vault"))
      ) throw new InvalidKeyException("Paire incorrecte");
      return pair;
    } finally {
      Arrays.fill(plain, (byte) 0);
    }
  }
}
