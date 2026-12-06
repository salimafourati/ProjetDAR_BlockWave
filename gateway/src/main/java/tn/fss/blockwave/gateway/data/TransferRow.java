package tn.fss.blockwave.gateway.data;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_tx")
public class TransferRow {

  @Id
  @Column(name = "id")
  public String id;

  @Column(name = "owner")
  public String owner;

  @Column(name = "kind")
  public String kind;

  @Column(name = "sender")
  public String sender;

  @Column(name = "recipient")
  public String recipient;

  @Column(name = "sats")
  public long sats;

  @Column(name = "cents")
  public long cents;

  @Column(name = "price_cents")
  public long priceCents;

  @Column(name = "risk")
  public int risk;

  @Column(name = "status")
  public String status;

  @Column(name = "height")
  public Integer height;

  @Column(name = "created_at")
  public Instant createdAt;
}
