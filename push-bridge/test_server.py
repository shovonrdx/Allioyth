#!/usr/bin/env python3
"""End-to-end test for server.py using only the standard library.

Run:  python3 test_server.py
Spawns the server on a free localhost port with a temp database, exercises
auth, POST /push, GET /poll cursor semantics, and validation errors.
"""

import json
import os
import socket
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.error
import urllib.request

TOKEN = "test-token-" + "x" * 32
HERE = os.path.dirname(os.path.abspath(__file__))


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


class PushBridgeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.port = free_port()
        cls.tmp = tempfile.TemporaryDirectory()
        cls.env = dict(
            os.environ,
            PUSH_BRIDGE_TOKEN=TOKEN,
            HOST="127.0.0.1",
            PORT=str(cls.port),
            DB_PATH=os.path.join(cls.tmp.name, "test.db"),
        )
        cls.proc = subprocess.Popen(
            [sys.executable, os.path.join(HERE, "server.py")],
            env=cls.env,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        base = f"http://127.0.0.1:{cls.port}"
        for _ in range(50):
            try:
                with urllib.request.urlopen(base + "/health", timeout=1) as r:
                    if r.status == 200:
                        break
            except Exception:
                time.sleep(0.1)
        else:
            raise RuntimeError("server did not start")

    @classmethod
    def tearDownClass(cls):
        cls.proc.terminate()
        try:
            cls.proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            cls.proc.kill()
        cls.tmp.cleanup()

    def request(self, method, path, body=None, token=None):
        url = f"http://127.0.0.1:{self.port}{path}"
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(url, data=data, method=method)
        req.add_header("Content-Type", "application/json")
        if token:
            req.add_header("Authorization", f"Bearer {token}")
        try:
            with urllib.request.urlopen(req, timeout=5) as r:
                return r.status, json.loads(r.read().decode())
        except urllib.error.HTTPError as e:
            return e.code, json.loads(e.read().decode())

    def test_health_is_public(self):
        code, obj = self.request("GET", "/health")
        self.assertEqual(code, 200)
        self.assertTrue(obj["ok"])

    def test_poll_requires_auth(self):
        code, _ = self.request("GET", "/poll?since=0")
        self.assertEqual(code, 401)
        code, _ = self.request("GET", "/poll?since=0", token="wrong-token")
        self.assertEqual(code, 401)

    def test_push_then_poll_cursor(self):
        code, obj = self.request(
            "POST",
            "/push",
            {"title": "Sync done", "body": "3 items", "app": "MyApi", "priority": "high", "data": {"count": "3"}},
            token=TOKEN,
        )
        self.assertEqual(code, 201)
        push_id = obj["id"]
        self.assertGreater(push_id, 0)

        code, obj = self.request("GET", "/poll?since=0&limit=20", token=TOKEN)
        self.assertEqual(code, 200)
        self.assertEqual(obj["next"], push_id)
        self.assertEqual(len(obj["pushes"]), 1)
        p = obj["pushes"][0]
        self.assertEqual(p["title"], "Sync done")
        self.assertEqual(p["priority"], "high")
        self.assertEqual(p["data"]["count"], "3")

        # Cursor past this id: nothing new.
        code, obj = self.request("GET", f"/poll?since={push_id}", token=TOKEN)
        self.assertEqual(code, 200)
        self.assertEqual(obj["pushes"], [])
        self.assertEqual(obj["next"], push_id)

    def test_push_requires_title_or_body(self):
        code, obj = self.request("POST", "/push", {"app": "MyApi"}, token=TOKEN)
        self.assertEqual(code, 400)
        self.assertFalse(obj["ok"])

    def test_unknown_route_404(self):
        code, _ = self.request("GET", "/nope", token=TOKEN)
        self.assertEqual(code, 404)


if __name__ == "__main__":
    unittest.main(verbosity=2)
