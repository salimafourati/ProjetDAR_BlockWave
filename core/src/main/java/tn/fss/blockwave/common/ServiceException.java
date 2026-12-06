package tn.fss.blockwave.common;

/** Erreur metier renvoyee au client a travers RMI (mot de passe faux, solde insuffisant...). */
public class ServiceException extends Exception {

  private static final long serialVersionUID = 1L;

  public ServiceException(String message) {
    super(message);
  }
}
