# Tests et vérification

## Tests réalisés pendant la préparation du projet

| Test | Résultat rapporté |
|---|---|
| Compilation du cœur Java et des nœuds | Réussie avec Java 21. |
| Coffres Java et Web Crypto | Compatibilité vérifiée. |
| Signatures des transactions | Signatures valides acceptées et opérations invalides rejetées. |
| Blockchain | Preuve de travail et validation des blocs vérifiées. |
| Réplication TCP | Synchronisation et reprise après redémarrage vérifiées. |
| Calcul du risque | Calcul Python testé indépendamment de CORBA. |
| PWA | Interface testée dans Chrome avec un serveur de test et des données illustratives. |
| Configuration | Fichiers Maven, Compose et requête SOAP vérifiés. |

## Vérifications restantes dans le rapport initial

- Compilation Maven de tous les modules.
- Lancement et test du client JavaFX.
- Installation de la PWA sur un téléphone physique.
- Test complet des services avec Docker Compose.

Ces résultats correspondent au rapport initial et doivent être actualisés après les nouveaux tests.

## Commandes de test

Depuis le dossier du projet :

```powershell
mvn -B verify
python scripts/verify-local.py
```

Pour tester l'application avec les conteneurs démarrés :

```powershell
python -m pip install -r tests/requirements.txt
python tests/smoke.py
```

Pour tester également la reprise après l'arrêt temporaire d'un nœud, sur une instance de démonstration :

```powershell
python tests/smoke.py --pause-node
```

Le workflow GitHub Actions permet aussi de lancer des vérifications automatiques. Consulter l'onglet Actions pour connaître leurs résultats.
