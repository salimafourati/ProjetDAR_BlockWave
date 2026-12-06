package tn.fss.blockwave.engine;

import static tn.fss.blockwave.engine.Db.*;

import java.rmi.*;
import java.rmi.server.UnicastRemoteObject;
import java.security.*;
import java.sql.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import tn.fss.blockwave.common.*;

public final class Auth extends UnicastRemoteObject implements AuthService {

  private final Db db;
  private static final SecureRandom RNG = new SecureRandom();

  public Auth(Db db) throws RemoteException {
    super(1100);
    this.db = db;
  }

  static String name(String n) {
    return n == null ? "" : n.strip().toLowerCase(Locale.ROOT);
  }

  private static byte[] hash(String pass, byte[] salt) throws GeneralSecurityException {
    var p = new PBEKeySpec(pass.toCharArray(), salt, 600_000, 256);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).getEncoded();
    } finally {
      p.clearPassword();
    }
  }

  public void register(String n, String pass, String pub, String proof) throws ServiceException {
    String u = name(n);
    if (
      !u.matches("[a-z0-9_-]{3,40}") ||
      pass == null ||
      pass.length() < 12 ||
      pass.length() > 256 ||
      pub == null ||
      pub.length() > 256 ||
      proof == null ||
      proof.length() > 256 ||
      !CryptoUtil.verify(pub, "register|" + u + "|" + pub, proof)
    ) throw new ServiceException(
      "Inscription invalide : identifiant, mot de passe ou preuve de clé."
    );
    String addr = CryptoUtil.addressOf(pub);
    byte[] salt = new byte[16];
    RNG.nextBytes(salt);
    try {
      byte[] h = hash(pass, salt);
      db.tx(c -> {
        exec(c, "INSERT INTO wallet(address) VALUES(?) ON CONFLICT DO NOTHING", addr);
        if (
          exec(
            c,
            "INSERT INTO bw_user(name,address,salt,password_hash) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
            u,
            addr,
            salt,
            h
          ) == 0
        ) throw new IllegalArgumentException("Ce compte existe déjà.");
        exec(c, "UPDATE wallet SET cash=cash+10000000 WHERE address=?", addr);
        return null;
      });
    } catch (IllegalArgumentException e) {
      throw new ServiceException(e.getMessage());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  public String login(String n, String pass) throws ServiceException {
    if (pass == null || pass.length() > 256) throw new ServiceException("Identifiants incorrects.");
    String u = name(n);
    String t = db.tx(c -> {
      record Account(byte[] salt, byte[] hash, boolean locked) {}
      var a = one(
        c,
        "SELECT salt,password_hash,COALESCE(locked_until>now(),false) FROM bw_user WHERE name=? FOR UPDATE",
        r -> new Account(r.getBytes(1), r.getBytes(2), r.getBoolean(3)),
        u
      );
      if (a != null && a.locked()) return null;
      byte[] computed = hash(pass, a == null ? new byte[16] : a.salt());
      if (a == null || !MessageDigest.isEqual(computed, a.hash())) {
        if (a != null) exec(
          c,
          "UPDATE bw_user SET failed=(failed+1)%5,locked_until=CASE WHEN failed>=4 THEN now()+interval '5 minutes' ELSE NULL END WHERE name=?",
          u
        );
        return null;
      }
      byte[] raw = new byte[32];
      RNG.nextBytes(raw);
      String token = HexFormat.of().formatHex(raw);
      exec(c, "UPDATE bw_user SET failed=0,locked_until=NULL WHERE name=?", u);
      exec(c, "DELETE FROM bw_session WHERE expires_at<=now()");
      exec(
        c,
        "INSERT INTO bw_session VALUES(?,?, now()+interval '8 hours')",
        CryptoUtil.sha256Hex(token),
        u
      );
      return token;
    });
    if (t == null) throw new ServiceException(
      "Identifiants incorrects ou accès temporairement suspendu."
    );
    return t;
  }

  String resolve(Connection c, String t) throws SQLException {
    if (t == null || !t.matches("[0-9a-f]{64}")) return null;
    return one(
      c,
      "SELECT u.address FROM bw_session s JOIN bw_user u ON u.name=s.owner WHERE s.digest=? AND s.expires_at>now()",
      r -> r.getString(1),
      CryptoUtil.sha256Hex(t)
    );
  }

  public String addressOf(String token) throws ServiceException {
    var a = db.tx(c -> resolve(c, token));
    if (a == null) throw new ServiceException("Session expirée.");
    return a;
  }

  public void logout(String t) {
    if (t != null) db.tx(c ->
      exec(c, "DELETE FROM bw_session WHERE digest=?", CryptoUtil.sha256Hex(t))
    );
  }
}
