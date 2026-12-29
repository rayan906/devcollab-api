# DevCollab — Multi-Tenant Project & Task Collaboration API

A production-ready Spring Boot 3 REST API for multi-workspace team collaboration, featuring 4-tier RBAC, stateless JWT authentication with refresh token rotation & reuse detection, Redis read-through caching, Flyway schema migrations, asynchronous email notifications, dynamic JPA Specification filtering with pagination, and OpenAPI/Swagger documentation.

## Architecture Overview

```
Client (REST / Swagger UI)
   │
   ▼
Spring Security + JwtAuthFilter (Stateless Bearer Auth)
   │
   ▼
Controllers (/api/auth, /api/workspaces, /api/projects, /api/tasks)
   │
   ├──► WorkspaceAccessService (4-tier RBAC + tenant/visibility checks)
   ├──► WorkspaceCacheService ──► Redis (10-min TTL + write eviction)
   ├──► JPA Repositories & TaskSpecification ──► PostgreSQL (Flyway V1)
   └──► ApplicationEventPublisher
           │ (AFTER_COMMIT)
           ▼
        NotificationEventListener (@Async ThreadPoolTaskExecutor) ──► SMTP / Mailpit
```

## Key Engineering Features

- **Authentication & Token Rotation**:
  - `POST /api/auth/register`, `/login`, `/refresh`, `/logout`
  - BCrypt password hashing, HMAC-SHA256 JWT access tokens, and opaque refresh tokens persisted in PostgreSQL.
  - Replay/reuse detection on revoked refresh tokens automatically revokes all active tokens for that user.
- **Multi-Tenant Isolation & 4-Tier RBAC**:
  - Roles: `OWNER`, `ADMIN`, `MEMBER`, `VIEWER`.
  - Strict tenant boundary checks across workspaces, projects (`PUBLIC` vs `PRIVATE`), tasks, subtasks, comments, and activity logs.
- **Dynamic Filtering & Pagination**:
  - `GET /api/projects/{projectId}/tasks` supports composable `status`, `priority`, `assigneeId`, and `search` filters via Spring Data `JpaSpecificationExecutor` + `Pageable` (`PagedResponse<T>`), with batched descendant subtask loading to avoid N+1 queries.
- **Redis Caching (`10m` TTL)**:
  - `WorkspaceCacheService` caches workspace metadata and member lists after RBAC checks and proactively evicts entries on workspace/member mutations.
- **Async Notification Pipeline**:
  - `@TransactionalEventListener(phase = AFTER_COMMIT)` paired with `@Async("notificationExecutor")` dispatches task assignment, workspace invite, and comment notifications off the request thread.
- **Database Migrations & Validation**:
  - Versioned Flyway SQL migrations (`src/main/resources/db/migration/V1__init.sql`) with indexed foreign-key/filter columns and `spring.jpa.hibernate.ddl-auto=validate`.

## Quick Start (Docker Compose)

1. Copy `.env.example` to `.env` and set `JWT_SECRET` (generate one with `openssl rand -hex 32`):
   ```bash
   cp .env.example .env
   ```
2. Start PostgreSQL, Redis, Mailpit, and the Spring Boot API:
   ```bash
   docker compose up --build
   ```
3. Explore the API & tools:
   - **Swagger UI**: `http://localhost:8080/swagger-ui.html`
   - **OpenAPI Spec**: `http://localhost:8080/v3/api-docs`
   - **Health Check**: `http://localhost:8080/actuator/health`
   - **Mailpit UI (Async Emails)**: `http://localhost:8025`

## Running Locally Without Docker

1. Ensure PostgreSQL and Redis are running locally (or link a Neon branch via `neon link`).
2. Copy `.env.example` to `.env` and configure `DB_PASSWORD` (or `DATABASE_URL` in `.env.local` for Neon) and `JWT_SECRET`.
3. Run tests and start the app:
   ```bash
   mvn test
   mvn spring-boot:run
   ```

## Free Cloud Deployment (Render + Neon + Upstash)

- **Database**: Neon PostgreSQL (`DATABASE_URL` pooled + `DATABASE_URL_UNPOOLED` direct, auto-translated to JDBC by `NeonDatabaseEnvironmentPostProcessor`, or `DB_URL` / `DB_USERNAME` / `DB_PASSWORD`).
- **Cache**: Upstash Redis (`REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED=true`).
- **Compute**: Render Web Service (`main` branch, **Docker** runtime, health check path `/actuator/health`). Set `JWT_SECRET`, `JPA_DDL_AUTO=validate`, `FLYWAY_ENABLED=true`, `CACHE_TYPE=redis`, `MAIL_ENABLED=false`.

## API Endpoints

| Area | Method & Path | Description |
| :--- | :--- | :--- |
| **Auth** | `POST /api/auth/register` | Register account and receive access + refresh tokens |
| | `POST /api/auth/login` | Authenticate user |
| | `POST /api/auth/refresh` | Rotate refresh token and issue new JWT |
| | `POST /api/auth/logout` | Revoke active refresh tokens |
| **Workspaces** | `POST /api/workspaces` | Create workspace (caller becomes `OWNER`) |
| | `GET /api/workspaces` | List workspaces for current user |
| | `GET /api/workspaces/{id}` | Get workspace metadata (Redis cached) |
| | `PUT /api/workspaces/{id}` | Update workspace (`OWNER`/`ADMIN`) |
| | `DELETE /api/workspaces/{id}` | Delete workspace (`OWNER`) |
| | `POST /api/workspaces/{id}/invite` | Invite member by email (`OWNER`/`ADMIN`) |
| | `GET /api/workspaces/{id}/members` | List workspace members (Redis cached) |
| | `DELETE /api/workspaces/{id}/members/{userId}` | Remove member (`OWNER`/`ADMIN`) |
| **Projects** | `POST /api/workspaces/{workspaceId}/projects` | Create project (`OWNER`/`ADMIN`) |
| | `GET /api/workspaces/{workspaceId}/projects` | List accessible projects |
| | `GET /api/workspaces/{workspaceId}/projects/{projectId}` | Get project details |
| | `PUT /api/workspaces/{workspaceId}/projects/{projectId}` | Update project (`OWNER`/`ADMIN`) |
| | `DELETE /api/workspaces/{workspaceId}/projects/{projectId}` | Delete project (`OWNER`/`ADMIN`) |
| **Tasks** | `POST /api/projects/{projectId}/tasks` | Create task or subtask |
| | `GET /api/projects/{projectId}/tasks` | Filter & paginate top-level tasks |
| | `GET /api/projects/{projectId}/tasks/{taskId}` | Get task with subtasks |
| | `PUT /api/projects/{projectId}/tasks/{taskId}` | Update task & append activity log |
| | `DELETE /api/projects/{projectId}/tasks/{taskId}` | Delete task |
| | `POST /api/tasks/{taskId}/comments` | Add comment & notify participants |
| | `GET /api/tasks/{taskId}/comments` | List task comments |
| | `DELETE /api/tasks/{taskId}/comments/{commentId}` | Delete comment (author/`ADMIN`/`OWNER`) |
| | `GET /api/tasks/{taskId}/activity` | Get task audit log |
