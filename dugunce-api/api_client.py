"""Typed Python client for the Düğünce public API (api.dugunce.com.tr).

Discovered from the browser network traffic of https://dugunce.com.tr and from
endpoint probing of https://api.dugunce.com.tr (Rails / Passenger JSON API).

Credentials are read from ``.env`` beside this file; no secrets are embedded in
the code. Run ``python api_client.py`` for a zero-setup demonstration.
"""

from __future__ import annotations

import os
import re
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Mapping

import requests

DEFAULT_API_BASE = "https://api.dugunce.com.tr"
DEFAULT_SITE_BASE = "https://dugunce.com.tr"
ENV_FILE = Path(__file__).resolve().parent / ".env"

RsvpValue = str  # Server-validated enum; 422 "Geçersiz RSVP değeri: ..." when invalid.


# --------------------------------------------------------------------------- #
# .env loading (.env values take precedence over ambient environment variables)
# --------------------------------------------------------------------------- #
def load_env(path: Path = ENV_FILE) -> dict[str, str]:
    """Read ``NAME=value`` lines from *path* without adding a dependency."""
    values = dict(os.environ)
    if not path.is_file():
        return values
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        name, value = line.split("=", 1)
        name = name.strip()
        value = value.strip().strip('"').strip("'")
        if name:
            values[name] = value
    return values


# --------------------------------------------------------------------------- #
# Typed responses
# --------------------------------------------------------------------------- #
@dataclass(frozen=True)
class HealthStatus:
    """Response of ``GET /health``."""

    status: str
    app: str

    @classmethod
    def from_dict(cls, data: Mapping[str, Any]) -> "HealthStatus":
        return cls(status=str(data.get("status", "")), app=str(data.get("app", "")))


@dataclass(frozen=True)
class InvitationTemplate:
    """Public invitation template shown on the marketing page."""

    name: str
    font: str
    source_url: str


@dataclass(frozen=True)
class Invitation:
    """Wrapper around an invitation payload from ``GET /api/v1/invitations/{key}``.

    The server returns ``{"error": {"code": "NOT_FOUND", "message": "Davetiye
    bulunamadı"}}`` for unknown keys. Because the full 200 payload was not
    observable without a live invitation key, the decoded JSON is preserved in
    ``data`` for forward-compatible access.
    """

    key: str
    data: dict[str, Any]

    def field(self, name: str, default: Any = None) -> Any:
        return self.data.get(name, default)


# --------------------------------------------------------------------------- #
# Errors
# --------------------------------------------------------------------------- #
class DugunceAPIError(Exception):
    """Base error for non-2xx responses from the Düğünce API."""

    def __init__(
        self,
        message: str,
        *,
        status_code: int,
        code: str = "UNKNOWN",
        payload: Mapping[str, Any] | None = None,
    ) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.code = code
        self.payload = dict(payload or {})


class AuthenticationError(DugunceAPIError):
    """401/403: session required, expired, or invalid."""


class NotFoundError(DugunceAPIError):
    """404: route or invitation not found."""


class ValidationError(DugunceAPIError):
    """400/422: invalid or missing request field."""


class RateLimitError(DugunceAPIError):
    """429: rate limited (server sends ``Retry-After``)."""

    def __init__(
        self,
        message: str,
        *,
        status_code: int = 429,
        code: str = "RATE_LIMITED",
        payload: Mapping[str, Any] | None = None,
        retry_after: float = 0.0,
    ) -> None:
        super().__init__(message, status_code=status_code, code=code, payload=payload)
        self.retry_after = retry_after


_ERROR_TYPES = {
    "UNAUTHORIZED": AuthenticationError,
    "FORBIDDEN": AuthenticationError,
    "NOT_FOUND": NotFoundError,
    "BAD_REQUEST": ValidationError,
    "UNPROCESSABLE": ValidationError,
    "RATE_LIMITED": RateLimitError,
}


