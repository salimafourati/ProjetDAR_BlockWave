package tn.fss.blockwave.gateway.data;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "limit_order")
public class OrderRow {

  @Id
  @Column(name = "id")
  public UUID id;

  @Column(name = "owner")
  public String owner;

  @Column(name = "sats")
  public long sats;

  @Column(name = "limit_cents")
  public long limitCents;

  @Column(name = "hold_cents")
  public long holdCents;

  @Column(name = "status")
  public String status;

  @Column(name = "tx_id")
  public String txId;

  @Column(name = "created_at")
  public Instant createdAt;
}
