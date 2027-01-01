#!/usr/bin/env python3
"""Small JSON-RPC proxy for Foundry fork tests in CI.

Why: free public RPCs rate-limit (HTTP 429), refuse archive state (HTTP 403), or are
load-balanced across nodes that disagree on the newest block ("block not found: hash ...").
This proxy sits in front of a list of upstreams per chain and:
  - caches successful read responses by (chain, method, params), so repeated fork
    storage reads across tests are instant and do not hit upstreams again;
  - fails over to the next upstream on HTTP errors, timeouts and provider errors
    (rate limit, archive/token, block not found, "over capacity", etc.);
  - forwards writes (eth_sendRawTransaction etc.) and batches without caching.

Usage: rpc_proxy.py PORT
Chains are selected by URL path: /eth, /base, /arb.
"""
import json
import os
import sys
import threading
import time
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DEBUG = bool(os.environ.get("RPC_PROXY_DEBUG"))

UPSTREAMS = {
    "eth": [
        "https://rpc.flashbots.net",
        "https://ethereum-rpc.publicnode.com",
        "https://eth.drpc.org",
        "https://eth.merkle.io",
    ],
    "base": [
        "https://base-mainnet.public.blastapi.io",
        "https://base.rpc.thirdweb.com",
        "https://mainnet.base.org",
        "https://base-rpc.publicnode.com",
        "https://base.drpc.org",
    ],
    "arb": [
        "https://arb1.arbitrum.io/rpc",
        "https://arbitrum.meowrpc.com",
        "https://arb-mainnet.public.blastapi.io",
        "https://arbitrum-one-rpc.publicnode.com",
        "https://arbitrum.drpc.org",
    ],
}

CACHEABLE = {
    "eth_getStorageAt", "eth_getBalance", "eth_getTransactionCount", "eth_getCode",
    "eth_call", "eth_getBlockByNumber", "eth_getBlockByHash", "eth_chainId",
    "eth_getLogs", "eth_getTransactionReceipt", "eth_getTransactionByHash",
    "eth_gasPrice", "eth_feeHistory", "eth_estimateGas", "eth_blockNumber",
}

PROVIDER_ERROR_MARKERS = (
    "rate limit", "too many requests", "429", "403", "archive", "personal token",
    "block not found", "not found", "timeout", "timed out", "capacity", "overload",
    "limit exceeded", "request limit", "temporarily", "unavailable", "internal error",
    "bad gateway", "cloudflare", "econnreset", "connection",
)

TIMEOUT = 12
MAX_CACHE = 200000

# Minimum seconds between requests to each host (keeps free tiers inside their rate limits).
HOST_INTERVAL = {
    "arb1.arbitrum.io": 0.12,
    "arbitrum.meowrpc.com": 0.3,
    "arb-mainnet.public.blastapi.io": 0.2,
    "base-mainnet.public.blastapi.io": 0.08,
    "base.rpc.thirdweb.com": 0.08,
    "mainnet.base.org": 0.08,
    "rpc.flashbots.net": 0.06,
    "eth.drpc.org": 0.12,
    "eth.merkle.io": 0.3,
}
DEFAULT_INTERVAL = 0.05

cache = {}
cache_lock = threading.Lock()
rr_index = {c: 0 for c in UPSTREAMS}
rr_lock = threading.Lock()
host_locks = {}
host_last = {}
host_locks_lock = threading.Lock()


def _throttle(url):
    host = url.split("/")[2]
    interval = HOST_INTERVAL.get(host, DEFAULT_INTERVAL)
    with host_locks_lock:
        lock = host_locks.setdefault(host, threading.Lock())
    with lock:
        now = time.monotonic()
        wait = host_last.get(host, 0.0) + interval - now
        if wait > 0:
            time.sleep(wait)
        host_last[host] = time.monotonic()


def is_provider_error(msg):
    low = (msg or "").lower()
    return any(m in low for m in PROVIDER_ERROR_MARKERS)