# --------------------------------------------------------------------------- #
# Client
# --------------------------------------------------------------------------- #
class DugunceClient:
    """Session-based client for api.dugunce.com.tr.

    ``from_env()`` loads ``.env`` from the client's own directory. Supported
    variables (all optional for anonymous endpoints):

    * ``DUGUNCE_SESSION_COOKIE`` — full ``Cookie`` header value for the user session
    * ``DUGUNCE_AUTH_TOKEN`` — Bearer token, sent as ``Authorization``
    * ``DUGUNCE_ADMIN_COOKIE`` — full ``Cookie`` header value for admin routes
    * ``DUGUNCE_MAGIC_LINK_TOKEN`` — one-time token for automatic re-auth on 401/403
    * ``DUGUNCE_SESSION_EXPIRES_AT`` — Unix timestamp for proactive re-auth
    * ``DUGUNCE_API_BASE_URL`` / ``DUGUNCE_SITE_BASE_URL`` — base URLs
    """

    def __init__(
        self,
        *,
        api_base: str = DEFAULT_API_BASE,
        site_base: str = DEFAULT_SITE_BASE,
        session_cookie: str = "",
        auth_token: str = "",
        admin_cookie: str = "",
        magic_link_token: str = "",
        session_expires_at: float | None = None,
        timeout: float = 15.0,
        max_retry_wait: float = 90.0,
    ) -> None:
        self.api_base = api_base.rstrip("/")
        self.site_base = site_base.rstrip("/")
        self.session_cookie = session_cookie
        self.auth_token = auth_token
        self.admin_cookie = admin_cookie
        self.magic_link_token = magic_link_token
        self.session_expires_at = session_expires_at
        self.timeout = timeout
        self.max_retry_wait = max_retry_wait
        self.session = requests.Session()
        self.session.headers.update(
            {
                "Accept": "application/json",
                "Accept-Language": "tr-TR,tr;q=0.9,en;q=0.8",
            }
        )
        self._apply_credentials()

    @classmethod
    def from_env(cls, env: Mapping[str, str] | None = None) -> "DugunceClient":
        """Construct a client from ``.env`` (overridden by explicit *env*)."""
        cfg = load_env() if env is None else dict(env)
        expires_raw = cfg.get("DUGUNCE_SESSION_EXPIRES_AT", "").strip()
        try:
            expires_at = float(expires_raw) if expires_raw else None
        except ValueError:
            expires_at = None
        return cls(
            api_base=cfg.get("DUGUNCE_API_BASE_URL") or DEFAULT_API_BASE,
            site_base=cfg.get("DUGUNCE_SITE_BASE_URL") or DEFAULT_SITE_BASE,
            session_cookie=cfg.get("DUGUNCE_SESSION_COOKIE", ""),
            auth_token=cfg.get("DUGUNCE_AUTH_TOKEN", ""),
            admin_cookie=cfg.get("DUGUNCE_ADMIN_COOKIE", ""),
            magic_link_token=cfg.get("DUGUNCE_MAGIC_LINK_TOKEN", ""),
            session_expires_at=expires_at,
        )

    def _apply_credentials(self) -> None:
        """Populate the session's Cookie / Authorization headers from config."""
        self.session.cookies.clear()
        cookie = self.session_cookie.strip()
        if cookie:
            for part in cookie.split(";"):
                if "=" in part:
                    name, value = part.split("=", 1)
                    self.session.cookies.set(name.strip(), value.strip())
            self.session.headers["Cookie"] = cookie
        else:
            self.session.headers.pop("Cookie", None)

        if self.auth_token:
            self.session.headers["Authorization"] = f"Bearer {self.auth_token}"
        else:
            self.session.headers.pop("Authorization", None)

    def set_session_cookie(self, cookie: str) -> None:
        """Update the session cookie on an existing client (e.g. after login)."""
        self.session_cookie = cookie
        self._apply_credentials()

    def _refresh_authentication(self) -> bool:
        """Re-authenticate using the one-time magic-link token if configured."""
        if not self.magic_link_token:
            return False
        data = self.verify_magic_link(token=self.magic_link_token)
        cookie_header = self.session.headers.get("Cookie", "")
        if not cookie_header and self.session.cookies:
            cookie_header = "; ".join(
                f"{c.name}={c.value}" for c in self.session.cookies
            )
        if cookie_header:
            self.set_session_cookie(cookie_header)
        # A one-time token can only be used once.
        self.magic_link_token = ""
        return bool(data)

    def _request(
        self,
        method: str,
        path: str,
        *,
        json_body: Mapping[str, Any] | None = None,
        params: Mapping[str, Any] | None = None,
        admin: bool = False,
        allow_refresh: bool = True,
    ) -> dict[str, Any]:
        """Send a JSON request and translate the API's error envelope."""
        if not path.startswith("/"):
            path = "/" + path
        url = self.api_base + path
        headers: dict[str, str] = {}
        if admin and self.admin_cookie:
            headers["Cookie"] = self.admin_cookie

        # Proactive re-auth shortly before an explicitly known cookie expiry.
        if (
            allow_refresh
            and self.session_expires_at is not None
            and self.session_expires_at - time.time() < 60
        ):
            self._refresh_authentication()

        for attempt in range(2):
            response = self.session.request(
                method,
                url,
                json=dict(json_body) if json_body is not None else None,
                params=dict(params) if params is not None else None,
                headers=headers or None,
                timeout=self.timeout,
            )

            retry_after = self._retry_after(response)
            if response.status_code == 429 and retry_after > 0 and retry_after <= self.max_retry_wait:
                time.sleep(retry_after)
                continue

            if response.status_code in (401, 403) and allow_refresh and attempt == 0:
                if self._refresh_authentication():
                    continue

            data = self._decode(response)
            if response.ok and not (isinstance(data, dict) and "error" in data):
                return data if isinstance(data, dict) else {"data": data}

            error = data.get("error", {}) if isinstance(data, dict) else {}
            code = str(error.get("code", "UNKNOWN"))
            message = str(error.get("message", response.reason))
            exc_type = _ERROR_TYPES.get(code, DugunceAPIError)
            kwargs: dict[str, Any] = {
                "status_code": response.status_code,
                "code": code,
                "payload": data,
            }
            if exc_type is RateLimitError:
                kwargs["retry_after"] = retry_after
            raise exc_type(message, **kwargs)

        raise RateLimitError("Rate limit persisted after retry", retry_after=retry_after)

    @staticmethod
    def _retry_after(response: requests.Response) -> float:
        raw = response.headers.get("Retry-After", "")
        try:
            return max(0.0, float(raw))
        except ValueError:
            return 0.0

    @staticmethod
    def _decode(response: requests.Response) -> Any:
        if not response.content:
            return {"ok": True}
        try:
            return response.json()
        except ValueError:
            return {"raw": response.text}

    # -- Endpoint methods --------------------------------------------------- #
    def health(self) -> HealthStatus:
        """``GET /health`` — unauthenticated service health check."""
        return HealthStatus.from_dict(self._request("GET", "/health", allow_refresh=False))

    def get_invitation(self, key: str) -> Invitation:
        """``GET /api/v1/invitations/{key}`` — public guest invitation view."""
        from urllib.parse import quote

        data = self._request("GET", f"/api/v1/invitations/{quote(key, safe='')}")
        return Invitation(key=key, data=data)

    def submit_rsvp(
        self,
        key: str,
        rsvp: RsvpValue,
        *,
        guest_count: int | None = None,
        extra: Mapping[str, Any] | None = None,
    ) -> dict[str, Any]:
        """``POST /api/v1/invitations/{key}/rsvp`` — submit a guest RSVP."""
        from urllib.parse import quote

        body: dict[str, Any] = {"rsvp": rsvp}
        if guest_count is not None:
            body["guest_count"] = guest_count
        if extra:
            body.update(extra)
        return self._request(
            "POST", f"/api/v1/invitations/{quote(key, safe='')}/rsvp", json_body=body
        )

    def request_magic_link(self, email: str) -> dict[str, Any]:
        """``POST /api/v1/auth/magic-link`` — send a one-time login link."""
        return self._request(
            "POST", "/api/v1/auth/magic-link", json_body={"email": email}, allow_refresh=False
        )

    def verify_magic_link(
        self, *, token: str | None = None, code: str | None = None
    ) -> dict[str, Any]:
        """``POST /api/v1/auth/verify`` — exchange a one-time token/code for a session."""
        body: dict[str, str] = {}
        if token:
            body["token"] = token
        if code:
            body["code"] = code
        return self._request("POST", "/api/v1/auth/verify", json_body=body, allow_refresh=False)

    def logout(self) -> dict[str, Any]:
        """``POST /api/v1/auth/logout`` — end the current session."""
        return self._request("POST", "/api/v1/auth/logout", json_body={}, allow_refresh=False)

    def get_current_user(self) -> dict[str, Any]:
        """``GET /api/v1/auth/me`` — current authenticated user (401 if anonymous)."""
        return self._request("GET", "/api/v1/auth/me")

    def create_helper_session(self, token: str) -> dict[str, Any]:
        """``POST /api/v1/helper/session`` — start a helper session from a link token."""
        return self._request(
            "POST", "/api/v1/helper/session", json_body={"token": token}, allow_refresh=False
        )

    def get_helper_tasks(self) -> dict[str, Any]:
        """``GET /api/v1/helper/tasks`` — tasks visible to the helper session."""
        return self._request("GET", "/api/v1/helper/tasks")

    def get_admin_overview(self) -> dict[str, Any]:
        """``GET /api/v1/admin/overview`` — admin dashboard summary."""
        return self._request("GET", "/api/v1/admin/overview", admin=True)

    def get_admin_users(self) -> dict[str, Any]:
        """``GET /api/v1/admin/users`` — admin user list."""
        return self._request("GET", "/api/v1/admin/users", admin=True)

    def get_admin_weddings(self) -> dict[str, Any]:
        """``GET /api/v1/admin/weddings`` — admin wedding list."""
        return self._request("GET", "/api/v1/admin/weddings", admin=True)

    def get_weddings(self) -> dict[str, Any]:
        """``GET /api/v1/weddings`` — authenticated couple's weddings."""
        return self._request("GET", "/api/v1/weddings")

    def get_invites(self) -> dict[str, Any]:
        """``GET /api/v1/invites`` — authenticated guest invitations."""
        return self._request("GET", "/api/v1/invites")

    def get_wedding_templates(self) -> dict[str, Any]:
        """``GET /api/v1/weddings/templates`` — template catalog for a signed-in wedding.

        Requires a user session; no unauthenticated JSON template endpoint is
        exposed on api.dugunce.com.tr. See ``get_invitation_templates()`` for the
        zero-auth public catalog.
        """
        return self._request("GET", "/api/v1/weddings/templates")

    def get_invitation_templates(self) -> list[InvitationTemplate]:
        """Return the public invitation templates advertised on dugunce.com.tr.

        ``api.dugunce.com.tr`` exposes no unauthenticated template JSON endpoint
        (``/api/v1/templates`` and ``/api/v1/invitation-templates`` return 404,
        while ``/api/v1/weddings/templates`` requires a session). This method
        parses the public ``#sablonlar`` catalog from the marketing site so it
        works with zero credentials.
        """
        response = self.session.get(f"{self.site_base}/", timeout=self.timeout)
        response.raise_for_status()
        pattern = re.compile(
            r'<div class="tcard">.*?'
            r'<div class="tmeta">\s*<span class="tname">([^<]+)</span>\s*'
            r'<span class="tfont">([^<]+)</span>',
            re.DOTALL,
        )
        return [
            InvitationTemplate(
                name=name.strip(),
                font=font.strip(),
                source_url=f"{self.site_base}/#sablonlar",
            )
            for name, font in pattern.findall(response.text)
        ]


