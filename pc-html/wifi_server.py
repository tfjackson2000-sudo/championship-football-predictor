#!/usr/bin/env python3
"""
Zero-dependency Local Wi-Fi HTTP server for the pure HTML Championship Predictor.
Serves pc-html/ on 0.0.0.0 so any phone, tablet, or laptop on the same Wi-Fi can access it,
and includes a lightweight /api/proxy-rss endpoint for live BBC Sport & Sky Sports news.
"""
import functools
import http.server
import json
import os
import socket
import sys
import urllib.request
import webbrowser
import xml.etree.ElementTree as ET

RSS_FEEDS = [
    ("BBC Sport RSS", "https://feeds.bbci.co.uk/sport/football/championship/rss.xml"),
    ("Sky Sports RSS", "https://www.skysports.com/rss/12040"),
]


def get_wifi_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        try:
            return socket.gethostbyname(socket.gethostname())
        except Exception:
            return "127.0.0.1"


def fetch_rss_items():
    items = []
    for source, url in RSS_FEEDS:
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "ChampionshipPredictor/1.0"})
            with urllib.request.urlopen(req, timeout=8) as resp:
                xml_bytes = resp.read()
            root = ET.fromstring(xml_bytes)
            for el in root.findall(".//item")[:25]:
                title = (el.findtext("title") or "").strip()
                desc = (el.findtext("description") or "").strip()
                if title:
                    items.append({"source": source, "title": title, "desc": desc})
        except Exception:
            continue
    return items


class PredictorHandler(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path == "/api/proxy-rss":
            payload = json.dumps(fetch_rss_items()).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)
            return
        super().do_GET()

    def log_message(self, format, *args):
        sys.stdout.write(f"[Wi-Fi] {self.address_string()} - {format % args}\n")


def main():
    port = 8080
    no_browser = "--no-browser" in sys.argv
    for arg in sys.argv[1:]:
        if arg.startswith("--port="):
            port = int(arg.split("=", 1)[1])

    web_dir = os.path.dirname(os.path.abspath(__file__))
    handler = functools.partial(PredictorHandler, directory=web_dir)

    server = None
    for p in range(port, port + 15):
        try:
            server = http.server.ThreadingHTTPServer(("0.0.0.0", p), handler)
            port = p
            break
        except OSError:
            continue

    if server is None:
        print("Could not bind any port.")
        sys.exit(1)

    wifi_ip = get_wifi_ip()
    local_url = f"http://localhost:{port}"
    wifi_url = f"http://{wifi_ip}:{port}"

    print("=" * 64)
    print("  EFL Championship Intelligent Predictor — HTML / Local Wi-Fi")
    print("=" * 64)
    print(f"  This PC:            {local_url}")
    print(f"  Other Wi-Fi Devices:{wifi_url}")
    print("  (Ensure Windows Firewall allows Python on Private networks)")
    print("  Press Ctrl+C to stop.")
    print("=" * 64)

    if not no_browser:
        try:
            webbrowser.open(local_url)
        except Exception:
            pass

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nServer stopped.")
        server.server_close()


if __name__ == "__main__":
    main()
