# WarmConnect Frontend

React 19 + Vite 8 browser client for WarmConnect. Includes the public landing page, JWT authentication flows, all four role-specific dashboards (Donor, Volunteer, Beneficiary, Admin), pickup scheduling UI, location-based volunteer discovery, private image uploads/previews, the in-app notification center, and role-scoped statistics panels.

## Local setup

```powershell
cd frontend
npm ci
Copy-Item .env.example .env.local
npm run dev
```

By default, Vite serves the frontend on `http://localhost:5173` and proxies `/api` requests to the Spring Boot backend at `http://localhost:8080`.

Environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `VITE_API_BASE_URL` | `/api` | API base path used by the frontend service |
| `VITE_BACKEND_URL` | `http://localhost:8080` | Vite development proxy destination |

Set `VITE_API_BASE_URL` to an absolute API URL when running without the Vite proxy. Cross-origin deployment then requires the backend to allow the frontend origin. Never put AWS credentials, JWT signing keys, or passwords in Vite environment variables; `VITE_*` values are exposed to browser code.

## Authentication and Dashboards

- Login sends `email` and `password` to `POST /api/auth/login`. The backend returns a bearer token, expiry, user ID, email, and role.
- Registration sends `fullName`, `email`, `phone`, `password`, and `role` to `POST /api/auth/register`. Public role options are limited to `DONOR` and `BENEFICIARY`; backend authorization remains authoritative.
- Access tokens and session metadata are stored in `sessionStorage` until logout, tab close, token expiry, or a `401` response.
- Protected routes redirect guests to `/login` and route signed-in users to their role dashboard (`/donor`, `/volunteer`, `/beneficiary`, `/admin`) or `/account`.

## Verification

```powershell
node --test tests/services.test.mjs
npm run lint
npm run build
```

See the root [README.md](../README.md) and [Local Setup Guide](../docs/local-setup-guide.md) for full instructions.
