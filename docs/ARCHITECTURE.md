# Architecture de BlockWave

## Frontières des composants

```mermaid
flowchart TD
  P["PWA mobile"] -->|REST et WebSocket| G["Gateway Spring Boot"]
  J["JavaFX"] -->|REST et WebSocket| G
  G -->|JNDI et RMI| E["Auth · Wallet · Payment · Trading"]
  G -->|JPA en lecture| D[(PostgreSQL)]
  G -->|SOAP| S["Reporting"]
  S -->|lecture| D
  E -->|écritures et outbox| D
  E -->|HTTP interne| A["Adaptateur de risque"]
  A -->|IIOP| R["Servant Python"]
  E --> Q["ActiveMQ Classic"]
  Q -->|file de paiements| M["Mining Service"]
  M -->|bloc canonique| D
  M -->|TCP| N["Deux nœuds persistants"]
  Q -->|topics| G
  N -->|UDP| H["Moniteur"]
  E -->|UDP| H
```

Le moteur réunit les quatre objets RMI, le mineur et le coordinateur de réplication dans un même processus. Les modules Maven délimitent les responsabilités. Les frontières réseau séparent les clients, la gateway, le reporting, le calcul de risque, le broker, PostgreSQL et les deux répliques. Cette organisation permet de présenter chaque protocole et maintient un seul producteur de blocs canoniques.

| Module / package (`tn.fss.blockwave`) | Classes principales | Responsabilité |
|---|---|---|
| `core/common`, `core/blockchain` | `CryptoUtil`, `Vault`, `Transaction`, `Block`, `BlockWire`, `Blockchain` | Définition du registre partagé avec les nœuds |
| `messaging` | `Bus` | Résolution des destinations, envoi persistant, consommation transactionnelle |
| `engine` | `Auth`, `Wallets`, `Payments`, `Trades` | Comptes, droits, fonds disponibles et admission des opérations |
| `engine` | `Mining`, `Market`, `Db`, `Keys`, `EngineMain`, `BrokerMain` | PoW, réplication, réservations, cours, DB et démarrage |
| `node`, `monitoring` | `Replica`, `PeerTransport`, `NodeMain`, `HeartbeatSender`, `MonitorMain` | Intégrité locale et pulsations UDP |
| `gateway`, `gateway.data` | `Guard`, `Api`, `RemoteApi`, `ReadModel`, `Live`, `SocketConfig`, six entités JPA | Authentifier les requêtes, lire les projections et diffuser les événements |
| `reporting` | `ReportAccess`, `SoapConfig`, `WalletReport` | Contrat WSDL 1.1 et agrégats du compte sur un intervalle UTC |
| `desktop` | `BlockWaveApp`, `DeskClient`, `DeskActions`, `LocalVault` | Scènes JavaFX, formulaires, clé locale et communication asynchrone |
| `risk/`, `pwa/` | `RiskServant`, `Handler`, `scoring.py` ; `app.js`, `view.js`, `operations.js`, `crypto.js` | Calcul interopérable et client web |

## Parcours exact d’une opération

```mermaid
sequenceDiagram
    participant P as Payment Service
    participant Q as ActiveMQ
    participant M as Mineur et registre
    participant R as Répliques TCP A et B
    participant W as Clients
    P->>P: Vérifier, réserver et écrire l’outbox
    P->>Q: Publier l’ID dans tx.pending
    Q->>M: Livrer jusqu’à cinq ID
    M->>M: Vérifier ECDSA et soldes, calculer Merkle et PoW
    M->>M: Inscrire le bloc et marquer MINED
    M-->>Q: Commit de la consommation
    M->>R: Envoyer chaque bloc manquant
    R-->>M: ACK avec hash après écriture durable
    M->>M: Régler les soldes après les deux ACK
    M->>Q: Publier la notification du portefeuille
    Q-->>W: Gateway puis WebSocket
```

1. **Admission.** Une clé P-256 signe un transfert ou une vente dans le client. Un achat est une émission signée par l’autorité privée du réseau. `Trades` appelle la même méthode d’admission de `Payments` pour l’achat marché et l’exécution d’un ordre limite. La récompense de minage est une écriture du protocole incluse dans le bloc.
2. **Réservation.** PostgreSQL verrouille la ligne du portefeuille. Le score CORBA est calculé avant l’admission. La réservation, `ledger_tx` et l’entrée `outbox` sont écrites dans une seule transaction SQL. Le disponible est le solde confirmé moins le montant réservé. Un ordre limite ouvert réserve les USD au prix maximal indiqué.
3. **Livraison JMS.** Le répartiteur publie le message avant de supprimer l’entrée d’outbox. Une panne entre ces deux actions peut produire un doublon. Le mineur relit sous verrou uniquement les transactions en état `QUEUED`. Un message renvoyé après le commit SQL n’engendre aucun bloc supplémentaire.
4. **Minage.** Le mineur reconstruit et vérifie la chaîne canonique, filtre signatures, doublons et fonds, calcule la racine de Merkle et cherche quatre zéros hexadécimaux en tête du hash. Il persiste le bloc et change les opérations en `MINED`. Le commit JMS suit le commit SQL. Un candidat rejeté libère sa réservation.
5. **Répliques.** Chaque nœud vérifie la chaîne précédente, la preuve, les signatures, l’autorité d’émission, l’unicité des opérations et les soldes. Il synchronise le fichier du bloc et le pointeur `HEAD` sur disque avant d’acquitter. Le pair frère peut fournir une branche plus longue intégralement valide.
6. **Règlement.** Le minimum des hauteurs acquittées des deux pairs fixe la hauteur réglable. Dans la même transaction SQL, le moteur règle BTC/USD, libère les réservations et écrit une notification pour chaque portefeuille concerné. Le topic relie ces notifications à la gateway. L’historique REST permet de récupérer une notification manquée pendant une déconnexion.

