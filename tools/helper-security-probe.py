"""Security probes against the NetMode helper's loopback channel, via `adb forward`.

Reads the helper's token from the app's private prefs (allowed because this is a debuggable test build),
then exercises: unauthenticated access, replay of a captured MAC, malformed requests, invalid subscription
ids and masks, unknown ops, overlong lines, and token scoping (a MAC must not work on another connection).
"""
import hashlib
import hmac
import socket
import sys

HOST = "127.0.0.1"
PORT = int(sys.argv[1])
TOKEN = sys.argv[2].encode()


def mac(nonce: str) -> str:
    return hmac.new(TOKEN, nonce.encode(), hashlib.sha256).hexdigest()


def request(build_line=None, capture_only=False):
    """One connection: read the nonce, build the line with it, send it, read the reply."""
    with socket.create_connection((HOST, PORT), timeout=5) as sock:
        sock.settimeout(5)
        greeting = sock.makefile("rb").readline().decode().strip()
        if not greeting.startswith("NONCE "):
            return greeting, greeting, None
        nonce = greeting[6:]
        if capture_only:
            return greeting, nonce, None
        line = build_line(nonce)
        sock.sendall((line + "\n").encode())
        reply = sock.makefile("rb").readline().decode().strip()
        return greeting, nonce, reply


def authed(payload):
    return lambda nonce: f"CMD {mac(nonce)} {payload}"


def check(name, actual, expected):
    ok = expected in actual
    print(f"{'PASS' if ok else 'FAIL'}  {name}: {actual!r}")
    return ok


results = []

_, _, reply = request(lambda n: "CMD deadbeefdeadbeefdeadbeefdeadbeef READ 1")
results.append(check("unauthenticated request", reply, "unauthorized"))

_, _, reply = request(lambda n: "GET / HTTP/1.1")
results.append(check("non-command line", reply, "unauthorized"))

# Replay: capture a valid MAC from one connection and reuse it on a fresh one.
_, nonce, _ = request(capture_only=True)
captured = mac(nonce)
_, _, reply = request(lambda n: f"CMD {captured} INFO")
results.append(check("MAC replayed on a new connection", reply, "unauthorized"))

_, _, reply = request(authed("READ"))
results.append(check("READ without subId", reply, "usage"))

for bad in ["0", "-1", "999999", "abc"]:
    _, _, reply = request(authed(f"READ {bad}"))
    results.append(check(f"READ subId={bad}", reply, "ERR"))

for bad in ["0", "-5", "99999999999999999"]:
    _, _, reply = request(authed(f"WRITE 1 {bad}"))
    results.append(check(f"WRITE mask={bad}", reply, "ERR"))

_, _, reply = request(authed("SHELL rm -rf /"))
results.append(check("arbitrary shell attempt", reply, "unknown op"))

_, _, reply = request(lambda n: "CMD " + "a" * 600)
results.append(check("overlong line", reply, "bad request"))

_, _, reply = request(authed("READ 1"))
results.append(check("legitimate read still works", reply, "OK "))

_, _, reply = request(authed("INFO"))
results.append(check("helper healthy after probes", reply, "OK uid=2000"))

print()
print(f"{sum(results)}/{len(results)} checks passed")
sys.exit(0 if all(results) else 1)
