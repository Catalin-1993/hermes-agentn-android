"""The Marketplace's connectors: Hermes' own MCP catalog, with sign-in through the phone's browser.

A connector is a service's hosted MCP server. Signing in is the MCP SDK's OAuth flow (discovery, client
registration, PKCE, state check, token exchange); this module only carries the address to the app, which
opens it in the browser, and receives the answer on a loopback address of the phone. Tokens stay in the
app's private ``mcp-tokens`` folder. Which connectors are on is the app's own MCP configuration (Kotlin).
"""
from __future__ import annotations

import asyncio
import html
import json
import logging
import secrets
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit

from hermes_android.python_path import prefer_hermes_package_root

prefer_hermes_package_root()

logger = logging.getLogger(__name__)

SIGN_IN_SECONDS = 300
RETURN_ADDRESS = "hermesagent://connectors/done"

# In the catalog, but a phone cannot use them: a local program, a server on the desktop itself, services
# that offer no way to register an app, and Figma, which admits only clients it has approved by name.
_NOT_ON_A_PHONE = frozenset({"n8n", "unreal-engine", "algolia", "asana", "figma"})

_LABELS = {
    "alltrails": "AllTrails", "aws-knowledge": "AWS Knowledge", "betterstack": "Better Stack", "circleci": "CircleCI",
    "clickup": "ClickUp", "deepwiki": "DeepWiki", "gitlab": "GitLab", "monday": "monday.com", "motherduck": "MotherDuck",
    "paypal": "PayPal", "wordpress-com": "WordPress.com",
}


def label_for(name: str) -> str:
    return _LABELS.get(name) or " ".join(word[:1].upper() + word[1:] for word in name.replace("_", " ").replace("-", " ").split())


def _catalog() -> list:
    from hermes_cli.mcp_catalog import list_catalog

    entries = []
    for entry in list_catalog():
        url = urlsplit(entry.transport.url or "")
        if entry.transport.type == "http" and url.scheme == "https" and entry.auth.type in {"oauth", "none"} \
                and entry.name not in _NOT_ON_A_PHONE:
            entries.append(entry)
    return entries


def _storage(name: str, hermes_home: str):
    from tools.mcp_oauth import HermesTokenStorage

    return HermesTokenStorage(name, hermes_home=hermes_home)


def list_connectors(hermes_home: str) -> str:
    try:
        items = []
        for entry in _catalog():
            account = entry.auth.type == "oauth"
            items.append({
                "id": entry.name, "label": label_for(entry.name), "description": entry.description.strip(),
                "url": entry.transport.url, "account": account, "source": entry.source,
                "signed_in": account and _storage(entry.name, hermes_home).has_cached_tokens(),
                "include": entry.tools.default_enabled or [], "exclude": entry.tools.default_excluded or [],
            })
        return json.dumps({"ok": True, "connectors": items}, ensure_ascii=False)
    except Exception as error:  # noqa: BLE001 - surfaced to the Android UI
        return json.dumps({"ok": False, "error": type(error).__name__})


def forget_connector(name: str, hermes_home: str) -> str:
    """Delete the account's tokens from the phone."""
    _storage(name, hermes_home).remove()
    return json.dumps({"ok": True})


# ---------------------------------------------------------------------------- signing in


# Why an account did not work, by connector: the SDK reports a failed request without its cause.
_account_problems: dict[str, str] = {}


def account_problem(name: str) -> str:
    return _account_problems.get(name, "")


