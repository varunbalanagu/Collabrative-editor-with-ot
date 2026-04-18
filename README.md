# Collaborative Editor with Operational Transformation (Spring Boot)

A real-time collaborative text editor backend using:

- Spring Boot (REST + WebSocket)
- PostgreSQL (document persistence)
- Custom Operational Transformation (OT) logic for concurrent edits
- Docker + Docker Compose for one-command startup

## Features

- Document lifecycle API
  - `POST /api/documents`
  - `GET /api/documents`
  - `GET /api/documents/{documentId}`
  - `DELETE /api/documents/{documentId}`
  - `GET /api/documents/{documentId}/users`
- WebSocket endpoint: `ws://localhost:8080/ws`
- Real-time message types
  - `JOIN`, `OPERATION`, `CURSOR`, `LEAVE`
  - Server emits `INIT`, `USER_JOINED`, `OPERATION`, `CURSOR`, `USER_LEFT`, `ERROR`
- OT conflict resolution for:
  - `insert` vs `insert`
  - `delete` vs `delete`
  - `insert` vs `delete` and `delete` vs `insert`
- Persistence after each accepted operation
- Small browser frontend served from `/` for document management and live collaboration

## Frontend

Open `http://localhost:8080/` after starting the app. The page lets you:

- Create and list documents
- Open a document into the editor pane
- Join a WebSocket collaboration session
- Send insert, delete, and cursor messages
- Watch broadcast events and OT updates in the activity log

## Project Structure

- `src/main/java/com/collab/editor/controller` REST controllers
- `src/main/java/com/collab/editor/service/CollaborationService.java` state + persistence
- `src/main/java/com/collab/editor/ws/CollaborativeWebSocketHandler.java` WebSocket protocol
- `src/main/java/com/collab/editor/ws/OTEngine.java` OT transform logic
- `docker-compose.yml`, `Dockerfile`, `.env.example`
- `test-websocket.sh` test/demo script

## Environment Variables

See `.env.example`.

Required:

- `DATABASE_URL`
- `APP_PORT`

Also supported:

- `DB_USERNAME`
- `DB_PASSWORD`

## Run with Docker Compose

```bash
docker-compose up --build
```

Services:

- App: `http://localhost:8080`
- DB: `localhost:5432`

Health checks:

- App: `GET /health`
- DB: `pg_isready`

## REST API

### Create document

```http
POST /api/documents
Content-Type: application/json

{
  "title": "My Doc",
  "content": "Hello"
}
```

Response `201`:

```json
{
  "id": "uuid",
  "title": "My Doc",
  "content": "Hello",
  "version": 0
}
```

### List documents

```http
GET /api/documents
```

Response `200`:

```json
[
  {
    "id": "uuid",
    "title": "My Doc"
  }
]
```

### Get document

```http
GET /api/documents/{documentId}
```

Response `200`:

```json
{
  "id": "uuid",
  "title": "My Doc",
  "content": "Hello",
  "version": 0
}
```

Response `404` if missing.

### Delete document

```http
DELETE /api/documents/{documentId}
```

Response `204`.

### Get active users

```http
GET /api/documents/{documentId}/users
```

Response `200`:

```json
[
  {
    "userId": "u1",
    "username": "Alice"
  }
]
```

## WebSocket Protocol

Endpoint: `/ws`

### JOIN (client)

```json
{
  "type": "JOIN",
  "documentId": "doc-id",
  "userId": "u1",
  "username": "Alice"
}
```

### INIT (server to joiner)

```json
{
  "type": "INIT",
  "content": "...",
  "version": 0,
  "users": [
    {"userId": "u1", "username": "Alice"}
  ]
}
```

### USER_JOINED (server to others)

```json
{
  "type": "USER_JOINED",
  "userId": "u2",
  "username": "Bob"
}
```

### OPERATION (client)

```json
{
  "type": "OPERATION",
  "documentId": "doc-id",
  "userId": "u1",
  "operation": {
    "type": "insert",
    "position": 0,
    "text": "X"
  },
  "clientVersion": 0
}
```

For delete:

```json
{
  "type": "OPERATION",
  "documentId": "doc-id",
  "userId": "u1",
  "operation": {
    "type": "delete",
    "position": 2,
    "length": 3
  },
  "clientVersion": 4
}
```

### OPERATION (server broadcast to others)

```json
{
  "type": "OPERATION",
  "userId": "u1",
  "username": "Alice",
  "operation": {
    "type": "insert",
    "position": 0,
    "text": "X"
  },
  "serverVersion": 1
}
```

### CURSOR (client)

```json
{
  "type": "CURSOR",
  "documentId": "doc-id",
  "userId": "u1",
  "position": 5
}
```

### CURSOR (server broadcast to others)

```json
{
  "type": "CURSOR",
  "userId": "u1",
  "username": "Alice",
  "position": 5
}
```

### LEAVE (client)

```json
{
  "type": "LEAVE",
  "documentId": "doc-id",
  "userId": "u1"
}
```

### USER_LEFT (server broadcast to others)

```json
{
  "type": "USER_LEFT",
  "userId": "u1",
  "username": "Alice"
}
```

## OT Behavior Example

If content is `abc`, and both clients start from version `0`:

- A inserts `X` at position `0`
- B inserts `Y` at position `3`

When A is processed first, B is transformed to apply after A and final content becomes `XabcY`, version `2`.

## Test Script

`test-websocket.sh` demonstrates:

1. Create document
2. Connect two WebSocket clients
3. Send JOINs
4. Send concurrent operations
5. Print outputs
6. Fetch final document state

Requires `curl` and `websocat`.
