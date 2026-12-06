package tn.fss.blockwave.gateway.data;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_block")
public class BlockRow {

  @Id
  @Column(name = "height")
  public int height;

  @Column(name = "hash")
  public String hash;

  @Column(name = "merkle")
  public String merkle;

  @Column(name = "nonce")
  public long nonce;

  @Column(name = "stamp")
  public long stamp;

  @Column(name = "tx_count")
  public int txCount;
}