def account_auth(name: str, url: str, hermes_home):
    """The SDK's OAuth client over this phone's tokens. Outside a sign-in it only uses and renews them."""
    import httpx2

    from tools.mcp_dashboard_oauth import get_dashboard_oauth_flow
    from tools.mcp_oauth import OAuthNonInteractiveError

    _account_problems.pop(name, None)
    if get_dashboard_oauth_flow() is None and not _storage(name, str(hermes_home)).has_cached_tokens():
        _account_problems[name] = "sign_in"
        raise OAuthNonInteractiveError("This connector needs its account")
    provider = _provider(name, url, hermes_home)

    class AccountAuth(httpx2.Auth):
        requires_response_body = True

        async def async_auth_flow(self, request):
            steps = provider.async_auth_flow(request)
            try:
                outgoing = await steps.__anext__()
                while True:
                    answer = yield outgoing
                    outgoing = await steps.asend(answer)
            except StopAsyncIteration:
                return
            except httpx2.HTTPError:
                raise
            except Exception as error:
                # Only a request error lets the SDK close its connection in order.
                _account_problems[name] = problem_of(error)
                raise httpx2.RequestError("The connector's account was not accepted") from error
            finally:
                await steps.aclose()

    return AccountAuth()


def _provider(name: str, url: str, hermes_home):
    from tools.mcp_oauth_manager import HermesMCPOAuthProvider
    from tools.mcp_oauth_provider import build_provider_kwargs

    storage = _storage(name, str(hermes_home))
    # 'oauth.cimd' off: a published client document cannot list this phone's one-time return address.
    provider = HermesMCPOAuthProvider(server_name=name, server_url=url,
                                      **build_provider_kwargs({"cimd": False}, storage, ssh_proxy_hint=False))
    provider._hermes_home = str(hermes_home)
    return provider


def problem_of(error: BaseException | None) -> str:
    """A category the app can explain. Server errors may hold addresses or secrets, so their text stays here."""
    from tools.mcp_oauth import OAuthNonInteractiveError

    seen, waiting = set(), [error]
    names, texts = [], []
    while waiting:
        item = waiting.pop()
        if item is None or id(item) in seen:
            continue
        seen.add(id(item))
        if isinstance(item, OAuthNonInteractiveError):
            return "sign_in"
        names.append(type(item).__name__)
        texts.append(str(item).lower())
        waiting.extend(getattr(item, "exceptions", ()))
        waiting.extend((item.__cause__, item.__context__))
    text = " ".join(texts)
    if "access_denied" in text:
        return "denied"
    if any("Registration" in item for item in names) or ("regist" in text and "403" in text):
        return "not_admitted"
    if any(item.startswith(("Connect", "NetworkError", "gaierror", "ReadError", "ProxyError")) for item in names):
        return "network"
    if any("Timeout" in item for item in names):
        return "timeout"
    return "failed"