def call_upstream(url, payload, timeout=TIMEOUT):
    _throttle(url)
    data = json.dumps(payload).encode()
    req = urllib.request.Request(
        url, data=data,
        headers={"Content-Type": "application/json", "Accept": "application/json",
                 "User-Agent": "flash-ci-rpc-proxy/1.5"},
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        body = resp.read()
    return json.loads(body.decode("utf-8", "replace"))


def ordered_upstreams(chain):
    """Start at the sticky (healthy) upstream for this chain, then the rest as fallbacks.
    The sticky index moves forward only when the current upstream fails."""
    ups = UPSTREAMS[chain]
    with rr_lock:
        start = rr_index[chain] % len(ups)
    return ups[start:] + ups[:start]


def advance_upstream(chain, failed_url):
    ups = UPSTREAMS[chain]
    with rr_lock:
        rr_index[chain] = (ups.index(failed_url) + 1) % len(ups)


def cache_key(chain, method, params):
    return chain + "|" + method + "|" + json.dumps(params, sort_keys=True, separators=(",", ":"))


def handle_single(chain, req):
    method = req.get("method", "")
    params = req.get("params", [])
    key = None
    if method in CACHEABLE and not req.get("id") is None:
        key = cache_key(chain, method, params)
        with cache_lock:
            hit = cache.get(key)
        if hit is not None:
            out = dict(req)
            out["result"] = hit
            return out
    last_err = None
    # Up to two passes over the upstream list; a short pause on rate-limit/transient errors
    # gives the same upstream a second chance before the request fails.
    for _pass in range(2):
        for url in ordered_upstreams(chain):
            for _try in range(3):
                try:
                    resp = call_upstream(url, req)
                except Exception as e:  # HTTPError, URLError, timeout, bad JSON
                    last_err = "transport: %s" % e
                    if DEBUG:
                        print("UPSTREAM FAIL %s %s: %s" % (url, method, last_err[:200]), file=sys.stderr, flush=True)
                    time.sleep(0.4)
                    continue
                if not isinstance(resp, dict):
                    last_err = "bad response type"
                    if DEBUG:
                        print("UPSTREAM BADTYPE %s %s" % (url, method), file=sys.stderr, flush=True)
                    advance_upstream(chain, url)
                    break
                if "error" in resp:
                    emsg = str(resp.get("error", ""))
                    last_err = emsg
                    providerish = is_provider_error(emsg) or resp["error"].get("code") in (-32001, -32005, 429, -32029, -32603, -32000)
                    if DEBUG and providerish:
                        print("UPSTREAM ERROR %s %s: %s" % (url, method, emsg[:200]), file=sys.stderr, flush=True)
                    if providerish:
                        time.sleep(0.3)
                        continue
                    return resp
                if "result" in resp:
                    if key is not None:
                        with cache_lock:
                            if len(cache) >= MAX_CACHE:
                                cache.clear()
                            cache[key] = resp["result"]
                    return resp
                return resp
            advance_upstream(chain, url)
        time.sleep(0.4)
        if "result" in resp:
            if key is not None:
                with cache_lock:
                    if len(cache) >= MAX_CACHE:
                        cache.clear()
                    cache[key] = resp["result"]
            return resp
        return resp
    # all upstreams failed: return a JSON-RPC error envelope with the last provider message
    if DEBUG:
        print("ALL FAIL %s %s: %s" % (chain, method, (last_err or "")[:300]), file=sys.stderr, flush=True)
    return {"jsonrpc": "2.0", "id": req.get("id"),
            "error": {"code": -32000, "message": "rpc_proxy: all upstreams failed: %s" % (last_err or "unknown")}}


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    def handle_one_request(self):
        try:
            super().handle_one_request()
        except (BrokenPipeError, ConnectionResetError):
            self.close_connection = True

    def _send(self, code, body):
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        chain = self.path.strip("/").split("/")[0].split("?")[0]
        if chain not in UPSTREAMS:
            self._send(404, b'{"error":"unknown chain"}')
            return
        try:
            n = int(self.headers.get("Content-Length", "0"))
            payload = json.loads(self.rfile.read(n).decode("utf-8"))
        except Exception as e:
            self._send(400, json.dumps({"error": str(e)}).encode())
            return
        try:
            if isinstance(payload, list):
                results = [handle_single(chain, r) for r in payload if isinstance(r, dict)]
                body = json.dumps(results).encode()
            else:
                body = json.dumps(handle_single(chain, payload)).encode()
            self._send(200, body)
        except Exception as e:
            self._send(200, json.dumps({"jsonrpc": "2.0", "id": None,
                                        "error": {"code": -32603, "message": str(e)}}).encode())


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8545
    srv = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    srv.daemon_threads = True
    print("rpc_proxy listening on 127.0.0.1:%d" % port, flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
