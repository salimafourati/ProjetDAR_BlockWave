package tn.fss.blockwave.common;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Hashtable;
import java.util.Properties;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;

/**
 * Configuration + JNDI cote RMI.
 * Les services RMI sont retrouves par NOM via JNDI (aucune adresse en dur dans le code metier).
 */
public final class Config {

  private static final Properties P = new Properties();

  static {
    try {
      Path local = Path.of("blockwave.properties");
      if (Files.exists(local)) {
        try (InputStream in = Files.newInputStream(local)) {
          P.load(in);
        }
      } else {
        try (InputStream in = Config.class.getResourceAsStream("/blockwave.properties")) {
          if (in != null) P.load(in);
        }
      }
    } catch (IOException e) {
      throw new IllegalStateException("Impossible de lire blockwave.properties", e);
    }
  }

  private Config() {}

  public static String get(String key) {
    String sys = System.getProperty(key);
    return sys != null
      ? sys
      : System.getenv().getOrDefault(
          key.toUpperCase(java.util.Locale.ROOT).replace('.', '_'),
          P.getProperty(key)
        );
  }

  public static int getInt(String key) {
    return Integer.parseInt(get(key));
  }

  /** Contexte JNDI base sur le registre RMI. */
  public static Context rmiContext() throws NamingException {
    Hashtable<String, String> env = new Hashtable<>();
    env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.rmi.registry.RegistryContextFactory");
    env.put(Context.PROVIDER_URL, get("rmi.url"));
    return new InitialContext(env);
  }

  /** lookup JNDI d'un service RMI, par exemple lookup("WalletService", WalletService.class). */
  public static <T> T lookup(String name, Class<T> type) throws NamingException {
    Context ctx = rmiContext();
    try {
      return type.cast(ctx.lookup(name));
    } finally {
      ctx.close();
    }
  }
}
