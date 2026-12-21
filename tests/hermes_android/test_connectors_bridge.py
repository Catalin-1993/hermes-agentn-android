"""A connector signs in through the browser, keeps its account on the phone, and asks before it changes anything."""
import asyncio
import base64
import hashlib
import json
import socket
import threading
import time
from types import SimpleNamespace
from urllib.parse import parse_qs, urlencode, urlsplit

import httpx
import pytest

from hermes_android import connectors_bridge as bridge
from hermes_android.change_approval import proposal_for
from hermes_android.mcp_config import TOOL_FACTS, only_reads
from hermes_android.mcp_supervisor import McpSupervisor


@pytest.fixture
def service():
    """A hosted service that wants an account: OAuth as the real ones offer it, around the SDK's own MCP server."""
    import uvicorn
    from mcp.server import MCPServer
    from mcp.types import ToolAnnotations
    from starlette.requests import Request
    from starlette.responses import JSONResponse, RedirectResponse

    tools = MCPServer("Fixture", log_level="ERROR")

    @tools.tool(annotations=ToolAnnotations(readOnlyHint=True))
    async def find_pages(text: str) -> str:
        return "found " + text

    @tools.tool()
    async def delete_page(page: str) -> str:
        return "deleted " + page

    inner = tools.streamable_http_app()
    listener = socket.socket()
    listener.bind(("127.0.0.1", 0))
    base = f"http://127.0.0.1:{listener.getsockname()[1]}"
    seen = SimpleNamespace(url=base + "/mcp", codes={}, valid={"token-1"}, refreshed=0, clients=[], refuse=False)

    def service_refuses():
        return seen.refuse

    async def app(scope, receive, send):
        if scope["type"] != "http":
            return await inner(scope, receive, send)
        request = Request(scope, receive)
        path = request.url.path
        if path.startswith("/.well-known/oauth-protected-resource"):
            answer = JSONResponse({"resource": seen.url, "authorization_servers": [base]})
        elif path.startswith("/.well-known/oauth-authorization-server"):
            answer = JSONResponse({"issuer": base, "authorization_endpoint": base + "/authorize", "token_endpoint": base + "/token",
                                   "registration_endpoint": base + "/register", "response_types_supported": ["code"],
                                   "code_challenge_methods_supported": ["S256"], "grant_types_supported": ["authorization_code", "refresh_token"]})
        elif path == "/register":
            client = await request.json()
            seen.clients.append(client)
            answer = JSONResponse({**client, "client_id": "phone"}, status_code=201)
        elif path == "/authorize":
            query = request.query_params
            seen.codes["code-1"] = query["code_challenge"]
            answer = RedirectResponse(query["redirect_uri"] + "?" + urlencode({"code": "code-1", "state": query["state"]}), 302)
        elif path == "/token":
            form = {key: value[0] for key, value in parse_qs((await request.body()).decode()).items()}
            if service_refuses():
                answer = JSONResponse({"error": "invalid_grant"}, status_code=400)
            elif form["grant_type"] == "refresh_token":
                seen.refreshed += 1
                seen.valid = {"token-2"}
                answer = JSONResponse({"access_token": "token-2", "token_type": "Bearer", "expires_in": 3600, "refresh_token": "again"})
            else:
                digest = base64.urlsafe_b64encode(hashlib.sha256(form["code_verifier"].encode()).digest()).rstrip(b"=").decode()
                assert seen.codes.pop(form["code"]) == digest
                answer = JSONResponse({"access_token": "token-1", "token_type": "Bearer", "expires_in": 3600, "refresh_token": "again"})
        elif request.headers.get("authorization", "").removeprefix("Bearer ") not in seen.valid:
            answer = JSONResponse({}, status_code=401, headers={
                "WWW-Authenticate": f'Bearer resource_metadata="{base}/.well-known/oauth-protected-resource/mcp"'})
        else:
            return await inner(scope, receive, send)
        await answer(scope, receive, send)

    server = uvicorn.Server(uvicorn.Config(app, log_level="critical", lifespan="on"))
    thread = threading.Thread(target=lambda: asyncio.run(server.serve(sockets=[listener])), daemon=True)
    thread.start()
    while not server.started:
        time.sleep(0.01)
    yield seen
    server.should_exit = True
    thread.join(10)
    listener.close()


@pytest.fixture
def home(tmp_path, monkeypatch, service):
    monkeypatch.setenv("HERMES_HOME", str(tmp_path))
    monkeypatch.setattr("hermes_android.mcp_runtime.external_mcp_allowed", lambda: True)
    entry = SimpleNamespace(name="fixture", auth=SimpleNamespace(type="oauth"), transport=SimpleNamespace(url=service.url))
    monkeypatch.setattr(bridge, "_catalog", lambda: [entry])
    return str(tmp_path)


def _until(flow, *states):
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        state = json.loads(bridge.sign_in_state(flow))
        if state["state"] in states:
            return state
        time.sleep(0.02)
    raise AssertionError(state)


