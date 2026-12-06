# Contrats et échanges

## REST et WebSocket

L’origine locale est `http://localhost:8080`. Les mutations utilisent `X-BlockWave: 1`. Un corps JSON nécessite `Content-Type: application/json`. Le navigateur conserve automatiquement `BWSESSION`. Les clients de bureau et de test utilisent un gestionnaire de cookies.

| Méthode et chemin | Entrée | Résultat |
|---|---|---|
| `GET /api/health` | Publique | 200, disponibilité et hauteur canonique |
| `POST /api/auth/register` | `username,password,publicKey,proof` | 201, adresse |
| `POST /api/auth/login` | `username,password` | 200, identifiant, adresse et cookie valable huit heures |
| `POST /api/auth/logout` | Session | 204, révocation et fermeture des sockets correspondants |
| `GET /api/wallet` | Session | Adresse, `sat,heldSat,cash,heldCash` |
| `GET /api/wallet/qr.png` | Session | Image PNG 280 × 280 de l’adresse |
| `GET /api/transactions?offset=0&limit=20` | Session, taille 1 à 100 | Historique du compte, états, montants, bloc et date |
| `POST /api/payments` | `wire` signé | 202, `{"id":"…"}` |
| `GET /api/market?range=1h` | `1h`, `1d` ou `7d` | Cotation, source et série de points |
| `POST /api/risk` | `sats,kind` avec `BUY`, `SELL` ou `TRANSFER` | `{"score":17}` par exemple |
| `POST /api/trades` | `side,sats,requestId,limitCents,wire` selon le type | 202, ID de transaction ou UUID d’ordre limite |
| `GET /api/orders` | Session | 100 ordres limites les plus récents du compte |
| `DELETE /api/orders/{id}` | UUID d’un ordre ouvert du compte | 204, libération des USD réservés |
| `GET /api/notifications?after=0` | Session, curseur facultatif | Jusqu’à 60 notifications privées |
| `GET /api/network` | Session | Bloc canonique et hauteur acquittée des pairs |
| `GET /api/reports/wallet?from=2026-12-01&to=2026-12-03` | Dates UTC inclusives | Enveloppe SOAP XML avec totaux des opérations confirmées |
| `GET /events` avec Upgrade WebSocket | Cookie et origine autorisée | Messages JSON de cotation et de notification |

Les écritures de paiement répondent **202** dès l’admission. La confirmation se lit dans l’historique ou via la notification après réplication. Une reconnexion peut demander les notifications depuis le dernier ID traité. Avec `after=0`, les dernières arrivent en ordre décroissant. Avec un curseur positif, les ID supérieurs arrivent en ordre croissant.

Un BTC vaut 100 000 000 satoshis. Le cours est en centimes USD pour un BTC. Exemple d’achat au marché de 0,01 BTC, après authentification :

```json
{"side":"BUY","sats":1000000,"limitCents":0,"requestId":"cb026e57-9de4-4c26-965d-26347dd307db"}
```

Réutiliser le même UUID lors d’une reprise ambiguë de cet achat. Un nouvel achat intentionnel reçoit un autre UUID. Pour `LIMIT_BUY`, indiquer un `limitCents` positif. Pour `SELL`, la quantité et l’adresse viennent de `wire`, signé localement avec comme destinataire `EXCHANGE`. L’arrondi USD se fait au centime supérieur pour un achat et inférieur pour une vente.

### Format signé compatible entre clients

1. Encoder la clé publique P-256 en SPKI DER, puis en Base64 standard. Calculer l’adresse avec SHA-256 sur **le texte Base64**.
2. Former les six champs `from|to|sats|timestampMillis|nonceInt64|publicKeyBase64`. Le nonce est un entier 64 bits signé. Les nombres sont en décimal ASCII sans séparateur de milliers.
3. Appliquer SHA-256 aux octets UTF-8. Le résultat hexadécimal minuscule est l’ID du paiement. Signer les **octets UTF-8 de cet ID** avec SHA256withECDSA.
4. Le message transmis est formé des six champs suivis de la signature DER en Base64, séparés par des points-virgules. Web Crypto retourne les 64 octets `r || s` qu’il faut convertir au format DER. Le module web et les tests réalisent cette conversion.
5. En cas de nouvelle tentative d’envoi, réutiliser exactement le même `wire`. Changer le nonce ou l’horodatage crée une autre intention.

L’inscription signe la chaîne UTF-8 `register|nom_normalisé|clé_publique_base64`. Le nom est en minuscules ASCII. Les clients JavaFX et PWA génèrent cette requête. [Implémentation Web Crypto](../pwa/crypto.js) · [Implémentation Java](../core/src/main/java/tn/fss/blockwave/common/Transaction.java)

