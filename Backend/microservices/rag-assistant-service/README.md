# Assistant EnergyShare

Le service Flask expose le chat et l’[historique](CRUD-RAG.md) sur le port 5006. La Gateway route `/api/ai/**` sur le port 8090. L’historique est stocké dans MySQL. Les requêtes de consultation ne créent ni offre, ni réservation, ni relevé.

## Démarrage local sous PowerShell

Depuis ce dossier, utiliser Python 3.11. Créer le fichier local uniquement s’il n’existe pas encore.

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
if (!(Test-Path venv)) { py -3.11 -m venv venv }
.\venv\Scripts\python.exe -m pip install -r requirements.txt
```

Configurer le compte MySQL sur la base `energyshare_rag_db` avec les droits de migration. Renseigner `MYSQL_PASSWORD` et `SECRET_KEY` localement. Ne pas publier le fichier .env. Prévoir les services Keycloak, Marketplace, Monitoring et Ollama avec le modèle défini par `OLLAMA_MODEL`. Pour un lancement sans Eureka, régler `EUREKA_CLIENT_ENABLED=false`.

```powershell
.\venv\Scripts\python.exe -m flask --app run:app db upgrade
.\venv\Scripts\python.exe -m app.rag.load_data
.\venv\Scripts\python.exe run.py
```

La première indexation télécharge MiniLM s’il manque dans le cache. Pour réutiliser un cache complet hors ligne, définir `HF_HUB_OFFLINE=1`. La migration ajoute la dernière activité, la langue, les sources et le nombre de passages. Les anciens échanges sous l’identité de développement restent dans MySQL sans attribution automatique à un compte.

## Authentification

Toutes les routes métier exigent un jeton Bearer signé en RS256 par le royaume energyshare. Le service vérifie l’émetteur, l’audience `energyshare-api`, les dates et le rôle de royaume USER ou ADMIN. Le propriétaire est toujours le sujet `sub`, y compris pour un administrateur. Les options DEV_AUTH_ENABLED et DEV_USER_ID sont ignorées. Le champ `household_id` est nécessaire pour consulter les données du foyer. Seul Monitoring reçoit le jeton lors de cette consultation.

Dans Postman, définir `access_token` dans l’environnement local. La collection Offres-RAG crée des offres et nécessite aussi `household_id` et un foyer de test disposant de 5 kWh libres. Les autres collections sont décrites dans `integration/`.

```powershell
$headers = @{ Authorization = "Bearer $env:ENERGYSHARE_ACCESS_TOKEN" }
$body = @{ question = "Quel est mon surplus aujourd’hui ?"; lang = "fr" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8090/api/ai/chat -Headers $headers -ContentType 'application/json; charset=utf-8' -Body $body
```

## Questions prises en charge

| Exemple | Traitement |
|---|---|
| Offres disponibles à Tunis pour 5 kWh à moins de 1 TND demain ? | Offre couvrant la journée, prix maximal et quantité minimale |
| Demandes ouvertes à Sfax pour 3 kWh page 2 | Quantité restante minimale, cinq résultats par page |
| Je produis 10 kWh et je consomme 7 kWh | Calcul local pour une même période |
| Ma consommation du 2026-01-01 au 2026-01-05 ? | Bilan Monitoring, dates incluses |
| Mes alertes non lues ? | Nombre d’alertes du foyer |
| Comment publier une offre ? | Recherche documentaire puis sélection d’un passage |

Le bilan porte par défaut sur aujourd’hui en heure de Tunis. Le surplus déclaré ne déduit pas les offres déjà engagées. Les filtres reposent sur des expressions courantes, avec des dates ISO pour les intervalles. Les termes non reconnus peuvent nécessiter une reformulation.

## Index et réponses

Les documents de `knowledge_base/energyshare` sont destinés à des éditeurs de confiance. Un fichier commençant par `<!-- en fr ar -->` contient un fait par paragraphe, avec trois lignes dans cet ordre. Le modèle choisit un numéro parmi les passages proposés ou zéro si aucun ne répond. Le serveur restitue le texte indexé dans la langue choisie. Cela limite les inventions, mais un passage hors sujet reste possible. Les documents ordinaires sont restitués dans leur langue d’origine.

L’extraction traite le texte UTF-8, le HTML, les PDF à couche texte, les paragraphes Office et OpenDocument, les cellules Excel et les pages EPUB. Elle ne réalise pas d’OCR. Les documents illisibles interrompent la publication. La commande d’indexation vérifie la nouvelle collection avant de remplacer le manifeste. Les anciennes collections restent sur disque. Ajouter `--force` pour reconstruire à contenu identique.

## Docker et diagnostic

Depuis la racine, fournir les variables requises par docker-compose.yml, notamment RAG_SECRET_KEY, RAG_MYSQL_PASSWORD et RAG_MYSQL_ROOT_PASSWORD. Ollama doit être joignable depuis le conteneur via RAG_OLLAMA_BASE_URL. Les autres services sont joints par leur nom Docker. Le conteneur applique les migrations et vérifie l’index au démarrage.

Le conteneur demande une génération CPU par défaut pour éviter les erreurs CUDA sur cette machine. Définir `RAG_OLLAMA_NUM_GPU=auto` à la racine pour laisser Ollama choisir le matériel. Hors Docker, `OLLAMA_NUM_GPU=0` force le CPU. En mode automatique, une erreur CUDA déclenche une tentative sur CPU.

```powershell
docker compose config --quiet
docker compose up -d --build rag-assistant-service
```

- `GET /health` vérifie le processus.
- `GET /health/db` vérifie la connexion SQL.
- `GET /health/ready` vérifie le schéma, les clés publiques, les offres, Monitoring, la présence du modèle et une recherche vectorielle. Cette sonde peut charger MiniLM. Elle ne lance aucune génération.
- La Gateway réserve les équivalents sous `/rag/health` aux administrateurs. La route de disponibilité nécessite une Gateway reconstruite.

## Vérification

Depuis le dossier du microservice, les tests isolés utilisent SQLite en mémoire. Laisser RAG_TEST_MYSQL_PORT vide pour éviter les écritures dans la base de test MySQL. Pour les tests en ligne, saisir un jeton d’accès Keycloak USER ou ADMIN valide, sans le préfixe Bearer. Le jeton reste dans la session de test.

```powershell
.\venv\Scripts\python.exe -m unittest discover -s tests
try {
    $env:RAG_LIVE = "1"
    $env:RAG_LIVE_TOKEN = Read-Host "Jeton Keycloak" -MaskInput
    .\venv\Scripts\python.exe -m unittest -v tests.test_live.LiveServices
} finally {
    Remove-Item Env:RAG_LIVE_TOKEN, Env:RAG_LIVE -ErrorAction SilentlyContinue
}
$env:RAG_INFERENCE = "1"
.\venv\Scripts\python.exe -m unittest -v tests.test_live.LiveInference
```

La dernière suite charge MiniLM et llama3 ensemble. Prévoir de la mémoire et de l’espace libre suffisants. Réduire RAG_CONCURRENCY à 1 pour éviter les générations simultanées sur une machine limitée.
