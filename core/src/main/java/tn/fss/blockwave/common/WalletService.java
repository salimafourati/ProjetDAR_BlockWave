package tn.fss.blockwave.common;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/** Service portefeuille (RMI) : soldes et historique lus dans la blockchain. */
public interface WalletService extends Remote {
  double getBalance(String token) throws RemoteException, ServiceException;
  List<Transaction> getHistory(String token) throws RemoteException, ServiceException;
  List<Transaction> getPending(String token) throws RemoteException, ServiceException;
  int getChainHeight() throws RemoteException;
}
