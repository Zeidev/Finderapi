# Düğünce API Client

Typed Python client for `https://api.dugunce.com.tr`, derived from the browser
network traffic of `https://dugunce.com.tr` and endpoint discovery on the API.

## Quick start

```bash
python api_client.py
```

No setup is needed: `.env` beside `api_client.py` provides the base URLs and any
optional session credentials. Only `requests` is required (Python 3.10+).

## Discovered API surface

### Public (no authentication required)

| Method | Endpoint | Notes |
| --- | --- | --- |
| `GET` | `/health` | `{"status":"ok","app":"dugunce-api"}` |
| `GET` | `/api/v1/invitations/{key}` | Public invitation payload; unknown key → 404 `Davetiye bulunamadı` |
| `POST` | `/api/v1/invitations/{key}/rsvp` | Body `{"rsvp": ...}`; invalid value → 422 `Geçersiz RSVP değeri: ...` |
| `POST` | `/api/v1/auth/magic-link` | Body `{"email": "..."}`; missing email → 400 `E-posta gerekli` |
| `POST` | `/api/v1/auth/verify` | Body `{"token": "..."}` or `{"code": "..."}`; invalid → 401 |
| `POST` | `/api/v1/auth/logout` | Returns `{"ok":true}` |
| `POST` | `/api/v1/helper/session` | Body `{"token": "..."}`; missing → 400 `Bağlantı gerekli`, invalid → 404 |
| `GET` | `https://dugunce.com.tr/` | Public `#sablonlar` template catalog (Zarif, Monogram, Editoryal, Lüks …) |

### Authenticated route groups (discovered, 401 when anonymous)

| Method | Endpoint | Error when anonymous |
| --- | --- | --- |
| `GET` | `/api/v1/auth/me` | `Oturum gerekli` |
| `GET` | `/api/v1/weddings`, `/api/v1/weddings/templates` | `Oturum gerekli` |
| `GET` | `/api/v1/invites` | `Oturum gerekli` |
| `GET` | `/api/v1/helper/tasks` | `Oturum gerekli veya süresi dolmuş` |
| `GET` | `/api/v1/admin/overview`, `/api/v1/admin/users`, `/api/v1/admin/weddings` | `Admin oturumu gerekli` |

Error envelope: `{"error": {"code": "...", "message": "..."}}`. Common codes are
`NOT_FOUND`, `UNAUTHORIZED`, `BAD_REQUEST`, `UNPROCESSABLE`, `RATE_LIMITED`,
`INTERNAL`.

CORS preflight (`OPTIONS` with `Origin`) is enabled for the `/api/v1/auth/*`,
`/api/v1/invitations/*`, `/api/v1/admin/*` and `/api/v1/helper/*` prefixes,
with `Access-Control-Allow-Headers: Content-Type, Accept`.

## Invitation templates caveat

There is **no unauthenticated JSON template-catalog endpoint** on
`api.dugunce.com.tr`: `/api/v1/templates`, `/api/v1/invitation-templates`,
`/api/v1/public/templates` and `/api/v1/catalog/templates` all return 404, while
`/api/v1/invitations/templates` is captured by the dynamic
`/api/v1/invitations/{key}` route (`Davetiye bulunamadı`). The authenticated
wedding catalog is `/api/v1/weddings/templates`.

`get_invitation_templates()` therefore parses the public template showcase on
`https://dugunce.com.tr/#sablonlar` and returns typed `InvitationTemplate`
objects; `get_wedding_templates()` calls the authenticated API route.

## Credentials & automatic re-authentication

All credentials live in `.env` beside the client (see `.env.example` for
placeholders). `.env` takes precedence over ambient environment variables.

- `DUGUNCE_SESSION_COOKIE`: full `Cookie` header for a browser session
- `DUGUNCE_AUTH_TOKEN`: bearer token for the `Authorization` header
- `DUGUNCE_ADMIN_COOKIE`: full `Cookie` header used for `/api/v1/admin/*` calls
- `DUGUNCE_MAGIC_LINK_TOKEN`: one-time token for `POST /api/v1/auth/verify`
- `DUGUNCE_SESSION_EXPIRES_AT`: Unix expiry timestamp for proactive re-auth
- `DUGUNCE_INVITATION_KEY`: optional invitation key used by `main()`
- `DUGUNCE_API_BASE_URL`, `DUGUNCE_SITE_BASE_URL`: base URL overrides

On 401/403 (or shortly before `DUGUNCE_SESSION_EXPIRES_AT`), the client
automatically calls `POST /api/v1/auth/verify` with `DUGUNCE_MAGIC_LINK_TOKEN`
and retries the request once. On 429 it honours the `Retry-After` header (up to
90 seconds by default) before raising `RateLimitError`.

Note: login uses one-time e-mail links delivered via Brevo, so obtaining a fresh
token requires access to the account's mailbox. No credentials were present in
the captured anonymous traffic.

## Usage examples

```python
from api_client import (
    DugunceClient,
    DugunceAPIError,
    get_health,
    get_invitation,
    get_invitation_templates,
    submit_rsvp,
    request_magic_link,
    verify_magic_link,
)

# Public read calls (zero configuration)
print(get_health())                       # HealthStatus(status='ok', app='dugunce-api')
for tpl in get_invitation_templates():
    print(tpl.name, tpl.font)

client = DugunceClient.from_env()

# Magic-link login flow
request_magic_link("couple@example.com", client)
verify_magic_link(token="TOKEN_FROM_EMAIL", client)
client.set_session_cookie("...")          # or store the cookie in .env

# Guest invitation + RSVP
try:
    invitation = get_invitation("INVITATION_KEY", client)
    print(invitation.data)
    submit_rsvp("INVITATION_KEY", "coming", guest_count=2, client=client)
except DugunceAPIError as exc:
    print(exc.code, exc.status_code, exc)
```

## Caveats

- The API rate-limits by IP (`x-ratelimit-limit: 30`, `x-ratelimit-remaining`,
  `Retry-After`); bursts of requests can trigger a long cooldown (~50 minutes
  observed after heavy probing). Space requests and respect `Retry-After`.
- The exact accepted `rsvp` enum and full 200 response schemas for invitation,
  auth and helper endpoints could not be observed without a live invitation key
  or mailbox; responses are kept as typed wrapper objects with the raw JSON in
  `.data` for forward compatibility.
- The site is in pre-launch ("YAKINDA") state, so the API surface may change.
