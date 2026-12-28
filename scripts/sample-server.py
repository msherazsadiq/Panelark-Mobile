"""Serves the signed sample project, so the example app can run without a Panelark server.

Usage: python3 scripts/sample-server.py
Then put the project "plant-shop" and the public key from sdk/samples/signed.json in PanelarkConfig.kt.
"""
import json
import pathlib
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

samples = pathlib.Path(__file__).resolve().parent.parent / "sdk" / "samples"
envelope = json.dumps(json.loads((samples / "signed.json").read_text())["envelope"]).encode()


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        picture = re.fullmatch(r"/v1/assets/([a-z]+)", self.path)
        if self.path == "/v1/projects/plant-shop/release":
            self.answer(200, "application/json", envelope)
        elif picture and (samples / "assets" / f"{picture[1]}.png").exists():
            self.answer(200, "image/png", (samples / "assets" / f"{picture[1]}.png").read_bytes())
        else:
            self.answer(404, "application/json", b"{}")

    def answer(self, status, kind, body):
        self.send_response(status)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("ETag", '"3"')
        self.end_headers()
        self.wfile.write(body)


ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
