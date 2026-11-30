# Attendly client

Next.js App Router client for the multi-tenant attendance API. It supports employee profile edits and location-aware clock in/out, plus the admin employee directory and pending attendance approvals.

## Requirements

- Node.js 20.9 or newer
- The backend from the repository root, available at `http://localhost:8080` (for example, `docker compose up --build -d`)

## Run locally

```sh
npm install
npm run dev
```

Open `http://localhost:3000`. The Next.js rewrite proxies `/api/v1/*` requests to the backend so browser requests do not need permissive backend CORS settings. To use another backend origin, set `ATTENDANCE_API_BASE_URL` before starting or building the app. It defaults to `http://localhost:8080`.

The top-right **View as** control selects the simulated API identity. Defaults are tenant `1`, admin actor `1`, and employee actor `6`. The UI sends `X-Tenant-Id`, `X-Actor-Id`, and `X-Actor-Role` with each API request. Change identity values in `src/components/app-shell.tsx` to match another seeded test account. This is a development/demo identity selector, not authentication; do not expose it as a production login flow.

Clock in/out requires browser location permission because the API requires coordinates. Employee administration is limited by the backend to offices assigned to the selected admin.

## Project structure

```text
src/
  app/                 App Router entry, layout, and global styles
  components/          Shared application shell and UI components
  features/
    admin/              Employee directory and attendance approvals
    employee/           Employee profile and clock actions
  lib/api/              API client and request/response types
```

## Verify

```sh
npm run lint
npm run typecheck
npm run build
```
