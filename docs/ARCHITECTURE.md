# Architecture de BlockWave

BlockWave est une application de simulation de paiements et de trading basée sur une blockchain privée. Les différents services communiquent à travers plusieurs protocoles réseau.

## Architecture générale

```mermaid
flowchart TD
    P[PWA] -->|REST / WebSocket| G[Gateway]
    J[JavaFX] -->|REST / WebSocket| G
    G -->|RMI| E[Moteur BlockWave]
    G -->|Lecture| D[(PostgreSQL)]
    G -->|SOAP| S[Reporting]
    S --> D
    E --> D
    E -->|HTTP| A[Adaptateur de risque]
    A -->|CORBA| R[Service Python]
    E -->|JMS| Q[ActiveMQ]
    Q -->|Queue| M[Mineur]
    M --> D
    M -->|TCP| N[Noeuds A et B]
    M -->|JMS| Q
    Q -->|Topic| G
    N -->|UDP| H[Moniteur]
    E -->|UDP| H
```

Le mineur fait partie du moteur BlockWave. Les deux nœuds conservent chacun une copie de la blockchain.

## Fonctionnement d'un paiement

1. L'utilisateur saisit le montant et l'adresse du destinataire.
2. Le client signe la transaction avec la clé privée du portefeuille.
3. Le service de paiement vérifie la signature, le risque et le solde, puis réserve les fonds.
4. La transaction est placée dans une file JMS.
5. Le mineur vérifie les transactions et crée un bloc avec la preuve de travail.
6. Le bloc est envoyé aux deux nœuds par TCP.
7. Après réception des deux confirmations TCP, les soldes sont mis à jour.
8. Une notification est envoyée aux utilisateurs via JMS et WebSocket.

```mermaid
stateDiagram-v2
    [*] --> QUEUED
    QUEUED --> MINED
    QUEUED --> REJECTED
    MINED --> CONFIRMED
```

## Stockage des données

PostgreSQL conserve les comptes, les soldes, les transactions, les blocs, les ordres de trading et les notifications. Les nœuds conservent également leur propre copie de la blockchain sur disque.

## Sécurité

- Signatures ECDSA pour vérifier les transactions.
- Clés privées conservées dans un coffre chiffré sur le client.
- Authentification par session.
- Vérification des messages TCP avec HMAC.
- Mots de passe de configuration stockés dans un fichier `.env` local.

BlockWave utilise des BTC et des USD simulés. Il ne communique pas avec le réseau Bitcoin public.
