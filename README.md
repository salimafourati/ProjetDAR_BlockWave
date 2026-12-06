# BlockWave

BlockWave est un réseau de paiement pédagogique. Deux portefeuilles peuvent échanger des BTC simulés, acheter ou vendre au cours du réseau et suivre le bloc qui confirme chaque opération. La PWA et JavaFX présentent le même solde et utilisent les mêmes clés ECDSA. Les montants sont exprimés en satoshis et en centimes de dollars.

## Lancer la démonstration

1. Extraire le dossier `BlockWave`. Ouvrir PowerShell ou un terminal à l’endroit qui contient `pom.xml` et `docker-compose.yml`.
2. Démarrer Docker Desktop avec les conteneurs Linux, ou Docker Engine avec Compose v2. Le premier build télécharge les images, les dépendances Maven et omniORB. Python 3 sert à générer les secrets locaux.

```powershell
python scripts/bootstrap.py
docker compose config --quiet
docker compose up -d --build
docker compose ps -a
```

Sous Windows, `py -3 scripts/bootstrap.py` fonctionne aussi. Le conteneur `keys` doit terminer avec le code 0. Les services `db`, `broker`, `risk-adapter` et `engine` doivent passer à l’état sain. La gateway démarre ensuite.

3. Ouvrir [la PWA](http://localhost:8080) et choisir **Créer un portefeuille**. Utiliser 3 à 40 lettres minuscules, chiffres, tirets ou soulignés et un mot de passe de 12 caractères minimum. Le compte reçoit **100 000 USD de simulation et 0 BTC**. Exporter le coffre chiffré depuis **Portefeuille → Exporter**.
4. Dans **Trading**, acheter **0,05 BTC**. Dans **Activité**, attendre **Confirmée**. Créer un second portefeuille dans une fenêtre privée, puis copier son adresse depuis **Recevoir**. Revenir au premier compte et envoyer **0,01 BTC** à cette adresse. Le destinataire peut maintenant consulter son solde et télécharger son rapport dans **Activité → Rapport SOAP**.

| Accès local | Utilisation |
|---|---|
| `http://localhost:8080` | PWA et API sous `/api` |
| `http://localhost:8080/api/health` | Disponibilité de la gateway et hauteur canonique |
| `ws://localhost:8080/events` | Cotations et confirmations dans une session authentifiée |
| `http://localhost:8081/soap/reporting.wsdl` | Contrat importable dans SoapUI |

Les quatre services RMI, le broker JMS, IIOP, TCP et UDP communiquent dans le réseau Compose. PostgreSQL conserve les comptes, les réservations et l’historique. Chaque nœud conserve aussi sa propre chaîne sur un volume distinct. `docker compose stop` arrête la démonstration. `docker compose start` la reprend. Après un `docker compose down`, utiliser `docker compose up -d` pour réutiliser les volumes.

## Client JavaFX

Installer un **JDK 21** et **Maven 3.9** sur le poste graphique et démarrer la pile Compose. Dans IntelliJ, ouvrir le `pom.xml` racine comme projet Maven et sélectionner le JDK 21. Les dépendances JavaFX correspondent au système du poste.

```powershell
.\scripts\desktop.bat
```

Sous Linux ou macOS, exécuter `sh scripts/desktop.sh`. La connexion utilise par défaut la gateway locale. Pour une autre instance, définir `BLOCKWAVE_URL` avec son origine HTTPS et fournir au JDK un magasin de confiance approprié. Pour signer avec le même portefeuille sur deux appareils, exporter le fichier `.bw`, se connecter sur l’autre client et utiliser **Portefeuille → Importer**. Le mot de passe du coffre déverrouille la clé localement.

## Téléphone

Le profil mobile sert la PWA en HTTPS sur le réseau local. Il active le cookie sécurisé et conserve WebSocket sur la même origine. Les étapes de configuration de l’adresse et du certificat figurent dans le [guide de déploiement](docs/IMPLEMENTATION.md#installer-la-pwa-sur-un-téléphone).

## Contenu du projet

| Emplacement | Rôle |
|---|---|
| `core/` | Transaction, bloc, Merkle, preuve de travail, blockchain, coffre BW1, interfaces RMI |
| `messaging/`, `engine/` | JNDI/JMS, Auth, Wallet, Payment, Trading, minage, réplication et règlement |
| `node/` | Réplique TCP persistante, validation, rattrapage et supervision UDP |
| `gateway/`, `pwa/` | Spring Boot, REST, WebSocket, projections JPA et écrans installables servis depuis le même JAR |
| `reporting/`, `risk/` | Service SOAP contractuel et calcul Python par CORBA/IIOP |
| `desktop/` | Application JavaFX native avec graphique, QR et signature locale |
| `infra/`, `scripts/`, `tests/` | Déploiement, initialisation, compatibilité des coffres et recette |
| `docs/` | Diagrammes, persistance, API, installation mobile, démonstration et contrôles |

- [Architecture, règles de consensus et schéma relationnel](docs/ARCHITECTURE.md)
- [Contrats REST, WebSocket, SOAP, JMS, RMI et CORBA](docs/CONTRATS.md)
- [Étapes d’implémentation, déploiement et scénario de soutenance](docs/IMPLEMENTATION.md)
- [Résultats et commandes de vérification](docs/VERIFICATION.md)

## Vérifier le projet

```sh
mvn -B verify
python scripts/verify-local.py
python -m pip install -r tests/requirements.txt
python tests/smoke.py
```

Le deuxième contrôle utilise Java 21, Node 22.13+ et Python 3. Le dernier utilise la pile Compose déjà démarrée et crée deux comptes de test. Sur une instance réservée à la soutenance, `python tests/smoke.py --pause-node` suspend temporairement le second nœud pour vérifier la barrière de confirmation. La CI fournie reproduit ces étapes. Le [journal de vérification](docs/VERIFICATION.md) précise les contrôles exécutés pendant la préparation de la livraison.

## Aperçu de la PWA

Capture du rendu avec données illustratives. En service, la courbe et les opérations proviennent des tables PostgreSQL.

![Tableau de bord BlockWave avec solde disponible, réservations et cours BTC/USD](docs/visuels/pwa-bureau.jpg)
