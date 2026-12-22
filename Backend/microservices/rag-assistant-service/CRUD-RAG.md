# CRUD de l’assistant RAG

Le service Flask conserve les conversations et les messages dans MySQL. ChromaDB fournit les passages documentaires et Ollama génère les réponses. Ce CRUD porte sur l’historique du chat. Il ne modifie pas les documents indexés.

## API

Toutes les routes ci-dessous commencent par `/api/ai`. Les paramètres `{c}` et `{m}` représentent les identifiants numériques de conversation et de message.

| Méthode | Chemin | Effet | Succès |
|---|---|---|---|
| POST | `/conversations` | Créer une conversation vide, titre facultatif | 201 |
| GET | `/conversations` | Lister ses conversations, par dernière activité décroissante | 200 |
| GET | `/conversations/{c}` | Lire la conversation et une page de messages | 200 |
| PATCH | `/conversations/{c}` | Renommer avec `{"title":"Solaire"}` | 200 |
| DELETE | `/conversations/{c}` | Supprimer définitivement la conversation et tous ses messages | 200 |
| POST | `/chat` | Poser une question, créer la conversation si `conversation_id` est absent ou nul | 200 |
| POST | `/conversations/{c}/messages` | Ajouter une question et sa réponse | 201 |
| GET | `/conversations/{c}/messages` | Lire la même page que le détail de la conversation | 200 |
| GET | `/conversations/{c}/messages/{m}` | Lire un message dans le champ `message` | 200 |
| PATCH | `/conversations/{c}/messages/{m}` | Corriger la dernière question et régénérer sa réponse | 200 |
| DELETE | `/conversations/{c}/messages/{m}` | Supprimer définitivement la question ciblée et sa réponse | 204 |

Le titre contient de 1 à 255 caractères après suppression des espaces aux extrémités. Par défaut il vaut `New conversation`. Si `/chat` crée la conversation, le titre reprend les 100 premiers caractères de la question.

Les listes acceptent `?page=1&limit=10`. La première page vaut 1. Pour les conversations, la taille par défaut est 10 et le maximum 50. Pour les messages, ces valeurs sont 20 et 100. Les messages sont classés par identifiant croissant. La pagination compte chaque message individuellement.

## Exemple dans Postman

1. Définir la variable Postman locale `access_token` puis envoyer `POST /api/ai/chat` avec le corps JSON suivant.

```json
{"question":"Comment publier une offre d’énergie ?", "lang":"fr"}
```

2. Relever `conversation_id`, `user_message_id` et `assistant_message_id`. La réponse contient aussi `question`, `answer`, `sources` et `chunks_retrieved`. La langue, les sources et le nombre de passages restent accessibles dans l’historique après génération.
3. Lire la réponse avec `GET /api/ai/conversations/{c}/messages/{assistant_message_id}`.
4. Corriger la question avec `PATCH /api/ai/conversations/{c}/messages/{user_message_id}` et le corps suivant.

```json
{"question":"Comment modifier une offre d’énergie ?", "lang":"fr"}
```

5. Relire la conversation. Les deux messages conservent leurs identifiants et dates de création. Si cette question est la seule et que le titre correspond toujours à son extrait initial, le titre suit la correction.
6. Pour supprimer cet échange, appeler `DELETE` sur la même URL que le `PATCH`. La conversation reste accessible.

## Règles et erreurs

- Une question contient de 1 à 4 000 caractères. Envoyer `lang` à chaque génération, y compris lors des corrections. Valeurs acceptées : `fr`, `ar`, `en` (par défaut). Un corps invalide, un rôle imposé au chat ou des identifiants contradictoires donnent 400.
- Envoyer un jeton Bearer Keycloak. Le sujet du jeton identifie le propriétaire. Une authentification absente ou invalide donne 401, un rôle insuffisant donne 403 et une panne de récupération des clés donne 503. Une conversation inaccessible ou un message hors de la conversation donne 404.
- Le serveur associe chaque question au message assistant suivant dans la même conversation. Modifier ou supprimer directement une réponse donne 409. Seule la dernière question est modifiable pour éviter de rendre les échanges suivants incohérents. Supprimer un échange plus ancien conserve les suivants tels quels, même s’ils y font référence.
- Le modèle reçoit au maximum dix messages précédents. Lors d’une correction, l’ancienne paire est exclue. Le serveur libère la connexion pendant la génération puis verrouille la conversation et vérifie à nouveau le contexte. Si celui-ci a changé, relire la conversation avant de réessayer (409).
- La question et la réponse sont enregistrées dans une même transaction. En cas d’échec de génération ou d’enregistrement du chat, le serveur répond 503 et annule les écritures.

## Tests

Depuis le dossier du service, avec les dépendances installées et Python 3.11 ou supérieur, exécuter sous PowerShell

```powershell
.\venv\Scripts\python.exe -m unittest -v tests.test_crud
```

Par défaut, les tests utilisent SQLite en mémoire. Pour tester les migrations sur une instance MySQL locale jetable, créer une base vide `rag_crud_test` et un compte `rag_test` limité à cette base. Définir `RAG_TEST_MYSQL_PORT` et `RAG_TEST_PASSWORD` pour ce compte puis relancer la commande. Les tests laissent les données dans cette base de test.

Le client de test Flask exerce les routes et la persistance. Le générateur est simulé pour contrôler les réponses, provoquer des erreurs et reproduire une écriture concurrente. La qualité des réponses et la connexion à Ollama et ChromaDB nécessitent un essai séparé.
