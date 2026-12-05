# Local fake API contract

Base URL: `http://127.0.0.1:8080`. Local development only; JSON errors use `{ "error": "..." }`. Authenticated routes require `Authorization: Bearer <accessToken>`. Tokens are process-local and disappear on restart.

| Method | Path | Purpose |
|---|---|---|
| GET | `/health` | Development health and mode |
| POST | `/v1/auth/register` | Create a local account; returns access token and public user |
| POST | `/v1/auth/login` | Sign in; returns access token and public user |
| GET | `/v1/me` | Current public account |
| POST | `/v1/folders` | Create folder (`name`, optional `parentId`) |
| GET | `/v1/files?parentId=root` | List own non-trashed files in a folder |
| POST | `/v1/files` | Upload fake file (`name`, `mimeType`, `contentBase64`, optional `folderId`) |
| GET | `/v1/files/{id}/content` | Download own file bytes |
| DELETE | `/v1/files/{id}` | Move own file to trash |
| POST | `/v1/files/{id}/restore` | Restore own file |
| GET | `/v1/photos` | List own non-trashed image/video items |

Registration/login body: `{ "email": "person@example.test", "password": "at-least-10-characters" }`. Upload is limited to 2 MiB decoded bytes. `qualityMode: "storage-saver"` returns `501` until real client-side conversion is implemented. These limits and JSON transport are temporary prototype choices, not Telegram limits or production upload recommendations.

This contract has no pagination, refresh/revoke, sharing, folder listing endpoint, rate limiting, idempotency, MongoDB persistence, or Storage Saver processing yet. Do not deploy it publicly.
