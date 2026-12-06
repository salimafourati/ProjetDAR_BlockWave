# Réalisation et lancement du projet

## Étapes de réalisation

1. Développer la blockchain : transactions, blocs, signatures, Merkle Tree et minage.
2. Ajouter PostgreSQL pour conserver les données.
3. Développer les quatre services RMI.
4. Intégrer JMS pour le traitement des transactions.
5. Ajouter la réplication TCP et le monitoring UDP.
6. Intégrer les services SOAP et CORBA.
7. Développer la gateway REST et WebSocket.
8. Développer les interfaces JavaFX et PWA.
9. Configurer le déploiement avec Docker Compose.

## Lancement

Prérequis : Docker avec Compose v2 et Python 3. Pour JavaFX, installer également JDK 21 et Maven 3.9.

Depuis le dossier du projet :

```powershell
python scripts/bootstrap.py
docker compose config --quiet
docker compose up -d --build
docker compose ps -a
```

Ouvrir http://localhost:8080 pour accéder à la PWA.

Pour lancer JavaFX sous Windows :

```powershell
.\scripts\desktop.bat
```

Sous Linux ou macOS : `sh scripts/desktop.sh`.

## Accès depuis un téléphone

Le téléphone et le PC doivent être connectés au même réseau Wi-Fi. Ajouter l'adresse IP réelle du PC dans `.env` avec `MOBILE_HOST`, puis lancer :

```powershell
docker compose -f docker-compose.yml -f compose.mobile.yml up -d --build
```

Le profil mobile utilise HTTPS. Le téléphone doit faire confiance au certificat de démonstration avant d'accéder à l'adresse HTTPS du PC. Retirer cette confiance après la démonstration.

## Scénario de démonstration

1. Créer deux portefeuilles Alice et Bob.
2. Acheter 0,05 BTC simulé avec Alice.
3. Envoyer 0,01 BTC à Bob et observer la confirmation.
4. Consulter les soldes, les notifications et l'historique.
5. Tester une vente et afficher un rapport SOAP.
6. Montrer le score de risque et l'état des nœuds.

Pour tester la réplication sur une instance de démonstration, arrêter le second nœud avant un nouveau paiement, puis le redémarrer :

```powershell
docker compose stop node-b
docker compose start node-b
```

Le paiement doit rester en attente de confirmation tant que les deux nœuds n'ont pas acquitté le bloc.

## Arrêt et redémarrage

```powershell
docker compose stop
docker compose start
```

Les données sont conservées dans les volumes Docker.