### Messages temps réel

```json
{"type":"ready"}
{"type":"price","cents":6480000}
{"type":"notice","id":42}
```

Le premier signale que la socket est ouverte. Le prix est public pour les membres authentifiés. L’ID de notification est envoyé uniquement aux sockets du portefeuille concerné. Les données privées détaillées sont relues avec la session. La PWA actualise également ses projections après une perte de connexion.

### Réponses d’erreur

| HTTP | Interprétation dans le client |
|---|---|
| 400 | Champ, format signé, pagination ou période invalide |
| 401 | Connexion refusée, session absente ou expirée |
| 403 | Origine ou en-tête de mutation refusé |
| 422 | Règle métier, par exemple fonds insuffisants ou signature invalide |
| 429 | Trop de tentatives sur les routes d’authentification |
| 502 / 503 | Dépendance de reporting, de messagerie, de calcul ou de données indisponible selon le composant |

## SOAP de reporting

L’application Spring-WS expose `GetWalletReport` en SOAP 1.1, document/literal, espace de noms `urn:tn:fss:blockwave:reporting:v1`. Importer [le WSDL](../reporting/src/main/resources/reporting.wsdl) dans SoapUI, ou utiliser `http://localhost:8081/soap/reporting.wsdl`. L’action HTTP est `"urn:blockwave:GetWalletReport"`. Pour une requête directe, le service exige `Authorization: Bearer <session>`. Le bouton **Rapport SOAP** passe par la gateway qui transmet le jeton côté serveur.

```xml
<soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"
               xmlns:r="urn:tn:fss:blockwave:reporting:v1">
  <soap:Body><r:GetWalletReportRequest>
    <r:from>2026-12-01</r:from><r:to>2026-12-03</r:to>
  </r:GetWalletReportRequest></soap:Body>
</soap:Envelope>
```

La réponse contient `wallet,from,to,count,receivedSats,sentSats`. Le portefeuille vient de l’identité authentifiée. Le filtre porte sur la date de création des transactions aujourd’hui confirmées. La borne supérieure est le début UTC du jour suivant. L’écart entre les deux dates ne peut dépasser 366 jours.

## CORBA Python

Le module IDL `BlockWave` expose `RiskService.assess(in unsigned long exposureBps, in boolean trading)` et retourne `Assessment { short score; string band; }`. Le Dockerfile de risque génère les stubs et le squelette Python avec `omniidl -bpython`. Le servant implémente le squelette. L’adaptateur résout l’objet CORBA à l’adresse `corbaloc:iiop:1.2@risk:2809/BlockwaveRisk`, effectue un `_narrow` puis appelle `assess`.

L’exposition est le rapport entre le montant engagé et les fonds disponibles, plafonné à 10 000 points de base. Le score entier est `min(100, arrondi(85 × exposition / 10000) + prime)`, avec une prime de 15 pour le trading. Les niveaux sont Faible (<35), Modéré (35–69) et Élevé (≥70). C’est une mesure pédagogique d’exposition. Un score élevé est présenté au membre. Les vérifications de fonds et de signature gouvernent l’admission.

Depuis le poste, cette commande fait appeler l’objet CORBA au travers de l’adaptateur déjà déployé. Pour `5000` points de base et un trade le résultat attendu est `58`.

```sh
docker compose exec risk-adapter python -c "import urllib.request; print(urllib.request.urlopen('http://localhost:8050/risk?bps=5000&trading=1').read().decode())"
```

[IDL](../risk/idl/Risk.idl) · [Servant](../risk/server.py) · [Client IIOP](../risk/bridge.py)

## RMI, JMS, TCP et UDP

| Contrat | Port interne / nom | Unité échangée |
|---|---|---|
| Registre RMI avec résolution JNDI | `engine:1099`, objets exportés sur 1100 | `AuthService`, `WalletService`, `PaymentService`, `TradingService` |
| JMS Queue | `broker:61616`, alias `txPending`, destination `tx.pending` | ID d’une transaction présente dans le registre d’admission |
| JMS Topics | alias `prixBtc` → `prix.btc` et `notifications` | Cours en centimes ou ID d’une notification, propriété `user` pour l’audience |
| Réplication TCP | `node-a:9001`, `node-b:9001` | `TIP`, `GET hauteur`, `PUSH` et réponse `ACK hash` dans des trames HMAC |
| Supervision UDP | `monitor:9999` | `nom|hauteur` toutes les secondes ; le moniteur affiche la fraîcheur des signaux |

Les quatre interfaces Java dans `core` sont le contrat RMI. L’inscription v2 reçoit une clé publique et sa preuve de possession. Les clients v1 qui transmettaient uniquement une adresse doivent adapter cet appel.
