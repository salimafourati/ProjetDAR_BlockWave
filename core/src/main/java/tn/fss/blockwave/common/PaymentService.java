package tn.fss.blockwave.common;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Service de paiement (RMI) : recoit une transaction deja signee par le client. */
public interface PaymentService extends Remote {
  /** Retourne l'identifiant de la transaction (mise en file JMS pour minage). */
  int assess(String token, long sats, String kind) throws RemoteException, ServiceException;
  String send(String token, Transaction signedTx) throws RemoteException, ServiceException;
}
