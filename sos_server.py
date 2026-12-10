from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from datetime import datetime
import json
import ctypes
import threading
import time

HOST = "0.0.0.0"
PORT = 8765

STATE = {
    "active": False,
    "message": "",
    "time": ""
}

state_lock = threading.Lock()

def activate_sos():
    with state_lock:
        STATE.update({
            "active": True,
            "message": "A simulated emergency alert has been activated on the Rakshaka desktop.",
            "time": datetime.now().astimezone().strftime("%d-%m-%Y %H:%M:%S")
        })

    print("\n" + "=" * 45)
    print("[RAKSHAKA] SIMULATED SOS ACTIVATED")
    print("[RAKSHAKA] Alert broadcast to connected phones.")
    print("=" * 45 + "\n")


HTML = r"""<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Rakshaka SOS Receiver</title>
<style>
body {
    margin: 0;
    padding: 25px;
    background: #10141c;
    color: white;
    font-family: Arial, sans-serif;
    text-align: center;
}
h1 { color: #ff4545; margin-top: 35px; }
#status {
    margin: 45px auto 20px;
    padding: 30px 15px;
    border: 2px solid #394354;
    border-radius: 15px;
    background: #1b2431;
    max-width: 420px;
}
#status.alert {
    background: #551b22;
    border-color: #ff4545;
}
button {
    padding: 15px 25px;
    border: 0;
    border-radius: 9px;
    background: #ff4545;
    color: white;
    font-size: 17px;
    margin: 10px;
}
small { color: #aab5c5; }
</style>
</head>
<body>

<h1>RAKSHAKA</h1>
<small>Emergency Assistance System · Local Receiver</small>

<div id="status">
    <h2 id="heading">SYSTEM READY</h2>
    <p id="message">Waiting for an SOS signal...</p>
    <p id="time"></p>
</div>

<button onclick="testSOS()">TEST SOS RECEIVER</button>

<p><small>Desktop shortcut: Hold Ctrl + Shift + F12 for 2 seconds.</small></p>
<p><small>Simulation only. No emergency services are contacted.</small></p>

<script>
let previousActive = false;

async function refresh() {
    try {
        const response = await fetch('/status', {cache: 'no-store'});
        const data = await response.json();

        const box = document.getElementById('status');
        box.className = data.active ? 'alert' : '';

        document.getElementById('heading').textContent =
            data.active ? 'SOS ALERT ACTIVATED' : 'SYSTEM READY';

        document.getElementById('message').textContent =
            data.active ? data.message : 'Waiting for an SOS signal...';

        document.getElementById('time').textContent =
            data.active ? data.time : '';

        previousActive = data.active;

    } catch (e) {
        document.getElementById('message').textContent =
            'Connection to Rakshaka PC lost.';
    }
}

async function testSOS() {
    await fetch('/trigger', {method: 'POST'});
    refresh();
}

refresh();
setInterval(refresh, 1000);
</script>
</body>
</html>"""


class Handler(BaseHTTPRequestHandler):

    def send_data(self, code, content, content_type):
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(content)

    def do_GET(self):
        if self.path == "/":
            self.send_data(200, HTML.encode(), "text/html; charset=utf-8")

        elif self.path == "/status":
            with state_lock:
                data = dict(STATE)

            self.send_data(
                200,
                json.dumps(data).encode(),
                "application/json"
            )
        else:
            self.send_error(404)

    def do_POST(self):
        if self.path == "/trigger":
            activate_sos()
            self.send_data(200, b'{"success":true}', "application/json")

        elif self.path == "/reset":
            with state_lock:
                STATE.update({
                    "active": False,
                    "message": "",
                    "time": ""
                })

            self.send_data(200, b'{"success":true}', "application/json")

        else:
            self.send_error(404)

    def log_message(self, format, *args):
        pass


def keyboard_monitor():
    user32 = ctypes.windll.user32

    CTRL = 0x11
    SHIFT = 0x10
    F12 = 0x7B
    KEY_DOWN = 0x8000

    hold_started = None
    already_triggered = False

    print("[KEYBOARD] Shortcut monitor active.")
    print("[KEYBOARD] Hold Ctrl + Shift + F12 for 2 seconds.")

    while True:
        ctrl = bool(user32.GetAsyncKeyState(CTRL) & KEY_DOWN)
        shift = bool(user32.GetAsyncKeyState(SHIFT) & KEY_DOWN)
        f12 = bool(user32.GetAsyncKeyState(F12) & KEY_DOWN)

        pressed = ctrl and shift and f12

        if pressed:
            if hold_started is None:
                hold_started = time.monotonic()
                print("[KEYBOARD] Shortcut detected. Hold for 2 seconds...")

            elapsed = time.monotonic() - hold_started

            if elapsed >= 2.0 and not already_triggered:
                already_triggered = True
                activate_sos()

        else:
            hold_started = None
            already_triggered = False

        time.sleep(0.03)


if __name__ == "__main__":
    print("=" * 45)
    print("RAKSHAKA LOCAL SOS SIMULATOR")
    print("=" * 45)
    print(f"Phone receiver: http://192.168.31.46:{PORT}/")
    print("No real calls, SMS or emergency dispatch.")
    print("Press Ctrl+C to stop.")

    server = ThreadingHTTPServer((HOST, PORT), Handler)

    server_thread = threading.Thread(
        target=server.serve_forever,
        daemon=True
    )
    server_thread.start()

    try:
        keyboard_monitor()
    except KeyboardInterrupt:
        print("\nStopping Rakshaka...")
        server.shutdown()
        server.server_close()