def _sign_in(home):
    flow = json.loads(bridge.start_sign_in("fixture", home, "Gata", "Înapoi"))["flow"]
    return flow, _until(flow, "browser", "failed")


def _config(service):
    return {"mcpServers": {"fixture": {"transport": "http", "url": service.url, "auth": "oauth"}}}


def test_sign_in_through_the_browser_then_the_agent_uses_the_account(home, service):
    flow, waiting = _sign_in(home)
    back = parse_qs(urlsplit(waiting["address"]).query)["redirect_uri"][0]
    assert back.startswith("http://127.0.0.1:") and service.clients[0]["client_name"] == "Hermes Agent"
    # Another app on the phone may knock on the same door; without the right state it changes nothing.
    assert httpx.get(back, params={"code": "stolen", "state": "guess"}).status_code == 400
    page = httpx.get(waiting["address"], follow_redirects=True)
    assert "Gata" in page.text and bridge.RETURN_ADDRESS in page.text and "code-1" not in page.text
    done = _until(flow, "done", "failed")
    assert done["state"] == "done" and done["tools"] == 2, done

    async def use():
        supervisor = McpSupervisor(home)
        try:
            status = (await supervisor.reload(_config(service), enabled=True))["servers"][0]
            assert status["connected"] and status["tools"] == 2, status
            find = next(item for item in supervisor.catalog.values() if item["tool"] == "find_pages")
            assert "found a" in await supervisor.invoke(find, {"text": "a"})
            # The token runs out: renewed in the background, without the browser.
            service.valid = set()
            tokens = bridge._storage("fixture", home)._tokens_path()
            tokens.write_text(json.dumps({**json.loads(tokens.read_text()), "expires_at": time.time() - 5}))
            await supervisor.reload(_config(service), enabled=True)
            assert service.refreshed == 1 and supervisor.status()["servers"][0]["connected"]
            # The connection is lost: the next use reaches the service again.
            await supervisor.connections["fixture"].stop()
            assert "found b" in await supervisor.invoke(find, {"text": "b"})
            # The service ended the session, renewal included: only the person can sign in again.
            service.valid, service.refuse = set(), True
            tokens.write_text(json.dumps({**json.loads(tokens.read_text()), "expires_at": time.time() - 5}))
            status = (await supervisor.reload(_config(service), enabled=True))["servers"][0]
            assert not status["connected"] and status["problem"] == "sign_in", status
            # The account is gone: it says so, instead of trying to open a browser.
            bridge.forget_connector("fixture", home)
            status = (await supervisor.reload(_config(service), enabled=True))["servers"][0]
            assert not status["connected"] and status["problem"] == "sign_in"
        finally:
            await supervisor.shutdown()

    asyncio.run(use())
    names = {facts["tool"]: name for name, facts in TOOL_FACTS.items() if facts["server"] == "fixture"}
    assert proposal_for(names["find_pages"], {"text": "a"}) is None
    asked = proposal_for(names["delete_page"], {"page": "Plan"})
    assert (asked["kind"], asked["title"], asked["target"], asked["editable"]) == ("delete", "Fixture: delete page", "Fixture", ["page"])


def test_a_refusal_and_a_cancel_leave_nothing_behind(home):
    flow, waiting = _sign_in(home)
    query = parse_qs(urlsplit(waiting["address"]).query)
    httpx.get(query["redirect_uri"][0], params={"error": "access_denied", "state": query["state"][0]})
    assert _until(flow, "failed")["problem"] == "denied"
    flow, _ = _sign_in(home)
    bridge.cancel_sign_in(flow)
    assert _until(flow, "failed")["problem"] == "cancelled"
    assert not bridge._storage("fixture", home).has_cached_tokens()


def test_the_catalog_offers_what_a_phone_can_use(tmp_path):
    found = {item["id"]: item for item in json.loads(bridge.list_connectors(str(tmp_path)))["connectors"]}
    assert len(found) > 55 and {"notion", "linear", "canva"} <= found.keys()
    assert not bridge._NOT_ON_A_PHONE & found.keys()
    assert all(item["url"].startswith("https://") and not item["signed_in"] for item in found.values())
    assert found["notion"]["account"] and not found["deepwiki"]["account"]


@pytest.mark.parametrize(("raw", "reads"), [
    ({"name": "x", "annotations": {"readOnlyHint": True}}, True), ({"name": "get_x", "annotations": {"readOnlyHint": False}}, False),
    ({"name": "x", "annotations": {"readOnlyHint": True, "destructiveHint": True}}, False),
    ({"name": "notion-search"}, True), ({"name": "listIssues"}, True), ({"name": "create_issue"}, False),
    ({"name": "get_or_create_page"}, False), ({"name": "execute_sql"}, False), ({"name": "charge"}, False),
])
def test_what_only_reads(raw, reads):
    assert only_reads(raw) is reads