class _SignIn:
    def __init__(self, name: str, url: str, hermes_home: str, back_label: str, done_label: str):
        from tools.mcp_dashboard_oauth import DashboardOAuthFlow

        self.name, self.url, self.hermes_home = name, url, hermes_home
        self.back_label, self.done_label = back_label, done_label
        self.problem, self.tools = "", 0
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), self._handler())
        self.server.daemon_threads = True
        self.flow = DashboardOAuthFlow(
            flow_id=secrets.token_urlsafe(12), server_name=name, profile=None, hermes_home=hermes_home,
            redirect_uri=f"http://127.0.0.1:{self.server.server_address[1]}/callback")
        threading.Thread(target=self.server.serve_forever, name="connector-callback", daemon=True).start()
        threading.Thread(target=self._work, name="connector-sign-in", daemon=True).start()

    def _handler(self):
        sign_in = self

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):  # noqa: N802
                parts = urlsplit(self.path)
                answer = {key: values[0] for key, values in parse_qs(parts.query).items()}
                if parts.path != "/callback" or not ({"code", "error"} & answer.keys()):
                    self.send_error(404)
                    return
                try:
                    sign_in.flow.deliver_callback(code=answer.get("code"), state=answer.get("state"), error=answer.get("error"))
                except ValueError:
                    # Another app's guess, or the page loaded twice: the real answer is unaffected.
                    self.send_error(400)
                    return
                page = _PAGE.format(title=html.escape(sign_in.done_label), back=html.escape(sign_in.back_label), address=RETURN_ADDRESS)
                body = page.encode()
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Cache-Control", "no-store")
                self.send_header("Referrer-Policy", "no-referrer")
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, *args):  # the address holds the one-time code
                pass

        return Handler

    def _work(self):
        try:
            asyncio.run(asyncio.wait_for(self._connect(), SIGN_IN_SECONDS + 60))
            self.flow.mark_approved()
        except BaseException as error:  # noqa: BLE001 - reported as a category
            self.problem = self.problem or account_problem(self.name) or problem_of(error)
            logger.info("Connector sign-in ended: %s (%s)", self.name, self.problem)
            self.flow.mark_error(self.problem)
            _storage(self.name, self.hermes_home).remove()
        finally:
            self.server.shutdown()
            self.server.server_close()

    async def _connect(self):
        from mcp import Client

        from hermes_android.mcp_config import parse_servers
        from hermes_android.mcp_supervisor import sdk_transport
        from tools.mcp_dashboard_oauth import dashboard_oauth_flow

        # A registration belongs to its return address, and this one is new.
        _storage(self.name, self.hermes_home).remove()
        config = parse_servers({"mcpServers": {self.name: {"transport": "http", "url": self.url, "auth": "oauth"}}})[self.name]
        with dashboard_oauth_flow(self.flow):
            # The first request waits while the person signs in.
            async with Client(sdk_transport(config, self.hermes_home), mode="auto", cache=None,
                              read_timeout_seconds=SIGN_IN_SECONDS + 30, input_required_max_rounds=0) as client:
                self.tools = len((await client.list_tools()).tools)
        if not _storage(self.name, self.hermes_home).has_cached_tokens():
            raise RuntimeError("the service asked for no account")

    def cancel(self):
        self.problem = self.problem or "cancelled"
        self.flow.mark_error("cancelled")

    def state(self) -> dict:
        shot = self.flow.snapshot()
        status = {"approved": "done", "error": "failed", "authorization_required": "browser"}.get(shot["status"], "starting")
        if status == "browser" and self.flow._callback_ready.is_set():
            status = "finishing"
        return {"ok": True, "flow": self.flow.flow_id, "id": self.name, "state": status,
                "address": shot["authorization_url"] or "" if status == "browser" else "", "problem": self.problem, "tools": self.tools}


_PAGE = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Hermes</title>
<style>body{{margin:0;min-height:100vh;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:28px;
font:600 22px system-ui,sans-serif;background:#fff;color:#111;text-align:center;padding:24px;box-sizing:border-box}}
a{{font-size:17px;color:#fff;background:#111;text-decoration:none;padding:16px 28px;border-radius:99px}}
@media(prefers-color-scheme:dark){{body{{background:#0c0c0e;color:#f4f4f6}}a{{background:#f4f4f6;color:#111}}}}</style></head>
<body><div>{title}</div><a href="{address}">{back}</a><script>location.replace("{address}")</script></body></html>"""

_current: _SignIn | None = None
_guard = threading.Lock()


def start_sign_in(name: str, hermes_home: str, done_label: str = "Connected", back_label: str = "Back to the app") -> str:
    """Begin; the app then asks :func:`sign_in_state` for the address to open and for the end."""
    global _current
    try:
        from hermes_android.mcp_runtime import external_mcp_allowed

        entry = next((item for item in _catalog() if item.name == name and item.auth.type == "oauth"), None)
        if entry is None or not external_mcp_allowed():
            return json.dumps({"ok": False, "problem": "failed"})
        with _guard:
            if _current is not None:
                _current.cancel()
            _current = _SignIn(name, entry.transport.url, str(hermes_home), back_label, done_label)
            return json.dumps(_current.state())
    except Exception as error:  # noqa: BLE001
        return json.dumps({"ok": False, "problem": problem_of(error)})


def sign_in_state(flow: str) -> str:
    current = _current
    if current is None or current.flow.flow_id != flow:
        return json.dumps({"ok": False, "problem": "cancelled"})
    return json.dumps(current.state())


def cancel_sign_in(flow: str) -> str:
    current = _current
    if current is not None and current.flow.flow_id == flow:
        current.cancel()
    return json.dumps({"ok": True})
