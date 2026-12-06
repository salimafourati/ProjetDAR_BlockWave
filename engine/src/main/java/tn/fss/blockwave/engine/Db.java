package tn.fss.blockwave.engine;

import com.zaxxer.hikari.*;
import java.sql.*;
import java.util.*;
import org.flywaydb.core.Flyway;

public final class Db implements AutoCloseable {

  private final HikariDataSource pool;

  public Db() {
    HikariConfig cfg = new HikariConfig();
    cfg.setJdbcUrl(env("DB_URL"));
    cfg.setUsername(env("DB_USER"));
    cfg.setPassword(env("DB_PASSWORD"));
    cfg.setMaximumPoolSize(14);
    cfg.setConnectionTimeout(5000);
    pool = new HikariDataSource(cfg);
    Flyway.configure().dataSource(pool).load().migrate();
  }

  public static String env(String k) {
    String v = System.getenv(k);
    if (v == null || v.isBlank()) throw new IllegalStateException("Configuration requise : " + k);
    return v;
  }

  @FunctionalInterface
  public interface Work<T> {
    T run(Connection c) throws Exception;
  }

  @FunctionalInterface
  public interface MapRow<T> {
    T read(ResultSet r) throws SQLException;
  }

  public <T> T tx(Work<T> action) {
    try (Connection c = pool.getConnection()) {
      c.setAutoCommit(false);
      try {
        T v = action.run(c);
        c.commit();
        return v;
      } catch (Exception e) {
        c.rollback();
        if (e instanceof RuntimeException re) throw re;
        throw new IllegalStateException("Échec de la transaction", e);
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Base indisponible", e);
    }
  }

  private static PreparedStatement statement(
    Connection c,
    String sql,
    Object... args
  ) throws SQLException {
    PreparedStatement p = c.prepareStatement(sql);
    for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
    return p;
  }

  public static int exec(Connection c, String s, Object... args) throws SQLException {
    try (var p = statement(c, s, args)) {
      return p.executeUpdate();
    }
  }

  public static <T> List<T> rows(
    Connection c,
    String s,
    MapRow<T> f,
    Object... a
  ) throws SQLException {
    try (var p = statement(c, s, a); var r = p.executeQuery()) {
      List<T> out = new ArrayList<>();
      while (r.next()) out.add(f.read(r));
      return out;
    }
  }

  public static <T> T one(Connection c, String s, MapRow<T> f, Object... a) throws SQLException {
    var l = rows(c, s, f, a);
    return l.isEmpty() ? null : l.getFirst();
  }

  public static void event(
    Connection c,
    String dest,
    String audience,
    String body
  ) throws SQLException {
    exec(c, "INSERT INTO outbox(destination,audience,body) VALUES(?,?,?)", dest, audience, body);
  }

  @Override
  public void close() {
    pool.close();
  }
}