```mermaid
stateDiagram-v2
    [*] --> QUEUED : Admission et réservation
    QUEUED --> MINED : Bloc canonique écrit
    QUEUED --> REJECTED : Validation échouée
    MINED --> CONFIRMED : Deux accusés TCP
    CONFIRMED --> [*]
    REJECTED --> [*]
```

Les ordres limites suivent leur propre cycle `OPEN → CANCELLED` ou `OPEN → EXECUTED`. `EXECUTED` signifie que la transaction BTC a été créée et mise en file. Le champ `tx_id` permet de retrouver sa confirmation.

## Modèle PostgreSQL

```mermaid
erDiagram
    WALLET ||--o| BW_USER : identifie
    BW_USER ||--o{ BW_SESSION : ouvre
    WALLET ||--o{ LEDGER_TX : soumet
    LEDGER_BLOCK o|--o{ LEDGER_TX : contient
    WALLET ||--o{ LIMIT_ORDER : place
    LIMIT_ORDER o|--o| LEDGER_TX : declenche
    WALLET ||--o{ MEMBER_NOTICE : recoit
    LEDGER_TX ||--o{ MEMBER_NOTICE : confirme
```

| Table | Identité et invariants |
|---|---|
| `wallet` | Adresse 40 hex, soldes `sat` et `cash`, réservations `held_sat` et `held_cash`. Contraintes de non-négativité et de couverture. |
| `bw_user`, `bw_session` | Un identifiant et une adresse uniques. Sel, empreinte du mot de passe, verrou temporaire. Sessions stockées par empreinte avec expiration. |
| `ledger_block` | Hauteur primaire, hash unique, hash précédent, Merkle, nonce, timestamp, taille et bloc encodé intégral. |
| `ledger_tx` | ID cryptographique, paire unique propriétaire–requête, contenu signé, type, montants, risque, statut et hauteur. |
| `limit_order` | UUID, propriétaire, quantité, cours limite, réserve, état et transaction exécutée. |
| `price_tick` | Prix en centimes, source et instant. Les points du graphique sont regroupés par fenêtre temporelle. |
| `peer_cursor` | Dernière hauteur effectivement reconnue pour chaque pair et instant d’observation. |
| `member_notice` | Identifiant ordonné et unicité du couple propriétaire–transaction. |
| `outbox` | Destination, destinataire optionnel et corps du message à publier. |

Le rôle `bw_kernel` porte les migrations et écrit les tables. Le rôle `bw_reader` a la lecture des projections et opère par défaut en transaction de lecture seule. Les sessions et les empreintes de mots de passe sont exclues de ses droits. La migration contient les index et les contraintes exécutables. [Schéma Flyway V1](../engine/src/main/resources/db/migration/V1__private_ledger.sql)

## Sécurité et périmètre de confiance

- L’adresse est le préfixe hexadécimal de 40 caractères de SHA-256 sur la clé publique SPKI en Base64. Les signatures utilisent ECDSA P-256 et SHA-256. L’inscription exige la preuve de possession de la clé. Les ventes et les transferts vérifient le porteur de session et l’émetteur signé.
- Le coffre BW1 contient la clé privée PKCS#8 chiffrée par AES-256-GCM avec sel de 16 octets, IV de 12 octets et clé dérivée par PBKDF2-HMAC-SHA-256, 600 000 itérations. La clé publique est liée au chiffré par les données associées. Le serveur reçoit le mot de passe d’authentification et la preuve publique. Le coffre reste sur le poste. La sauvegarde exportée et son mot de passe donnent le pouvoir de signer.
- Les sessions de huit heures utilisent un jeton aléatoire de 32 octets. Le cookie est HttpOnly, SameSite=Strict et Secure en HTTPS. Le navigateur ajoute un en-tête propre aux mutations. La gateway vérifie l’origine des requêtes et des WebSockets, limite les tentatives de connexion et cible chaque notification par adresse.
- Les trames TCP ont une longueur maximale et une signature HMAC-SHA-256 avec comparaison en temps constant. Chaque réponse reprend un défi unique. Le HMAC authentifie les messages au sein du réseau Compose. Pour une exploitation sur plusieurs machines, utiliser un réseau privé chiffré ou mTLS pour les protocoles internes.
- Le QR encode exclusivement l’adresse publique BlockWave. Les USD et BTC représentent les actifs de ce réseau pédagogique. L’envoi sur le réseau Bitcoin public nécessiterait d’autres formats, un autre consensus et d’autres mécanismes de signature.
- La configuration fournie suppose un hôte Docker de confiance, une autorité d’émission et un mineur canonique. Une indisponibilité d’un pair suspend le règlement. Une perte de l’autorité privée empêche les nouvelles émissions. Les fichiers du nœud, PostgreSQL et les clés doivent faire l’objet de sauvegardes cohérentes. La reconstruction complète de la chaîne à chaque minage borne le débit de cette version.

## Références techniques

[Spring Boot · dépendances gérées](https://docs.spring.io/spring-boot/4.0/appendix/dependency-versions/coordinates.html) · [Spring Web Services](https://docs.spring.io/spring-ws/reference/) · [Web Crypto ECDSA](https://developer.mozilla.org/en-US/docs/Web/API/SubtleCrypto/sign) · [OWASP · stockage des mots de passe](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) · [omniORBpy](https://omniorb.sourceforge.io/omnipy43/).