# --------------------------------------------------------------------------- #
# Endpoint-level functions (thin wrappers around a default client)
# --------------------------------------------------------------------------- #
def health(client: DugunceClient | None = None) -> HealthStatus:
    """Check API health via ``GET /health``."""
    return (client or DugunceClient.from_env()).health()


def get_invitation(key: str, client: DugunceClient | None = None) -> Invitation:
    """Fetch a public invitation by its access key."""
    return (client or DugunceClient.from_env()).get_invitation(key)


def submit_rsvp(
    key: str,
    rsvp: RsvpValue,
    *,
    guest_count: int | None = None,
    client: DugunceClient | None = None,
) -> dict[str, Any]:
    """Submit an RSVP for an invitation."""
    return (client or DugunceClient.from_env()).submit_rsvp(key, rsvp, guest_count=guest_count)


def request_magic_link(email: str, client: DugunceClient | None = None) -> dict[str, Any]:
    """Request a one-time e-mail login link."""
    return (client or DugunceClient.from_env()).request_magic_link(email)


def verify_magic_link(
    *, token: str | None = None, code: str | None = None, client: DugunceClient | None = None
) -> dict[str, Any]:
    """Verify a one-time login token or code."""
    return (client or DugunceClient.from_env()).verify_magic_link(token=token, code=code)


