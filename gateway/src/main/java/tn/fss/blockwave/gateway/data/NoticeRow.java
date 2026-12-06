package tn.fss.blockwave.gateway.data;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "member_notice")
public class NoticeRow {

  @Id
  @Column(name = "id")
  public long id;

  @Column(name = "owner")
  public String owner;

  @Column(name = "tx_id")
  public String txId;

  @Column(name = "message")
  public String message;

  @Column(name = "created_at")
  public Instant createdAt;
}
