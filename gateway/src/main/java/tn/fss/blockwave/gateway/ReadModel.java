package tn.fss.blockwave.gateway;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.fss.blockwave.gateway.data.*;

@Service
@Transactional(readOnly = true)
public class ReadModel {

  @PersistenceContext
  private EntityManager em;

  private final JdbcTemplate jdbc;

  public ReadModel(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public WalletRow wallet(String a) {
    return em.find(WalletRow.class, a);
  }

  public List<TransferRow> history(String a, int offset, int limit) {
    if (
      offset < 0 || offset > 1_000_000 || limit < 1 || limit > 100
    ) throw new IllegalArgumentException("Pagination invalide.");
    return em
      .createQuery(
        "from TransferRow t where t.sender=:a or t.recipient=:a order by t.createdAt desc,t.id desc",
        TransferRow.class
      )
      .setParameter("a", a)
      .setFirstResult(offset)
      .setMaxResults(limit)
      .getResultList();
  }

  public List<OrderRow> orders(String a) {
    return em
      .createQuery("from OrderRow o where o.owner=:a order by o.createdAt desc", OrderRow.class)
      .setParameter("a", a)
      .setMaxResults(100)
      .getResultList();
  }

  public List<NoticeRow> notices(String a, long after) {
    String direction = after > 0 ? "asc" : "desc";
    return em
      .createQuery(
        "from NoticeRow n where n.owner=:a and n.id>:id order by n.id " + direction,
        NoticeRow.class
      )
      .setParameter("a", a)
      .setParameter("id", Math.max(0, after))
      .setMaxResults(60)
      .getResultList();
  }

  public Map<String, Object> market(String range) {
    int seconds = switch (range) {
      case "1h" -> 3600;
      case "1d" -> 86400;
      case "7d" -> 604800;
      default -> throw new IllegalArgumentException("Période inconnue.");
    };
    var points = jdbc.queryForList(
      """
          SELECT t AS "time", cents AS "priceCents" FROM (
             SELECT DISTINCT ON (bucket) t,cents FROM (
                 SELECT floor(extract(epoch FROM created_at)/?) AS bucket,id,
                        (extract(epoch FROM created_at)*1000)::bigint AS t,price_cents AS cents
                 FROM price_tick WHERE created_at>=now()-make_interval(secs=>?)
             ) samples ORDER BY bucket DESC,id DESC
          ) b ORDER BY t
          """,
      seconds / 90,
      seconds
    );
    var latest = jdbc.queryForMap(
      "SELECT price_cents AS \"priceCents\",source,(extract(epoch FROM created_at)*1000)::bigint AS \"time\" FROM price_tick ORDER BY id DESC LIMIT 1"
    );
    return Map.of("quote", latest, "points", points, "range", range);
  }

  public Map<String, Object> network() {
    var tip = em
      .createQuery("from BlockRow b order by b.height desc", BlockRow.class)
      .setMaxResults(1)
      .getSingleResult();
    return Map.of(
      "tip",
      tip,
      "peers",
      em.createQuery("from PeerRow p order by p.name", PeerRow.class).getResultList()
    );
  }
}
