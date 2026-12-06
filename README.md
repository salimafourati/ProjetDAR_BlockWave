# BlockWave

## Présentation

BlockWave est un projet réalisé dans le cadre du module Développement d'Applications Réparties (DAR).

Il s'agit d'une application basée sur une blockchain privée qui permet de simuler des transactions Bitcoin. L'utilisateur peut gérer son portefeuille, acheter, vendre et transférer des BTC simulés.

Le projet dispose de deux interfaces : une application desktop JavaFX et une application web progressive (PWA) accessible sur ordinateur et téléphone.

## Fonctionnalités

- Création de comptes et authentification.
- Gestion des portefeuilles.
- Achat, vente et transfert de BTC simulés.
- Signature et validation des transactions.
- Minage des blocs.
- Réplication de la blockchain entre deux nœuds.
- Notifications en temps réel.
- Consultation de l'historique des transactions.
- Génération de rapports.
- Calcul du score de risque.

## Technologies utilisées

| Technologie | Rôle |
|---|---|
| Java RMI | Services d'authentification, de portefeuille, de paiement et de trading |
| TCP | Réplication de la blockchain |
| UDP | Surveillance des nœuds |
| JMS / ActiveMQ | Gestion des messages et des notifications |
| JNDI | Recherche des services et des ressources |
| SOAP | Génération des rapports |
| CORBA / Python | Calcul du risque |
| REST / Spring Boot | Communication avec les clients |
| WebSocket | Mise à jour en temps réel |
| PostgreSQL | Stockage des données |
| JavaFX | Interface desktop |
| HTML, CSS, JavaScript | Interface PWA |
| Docker Compose | Déploiement des services |
| Maven | Gestion du projet Java |

## Structure du projet

```text
BlockWave/
├── core/          # Blockchain
├── engine/        # Services RMI et minage
├── messaging/     # JMS et JNDI
├── node/          # TCP et UDP
├── gateway/       # REST et WebSocket
├── reporting/     # SOAP
├── risk/          # CORBA et Python
├── desktop/       # Interface JavaFX
├── pwa/           # Interface web et mobile
├── infra/         # Configuration
├── scripts/       # Scripts de lancement
├── tests/         # Tests
├── docs/          # Documentation
├── docker-compose.yml
└── pom.xml
```

## Installation et exécution

### Prérequis

- Docker Desktop
- Python 3
- JDK 21
- Maven 3.9

### Cloner le projet

```bash
git clone https://github.com/salimafourati/ProjetDAR_BlockWave.git
cd ProjetDAR_BlockWave
```

### Démarrer les services

```bash
python scripts/bootstrap.py
docker compose up -d --build
```

### Vérifier les conteneurs

```bash
docker compose ps -a
```

### Accéder à l'application web

http://localhost:8080

### Lancer l'application JavaFX

```powershell
.\scripts\desktop.bat
```

### Arrêter les services

```bash
docker compose stop
```

## Aperçu de l'application

### Interface web

![Interface web](docs/visuels/pwa-bureau.jpg)

### Interface mobile

![Interface mobile](docs/visuels/pwa-mobile.jpg)

## Documentation

- [Architecture du projet](docs/ARCHITECTURE.md)
- [Protocoles de communication](docs/CONTRATS.md)
- [Implémentation et déploiement](docs/IMPLEMENTATION.md)
- [Tests et vérification](docs/VERIFICATION.md)

## Réalisé par

- Salima Fourati
- Rahma Saidi

**Faculté des Sciences de Sfax**

- Niveau : LSI 3
- Module : Développement d'Applications Réparties
- Année universitaire : 2026–2027
