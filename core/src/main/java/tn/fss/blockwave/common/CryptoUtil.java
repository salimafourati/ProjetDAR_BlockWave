package tn.fss.blockwave.common;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Outils de cryptographie : SHA-256, cles ECDSA (secp256r1), signature, adresse. */
public final class CryptoUtil {

  private CryptoUtil() {}

  public static String sha256Hex(String input) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      byte[] d = md.digest(input.getBytes(StandardCharsets.UTF_8));
      return java.util.HexFormat.of().formatHex(d);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public static KeyPair generateKeyPair() {
    try {
      KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
      g.initialize(new ECGenParameterSpec("secp256r1"));
      return g.generateKeyPair();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  public static String encodePublic(PublicKey k) {
    return Base64.getEncoder().encodeToString(k.getEncoded());
  }

  public static String encodePrivate(PrivateKey k) {
    return Base64.getEncoder().encodeToString(k.getEncoded());
  }

  public static PrivateKey decodePrivate(String b64) {
    try {
      return KeyFactory.getInstance("EC").generatePrivate(
        new PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64))
      );
    } catch (GeneralSecurityException e) {
      throw new IllegalArgumentException("Cle privee invalide", e);
    }
  }

  public static PublicKey decodePublic(String b64) {
    try {
      var key = (java.security.interfaces.ECPublicKey) KeyFactory.getInstance("EC").generatePublic(
        new X509EncodedKeySpec(Base64.getDecoder().decode(b64))
      );
      var reference = AlgorithmParameters.getInstance("EC");
      reference.init(new ECGenParameterSpec("secp256r1"));
      var p256 = reference.getParameterSpec(java.security.spec.ECParameterSpec.class);
      if (
        !key.getParams().getOrder().equals(p256.getOrder()) || !encodePublic(key).equals(b64)
      ) throw new InvalidKeyException("Clé P-256 canonique requise");
      return key;
    } catch (GeneralSecurityException e) {
      throw new IllegalArgumentException("Cle publique invalide", e);
    }
  }

  /** L'adresse est l'empreinte (40 caracteres) de la cle publique. */
  public static String addressOf(String publicKeyB64) {
    return sha256Hex(publicKeyB64).substring(0, 40);
  }

  public static String sign(PrivateKey key, String data) {
    try {
      Signature s = Signature.getInstance("SHA256withECDSA");
      s.initSign(key);
      s.update(data.getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder().encodeToString(s.sign());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  public static boolean verify(String publicKeyB64, String data, String signatureB64) {
    try {
      Signature s = Signature.getInstance("SHA256withECDSA");
      s.initVerify(decodePublic(publicKeyB64));
      s.update(data.getBytes(StandardCharsets.UTF_8));
      return s.verify(Base64.getDecoder().decode(signatureB64));
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      return false;
    }
  }
}
