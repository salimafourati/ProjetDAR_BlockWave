# Déploiement, migration et soutenance

## Préparer le poste

- Pour la PWA, installer Docker avec Compose v2 et Python 3. Démarrer Docker Desktop en mode conteneurs Linux sous Windows. Les téléchargements initiaux utilisent les registres Docker, Maven Central et conda-forge.
- Pour JavaFX, utiliser un environnement graphique, un **JDK 21** et **Maven 3.9**. Vérifier `java -version`, `mvn -version`, `docker version` et `docker compose version` dans le terminal où sera lancée la démonstration.
- Pour les vérifications autonomes du registre et des coffres, ajouter Node 22.13+ et Python 3. Pour les scripts de recette asynchrone, Python 3.11 ou supérieur est requis.

## Étapes d’implémentation dans le dépôt

| Étape | Ouvrir | Ce que l’on doit observer |
|---|---|---|
| 1. Isoler le modèle | `core/src/main/java/tn/fss/blockwave/blockchain` et `common` | Même genèse pour tous, empreinte calculable et racine de Merkle reproductible. |
| 2. Persister les états | `engine/src/main/resources/db/migration/V1__private_ledger.sql`, `Db.java` | Contraintes de montants, réservations, ID unique, blocs et outbox atomique. |
| 3. Exposer les services répartis | `EngineMain`, `Config`, `Auth`, `Wallets`, `Payments`, `Trades` | Quatre noms RMI accessibles via JNDI ; le mode de trading décide qui signe. |
| 4. Miner et répliquer | `Bus`, `Mining`, `PeerTransport`, `Replica` | Queue durable, lecture transactionnelle, bloc PoW, ACK disque et double confirmation. |
| 5. Relier les partenaires | `risk/idl`, `risk/bridge.py`, `reporting/src/main/resources/reporting.wsdl` | Deux appels réseau réels, en IIOP et SOAP. |
| 6. Publier les services clients | `gateway/…/Api`, `Guard`, `ReadModel`, `Live` | REST, session, projections JPA et événements privés. |
| 7. Concevoir les écrans | `pwa/`, `desktop/…/BlockWaveApp` et `DeskActions` | Solde disponible, courbe, saisie, vérification, attente et confirmation. |
| 8. Déployer et éprouver la reprise | `docker-compose.yml`, `tests/smoke.py` | Rejeu idempotent, pair temporairement indisponible, reprise et rapport du destinataire. |

## Démarrer et diagnostiquer

Depuis le dossier **BlockWave** :

```powershell
python scripts/bootstrap.py
docker compose config --quiet
docker compose up -d --build
docker compose ps -a
docker compose logs --tail=50 engine
```

Sous PowerShell, `Invoke-RestMethod http://localhost:8080/api/health` doit retourner `status = up` et une hauteur. Ouvrir exactement `http://localhost:8080`. Si la gateway ne répond pas encore, consulter `docker compose logs --tail=70 db broker risk-adapter risk engine gateway`. Le premier démarrage crée les rôles PostgreSQL, la paire d’émission, le schéma Flyway et le bloc de genèse. Les démarrages suivants réutilisent les volumes.

| Symptôme | Vérification et action |
|---|---|
| Variable obligatoire manquante | Exécuter `python scripts/bootstrap.py` dans le dépôt. Le fichier généré protège les secrets et se réutilise au redémarrage. |
| Le port 8080 ou 8081 est occupé | Identifier le service local ou modifier le port hôte dans Compose. Pour 8080, mettre aussi à jour `PUBLIC_ORIGIN` et l’adresse utilisée par le navigateur. |
| Le formulaire répond 403 | Utiliser l’origine configurée, y compris le port. Pour un client programmatique, ajouter `X-BlockWave: 1`. |
| Le risque est indisponible | Vérifier `docker compose ps risk risk-adapter` et leurs journaux. Le healthcheck de l’adaptateur invoque réellement le servant IIOP. |
| Une opération reste en réplication | Ouvrir Portefeuille et comparer les hauteurs des deux nœuds. Vérifier `docker compose logs node-a node-b engine`, puis `docker compose start node-b` si ce pair est arrêté. |
| La clé est absente sur le téléphone | Se connecter, importer le coffre .bw du même portefeuille et le déverrouiller. La consultation fonctionne avec la seule session. |
| Le graphique vient d’être démarré | Le premier point correspond à la cotation initiale. La simulation produit ensuite un échantillon toutes les cinq secondes. |

## Installer la PWA sur un téléphone

1. Connecter le téléphone et le poste Docker au même réseau Wi-Fi. Relever l’adresse LAN du poste, par exemple `192.168.1.7`. Dans `.env`, ajouter `MOBILE_HOST=192.168.1.7`, en remplaçant l’exemple par l’adresse réelle. Le nom DNS local fonctionne aussi s’il est résolu par les deux appareils.
2. Depuis le dossier du projet, démarrer le profil HTTPS.

```sh
docker compose -f docker-compose.yml -f compose.mobile.yml up -d --build
docker compose cp mobile-proxy:/data/caddy/pki/authorities/local/root.crt blockwave-demo-ca.crt
```

