package tn.fss.blockwave.reporting;

import java.time.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.ws.server.endpoint.annotation.*;
import org.springframework.ws.transport.context.TransportContextHolder;
import org.springframework.ws.transport.http.HttpServletConnection;
import org.w3c.dom.*;

@Endpoint
public class WalletReport {

  public static final String NS = "urn:tn:fss:blockwave:reporting:v1";
  private final JdbcTemplate sql;

  public WalletReport(JdbcTemplate sql) {
    this.sql = sql;
  }

  private static String field(Element e, String n) {
    var nodes = e.getElementsByTagNameNS(NS, n);
    if (nodes.getLength() != 1) throw new IllegalArgumentException("Champ requis : " + n);
    return nodes.item(0).getTextContent();
  }

  @PayloadRoot(namespace = NS, localPart = "GetWalletReportRequest")
  @ResponsePayload
  public Element report(@RequestPayload Element input) throws Exception {
    var connection =
      (HttpServletConnection) TransportContextHolder.getTransportContext().getConnection();
    String wallet = (String) connection.getHttpServletRequest().getAttribute("wallet");
    if (wallet == null) throw new IllegalStateException("Session requise");
    LocalDate from = LocalDate.parse(field(input, "from")),
      to = LocalDate.parse(field(input, "to"));
    if (to.isBefore(from) || to.isAfter(from.plusDays(366))) throw new IllegalArgumentException(
      "Période invalide (maximum 367 jours calendaires)"
    );
    var data = sql.queryForMap(
      """
          SELECT count(*) AS count,coalesce(sum(CASE WHEN recipient=? THEN sats ELSE 0 END),0) AS received,
                 coalesce(sum(CASE WHEN sender=? THEN sats ELSE 0 END),0) AS sent
          FROM ledger_tx WHERE status='CONFIRMED' AND (recipient=? OR sender=?) AND created_at>=? AND created_at<?
          """,
      wallet,
      wallet,
      wallet,
      wallet,
      from.atStartOfDay().atOffset(ZoneOffset.UTC),
      to.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)
    );
    Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
    Element root = doc.createElementNS(NS, "GetWalletReportResponse");
    doc.appendChild(root);
    add(doc, root, "wallet", wallet);
    add(doc, root, "from", from);
    add(doc, root, "to", to);
    add(doc, root, "count", data.get("count"));
    add(doc, root, "receivedSats", data.get("received"));
    add(doc, root, "sentSats", data.get("sent"));
    return root;
  }

  private static void add(Document d, Element root, String name, Object value) {
    Element e = d.createElementNS(NS, name);
    e.setTextContent(String.valueOf(value));
    root.appendChild(e);
  }
}
