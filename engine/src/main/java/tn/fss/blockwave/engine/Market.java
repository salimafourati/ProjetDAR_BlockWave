package tn.fss.blockwave.engine;

import static tn.fss.blockwave.engine.Db.*;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.*;

public final class Market {

  private final Db db;
  private final HttpClient client = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(2))
    .build();
  private long lastFetch;

  public Market(Db db) {
    this.db = db;
  }

  public void tick() {
    long last = db.tx(Payments::price),
      value = 0;
    String source = "SIMULATION";
    if (Boolean.parseBoolean(System.getenv("FEED_COINGECKO"))) {
      if (System.currentTimeMillis() - lastFetch < 30000) return;
      lastFetch = System.currentTimeMillis();
      try {
        var uri = URI.create(
          "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd"
        );
        var res = client.send(
          HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3)).GET().build(),
          HttpResponse.BodyHandlers.ofString()
        );
        var m = Pattern.compile("\"usd\"\\s*:\\s*([0-9.]+)").matcher(res.body());
        if (res.statusCode() == 200 && m.find()) {
          value = new java.math.BigDecimal(m.group(1)).movePointRight(2).longValue();
          source = "COINGECKO";
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      } catch (Exception unavailable) {
        source = "SIMULATION";
      }
    }
    if (value <= 0) {
      value = Math.max(
        100,
        Math.round(last * (1 + ThreadLocalRandom.current().nextDouble(-0.0015, 0.0015)))
      );
      source = "SIMULATION";
    }
    final long p = value;
    final String s = source;
    db.tx(c -> {
      exec(c, "INSERT INTO price_tick(price_cents,source) VALUES(?,?)", p, s);
      event(c, "prixBtc", null, Long.toString(p));
      return null;
    });
  }
}