def logout(client: DugunceClient | None = None) -> dict[str, Any]:
    """Log out the current session."""
    return (client or DugunceClient.from_env()).logout()


def get_current_user(client: DugunceClient | None = None) -> dict[str, Any]:
    """Fetch the authenticated user profile."""
    return (client or DugunceClient.from_env()).get_current_user()


def create_helper_session(token: str, client: DugunceClient | None = None) -> dict[str, Any]:
    """Exchange a helper link token for a helper session."""
    return (client or DugunceClient.from_env()).create_helper_session(token)


def get_helper_tasks(client: DugunceClient | None = None) -> dict[str, Any]:
    """List tasks assigned to the helper session."""
    return (client or DugunceClient.from_env()).get_helper_tasks()


def get_admin_overview(client: DugunceClient | None = None) -> dict[str, Any]:
    """Fetch admin dashboard overview."""
    return (client or DugunceClient.from_env()).get_admin_overview()


def get_admin_users(client: DugunceClient | None = None) -> dict[str, Any]:
    """Fetch admin user list."""
    return (client or DugunceClient.from_env()).get_admin_users()


def get_admin_weddings(client: DugunceClient | None = None) -> dict[str, Any]:
    """Fetch admin wedding list."""
    return (client or DugunceClient.from_env()).get_admin_weddings()


