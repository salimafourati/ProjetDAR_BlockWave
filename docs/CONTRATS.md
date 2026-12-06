# Communication entre les services

## Protocoles utilisés

| Protocole | Rôle dans BlockWave |
|---|---|
| RMI | Appeler les services Auth, Wallet, Payment et Trading à distance. |
| JNDI | Retrouver les services RMI et les ressources JMS. |
| JMS Queue | Envoyer les transactions au mineur (`tx.pending`). |
| JMS Topic | Diffuser les cours BTC et les notifications. |
| TCP | Répliquer les blocs et recevoir les confirmations des nœuds. |
| UDP | Envoyer régulièrement l'état des nœuds au moniteur. |
| REST | Relier les interfaces à la gateway Spring Boot. |
| WebSocket | Actualiser les cours et les notifications en temps réel. |
| SOAP | Générer un rapport des transactions confirmées. |
| CORBA | Appeler le service Python de calcul du risque. |

## Principales routes REST

| Méthode | Route | Rôle |
|---|---|---|
| GET | `/api/health` | Vérifier la disponibilité de la gateway. |
| POST | `/api/auth/register` | Créer un compte. |
| POST | `/api/auth/login` | Se connecter. |
| POST | `/api/auth/logout` | Se déconnecter. |
| GET | `/api/wallet` | Consulter le portefeuille. |
| GET | `/api/transactions` | Consulter l'historique. |
| POST | `/api/payments` | Envoyer des BTC. |
| POST | `/api/trades` | Acheter ou vendre des BTC. |
| GET | `/api/market` | Consulter le cours BTC/USD. |
| POST | `/api/risk` | Calculer le score de risque. |
| GET | `/api/orders` | Consulter les ordres limites. |
| GET | `/api/network` | Consulter l'état du réseau. |
| GET | `/api/reports/wallet` | Obtenir un rapport. |

Une réponse HTTP 202 signifie que l'opération est acceptée pour traitement, mais pas encore confirmée.

## SOAP et CORBA

Le service SOAP `GetWalletReport` retourne le nombre de transactions confirmées ainsi que les montants reçus et envoyés pour une période donnée.

WSDL : http://localhost:8081/soap/reporting.wsdl

Le service CORBA `RiskService.assess` calcule un score de risque entre 0 et 100 selon le montant engagé par rapport aux fonds disponibles et le type d'opération. Le score est informatif.

## Ports principaux

| Service | Port |
|---|---|
| Gateway REST / WebSocket | 8080 |
| SOAP | 8081 |
| Registre RMI | 1099 (interne) |
| ActiveMQ | 61616 (interne) |
| Nœuds TCP | 9001 (interne) |
| Moniteur UDP | 9999 (interne) |
| CORBA | 2809 (interne) |
