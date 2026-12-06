package tn.fss.blockwave.gateway.data;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "peer_cursor")
public class PeerRow {

  @Id
  @Column(name = "name")
  public String name;

  @Column(name = "height")
  public int height;

  @Column(name = "seen_at")
  public Instant seenAt;
}