def get_weddings(client: DugunceClient | None = None) -> dict[str, Any]:
    """Fetch weddings owned by the signed-in couple."""
    return (client or DugunceClient.from_env()).get_weddings()


def get_invites(client: DugunceClient | None = None) -> dict[str, Any]:
    """Fetch invitations belonging to the signed-in couple."""
    return (client or DugunceClient.from_env()).get_invites()


def get_wedding_templates(client: DugunceClient | None = None) -> dict[str, Any]:
    """Fetch the authenticated wedding template catalog."""
    return (client or DugunceClient.from_env()).get_wedding_templates()


def get_invitation_templates(client: DugunceClient | None = None) -> list[InvitationTemplate]:
    """Fetch the public invitation template catalog (zero auth)."""
    return (client or DugunceClient.from_env()).get_invitation_templates()


# --------------------------------------------------------------------------- #
# Example usage
# --------------------------------------------------------------------------- #
def main() -> None:
    """Demonstrate zero-setup calls to the public endpoints."""
    import sys

    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")

    client = DugunceClient.from_env()

    try:
        status = health(client)
        print(f"Health: {status.status} ({status.app})")
    except DugunceAPIError as exc:
        print(f"Health failed: {exc.code} - {exc}")
        return

    templates = get_invitation_templates(client)
    print(f"Public invitation templates ({len(templates)}):")
    for tpl in templates:
        print(f"  - {tpl.name} - {tpl.font}")

    cfg = load_env()
    invitation_key = cfg.get("DUGUNCE_INVITATION_KEY", "").strip()
    if invitation_key:
        try:
            inv = get_invitation(invitation_key, client)
            print(f"Invitation {inv.key}: {inv.data}")
        except DugunceAPIError as exc:
            print(f"Invitation lookup failed: {exc.code} — {exc}")

    if client.session_cookie or client.auth_token:
        try:
            print(f"Current user: {get_current_user(client)}")
        except DugunceAPIError as exc:
            print(f"Session check failed: {exc.code} — {exc}")
    else:
        print("No session configured in .env; signed-in endpoints skipped.")


if __name__ == "__main__":
    main()
