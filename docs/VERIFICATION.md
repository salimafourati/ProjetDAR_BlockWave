# Vérification de la livraison

| Contrôle | Résultat observé |
|---|---|
| Compilation du cœur Java et des nœuds | Réussie avec Java 21. |
| Coffres Java et Web Crypto | Ouverture croisée réussie dans les deux sens, avec rejet du mauvais mot de passe. |
| Transaction Web Crypto vérifiée en Java | Signature acceptée, soldes en satoshis exacts. Les essais de rejeu, de dépense sans fonds et d’émission par une autre autorité sont rejetés. |
| Consensus | Validation de la preuve de travail, rejet d’un Merkle altéré et adoption d’une branche valide plus longue. |
| Réplication | Deux processus Java communiquent réellement par TCP. Le second rattrape deux blocs, rejette une trame au HMAC incorrect et retrouve son bloc de tête après redémarrage. |
| Risque | Cas limites et catégories du calcul Python vérifiés indépendamment de l’ORB. |
| PWA | Tableau de bord, saisie et confirmation d’achat, navigation mobile et historique observés dans Chrome avec un serveur de test. Les captures utilisent des données illustratives. |
| Fichiers de configuration | Lecture des POM XML, du YAML Compose et validation d’une requête avec le schéma XSD du WSDL. |
| Validation système restante | Compilation Maven de tous les modules, lancement de JavaFX, installation sur téléphone physique et recette distribuée avec les conteneurs réels. Maven, Docker et les bibliothèques JavaFX étaient absents du poste de préparation. |

## Reproduire les contrôles

Depuis le dossier BlockWave, lancer `python scripts/verify-local.py` pour le test indépendant du broker et de PostgreSQL. Il crée des données temporaires et utilise deux processus de nœud.

Lancer `mvn -B verify` pour compiler tous les modules et exécuter les tests JUnit. Pour le test navigateur automatisé :

```sh
python -m pip install -r tests/browser/requirements.txt
python -m playwright install chromium
python tests/browser/test_pwa.py
```

Pour la recette complète sur une instance de démonstration, lancer la pile comme indiqué dans le README, installer les dépendances de tests, puis exécuter :

```sh
python -m pip install -r tests/requirements.txt
python tests/smoke.py --pause-node
```

Le script crée deux comptes, achète des BTC simulés, vérifie le rejeu idempotent et coupe temporairement le second nœud. Il contrôle les réservations et l’absence de crédit ou de notification avant réplication, redémarre le pair, puis vérifie le règlement, le WebSocket, le rapport SOAP, la vente et les ordres limites. La configuration GitHub Actions reprend ces étapes sur un runner équipé. Son résultat dépend de son exécution dans le dépôt d’accueil.
