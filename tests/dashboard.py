"""Exercise the web app in Chromium. Needs Playwright for Python."""
import functools
import os
import threading
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
handler = functools.partial(SimpleHTTPRequestHandler, directory=root.parent)
server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
threading.Thread(target=server.serve_forever, daemon=True).start()
origin = f"http://127.0.0.1:{server.server_port}"
url = f"{origin}/{root.name}/"

FAKE_GPS = """Object.defineProperty(navigator, 'geolocation', {value: {
    watchPosition(ok, error) { window.fix = ok; window.failure = error; return 1; },
    clearWatch() { window.fix = null; }
}})"""


def send(page, lat, lon, speed, accuracy=5, heading=90):
    page.evaluate(f"""fix({{timestamp: Date.now(), coords: {{latitude: {lat}, longitude: {lon},
        accuracy: {accuracy}, speed: {speed}, altitude: 110, heading: {heading}}}}})""")


with sync_playwright() as playwright:
    browser = playwright.chromium.launch(executable_path=os.getenv("CHROME_BINARY"))
    context = browser.new_context(viewport={"width": 412, "height": 850})
    page = context.new_page()
    errors, outside = [], []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.on("request", lambda r: outside.append(r.url) if not r.url.startswith(origin) else None)
    page.add_init_script(FAKE_GPS)
    page.clock.install()
    page.goto(url)
    page.clock.run_for(1000)
    cta = page.locator("#cta")

    # Live speed reaches the needle quickly, no GPS-interval lag
    cta.click()
    send(page, 31.5, 74.0, 20)
    page.clock.run_for(600)
    assert page.locator("#speed").inner_text() == "72", page.locator("#speed").inner_text()
    assert "GPS" in page.locator("#status-text").text_content()

    # Units
    page.get_by_role("radio", name="mph", exact=True).click()
    page.clock.run_for(600)
    assert page.locator("#speed").inner_text() == "45"
    page.get_by_role("radio", name="km/h", exact=True).click()

    # Distance and average: 22 m in 1 s, average is distance over trip time
    page.clock.run_for(400)
    send(page, 31.5002, 74.0, 22)
    page.clock.run_for(600)
    assert page.locator("#stat-dist").inner_text() == "0.02"
    assert int(page.locator("#stat-avg").inner_text()) < 72

    # GPS pill opens the details panel
    page.locator("#status").click()
    page.clock.run_for(600)
    assert "open" in page.locator("#gps-sheet").get_attribute("class")
    grid = page.locator("#gps-grid").text_content()
    assert "Accuracy" in grid and "±5" in grid and "31.50020" in grid, grid
    page.keyboard.press("Escape")
    page.clock.run_for(600)

    # A vague fix does not keep an old speed alive: it clears after 15 s
    send(page, 31.5004, 74.0, 25, accuracy=90)
    page.clock.run_for(16000)
    assert page.locator("#speed").inner_text() == "0", page.locator("#speed").inner_text()
    # Vague fixes still coming in read as a weak signal; silence means lost
    assert page.locator("#status-text").text_content() == "Weak signal"
    page.clock.run_for(16000)
    assert page.locator("#status-text").text_content() == "Signal lost"

    # Hold to stop, then restart at once: the dial must stay open
    box = cta.bounding_box()
    page.mouse.move(box["x"] + box["width"] / 2, box["y"] + box["height"] / 2)
    page.mouse.down()
    page.clock.run_for(900)
    page.mouse.up()
    assert page.locator("#cta-label").text_content() == "Start"
    page.clock.run_for(1300)
    cta.click()
    page.clock.run_for(4000)
    assert "live" in page.locator("#meter").get_attribute("class")
    send(page, 31.5, 74.0, 10)
    page.clock.run_for(800)
    assert page.locator("#speed").inner_text() == "36"

    # Denied permission
    page.evaluate("failure({code: 1})")
    assert "Location is blocked" in page.locator("#note").inner_text()
    assert page.locator("#cta-label").text_content() == "Start"

    # Settings persist
    page.locator("#open-settings").click()
    page.locator('[data-setting="theme"] [data-v="light"]').click()
    page.locator('[data-setting="font"] [data-v="system"]').click()
    page.reload()
    page.clock.run_for(500)
    assert page.locator("html").get_attribute("data-theme") == "light"
    assert page.locator("html").get_attribute("data-font") == "system"

    for width in [320, 360, 393, 412, 768, 1024]:
        page.set_viewport_size({"width": width, "height": 850})
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"), width
    assert not outside, outside
    assert not errors, errors
    context.close()

    # Offline reload after the first visit
    context = browser.new_context(viewport={"width": 412, "height": 850})
    page = context.new_page()
    page.goto(url)
    page.evaluate("navigator.serviceWorker.ready")
    page.wait_for_function("Boolean(navigator.serviceWorker.controller)")
    context.set_offline(True)
    page.reload()
    assert page.locator("#cta-label").text_content() == "Start"
    browser.close()
server.shutdown()
print("Speed, units, GPS panel, distance, stale and weak signal, hold to stop, restart, denial, settings, layout and offline passed.")
