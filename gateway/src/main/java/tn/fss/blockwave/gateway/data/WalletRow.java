package tn.fss.blockwave.gateway.data;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wallet")
public class WalletRow {

  @Id
  @Column(name = "address")
  public String address;

  @Column(name = "sat")
  public long sat;

  @Column(name = "held_sat")
  public long heldSat;

  @Column(name = "cash")
  public long cash;

  @Column(name = "held_cash")
  public long heldCash;
}
