package tn.fss.blockwave.engine;

import static tn.fss.blockwave.engine.Db.*;

import java.rmi.*;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;
import tn.fss.blockwave.common.*;

public final class Wallets extends UnicastRemoteObject implements WalletService {

  private final Db db;
  private final Auth auth;

  public Wallets(Db db, Auth auth) throws RemoteException {
    super(1100);
    this.db = db;
    this.auth = auth;
  }

  public double getBalance(String t) throws ServiceException {
    String a = auth.addressOf(t);
    return (
      db.tx(c -> one(c, "SELECT sat FROM wallet WHERE address=?", r -> r.getLong(1), a)) /
      (double) Transaction.SATS
    );
  }

  private List<Transaction> history(String t, boolean pending) throws ServiceException {
    String a = auth.addressOf(t);
    String filter = pending ? "status IN ('QUEUED','MINED')" : "status='CONFIRMED'";
    return db.tx(c ->
      rows(
        c,
        "SELECT wire FROM ledger_tx WHERE (sender=? OR recipient=?) AND " +
          filter +
          " ORDER BY created_at DESC",
        r -> Transaction.fromWire(r.getString(1)),
        a,
        a
      )
    );
  }

  public List<Transaction> getHistory(String t) throws ServiceException {
    return history(t, false);
  }

  public List<Transaction> getPending(String t) throws ServiceException {
    return history(t, true);
  }

  public int getChainHeight() {
    return db.tx(c -> one(c, "SELECT COALESCE(MAX(height),0) FROM ledger_block", r -> r.getInt(1)));
  }
}