3. Installer **uniquement le certificat public racine** sur le téléphone de démonstration et activer sa confiance. Sur iOS, installer le profil puis activer la confiance totale pour cette racine dans les réglages de certificats. Sur Android, utiliser l’installation d’un certificat CA selon la version et la politique du téléphone. Une identité HTTPS déjà approuvée convient aussi. Réserver cette autorité au matériel de démonstration et la retirer après usage.
4. Autoriser le port TCP 443 sur le réseau local du poste. Ouvrir `https://192.168.1.7` avec l’adresse choisie. Le navigateur doit accepter le certificat. Dans Chrome/Edge choisir **Installer l’application** si proposé, ou **Ajouter à l’écran d’accueil**. Dans Safari iOS, utiliser **Partager → Sur l’écran d’accueil**.
5. Utiliser cette même origine HTTPS pour tester le poste et le téléphone pendant la démonstration. Le cache hors ligne couvre les écrans statiques. Le portefeuille, les ordres et les signatures de paiement nécessitent le retour de la connexion.
6. Pour reprendre la configuration locale initiale, arrêter uniquement le proxy par `docker compose -f docker-compose.yml -f compose.mobile.yml stop mobile-proxy`, puis `docker compose up -d --force-recreate gateway`.

## Migration depuis le prototype

Les blocs, utilisateurs, soldes USD et ordres du prototype étaient conservés en mémoire. L’archive source contient le programme et les tests. Aucun registre historique ni export des comptes n’y figure. La base v2 commence donc avec sa genèse et les comptes sont créés dans v2. Un export externe d’une instance v1 encore active demanderait une procédure de rapprochement distincte, notamment pour les émissions v1 dépourvues de signature.

Le client d’origine conservait sa clé à deux lignes sous `~/.blockwave/<identifiant>.key`. Pour réutiliser **l’adresse** lors d’une nouvelle inscription v2, exécuter les commandes suivantes sur le poste propriétaire de la clé. Garder le fichier source sous son contrôle.

```powershell
mvn -pl core -am package
mkdir "$HOME/.blockwave2" -Force
java -cp core/target/core-2.0.0.jar tn.fss.blockwave.common.LegacyVault "$HOME/.blockwave/alice.key" "$HOME/.blockwave2/alice.bw"
.\scripts\desktop.bat
```

Le convertisseur demande le mot de passe du nouveau coffre dans la console, vérifie la paire et refuse d’écraser un fichier de destination. Dans JavaFX, cocher **Créer un nouveau portefeuille** avec le nom et le mot de passe choisis. L’application utilise le coffre déjà présent. Un même compte se connecte ensuite dans la PWA et importe la copie chiffrée. Pour une installation v2 qui possède déjà des comptes, sauvegarder les volumes PostgreSQL, les nœuds et les clés avant tout changement de version.

## Démonstration de huit minutes

| Temps | Manipulation | Preuve à montrer |
|---|---|---|
| 0–1 min | Ouvrir Compose et le tableau de bord | Services, réseau pédagogique, distinction USD disponibles/BTC réservés. |
| 1–2 min | Créer Alice et Bob dans deux profils, afficher le QR de Bob | Deux adresses distinctes et clés sur les clients. |
| 2–3 min | Alice achète 0,05 BTC et attend la confirmation | ID du paiement, hauteur du bloc et deux curseurs de réplication. |
| 3–5 min | Arrêter `node-b`, envoyer 0,01 BTC à Bob, observer les deux clients | État `MINED`, réserve d’Alice, solde de Bob inchangé pendant la panne et absence de notification pour ce paiement. |
| 5–6 min | Redémarrer `node-b`, suivre les deux portefeuilles | Même bloc sur les pairs, réserve libérée, réception de Bob et notification privée. |
| 6–7 min | Bob vend 0,002 BTC ; ouvrir le rapport de la journée | Crédit USD après confirmation et agrégats SOAP du portefeuille de Bob. |
| 7–8 min | Montrer le calcul de risque, le cours et un achat limite | Appel IIOP, cotation simulée identifiée, réserve USD puis annulation ou exécution au seuil. |

```sh
docker compose stop node-b
docker compose ps -a node-b
docker compose start node-b
docker compose logs --tail=20 monitor
```

**Captures pour le jury.** Garder le même identifiant de transaction visible sur la capture de l’historique et celle des hauteurs des pairs. Prendre une capture pendant la panne, puis une après la confirmation. Montrer le fragment `receivedSats` du rapport de Bob et la réponse du service de risque. Masquer les mots de passe, cookies et clés privées.

## Lire les états dans PostgreSQL

```sh
docker compose exec db psql -U bootstrap -d blockwave
```

```sql
SELECT height, left(hash,16) AS hash, tx_count FROM ledger_block ORDER BY height DESC LIMIT 5;
SELECT kind, status, sats, height FROM ledger_tx ORDER BY created_at DESC LIMIT 8;
SELECT name, height, seen_at FROM peer_cursor ORDER BY name;
SELECT owner, left(tx_id,12), message FROM member_notice ORDER BY id DESC LIMIT 6;
```

Quitter `psql` avec `\q`. Les opérations du scénario doivent être initiées par la PWA, JavaFX ou les clients de recette afin d’exercer la chaîne complète.
