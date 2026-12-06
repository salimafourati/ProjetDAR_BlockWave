package tn.fss.blockwave.common;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Service de trading (RMI) : achat/vente au marche et ordre limite (soldes USD fictifs). */
public interface TradingService extends Remote {
  String place(String token, long sats, long limitCents, String requestId)
    throws RemoteException, ServiceException;
  void cancel(String token, String id) throws RemoteException, ServiceException;
  double getPrice() throws RemoteException;
  double getUsdBalance(String token) throws RemoteException, ServiceException;
  String buy(String token, double amountBtc) throws RemoteException, ServiceException;
  /** La vente = transaction signee client -> EXCHANGE. */
  String sell(String token, Transaction signedTx) throws RemoteException, ServiceException;
  /** Ordre limite d'achat : execute automatiquement quand prix <= limite. */
  String limitBuy(String token, double amountBtc, double limitPriceUsd)
    throws RemoteException, ServiceException;
}
