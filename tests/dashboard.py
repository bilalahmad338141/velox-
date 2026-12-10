"""Run with Playwright for Python and Chromium installed."""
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
url = f"http://127.0.0.1:{server.server_port}/{root.name}/"

with sync_playwright() as playwright:
    browser = playwright.chromium.launch(executable_path=os.getenv("CHROME_BINARY"))
    context = browser.new_context(viewport={"width": 412, "height": 850})
    page = context.new_page()
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.add_init_script("""Object.defineProperty(navigator, 'geolocation', {value: {
        watchPosition(ok, error) { window.fix = ok; window.failure = error; return 1; },
        clearWatch() {}
    }})""")
    page.goto(url)
    start = page.get_by_role("button", name="Start tracking")
    button = start.bounding_box()
    assert button["y"] + button["height"] < page.locator("nav").bounding_box()["y"]
    start.click()
    page.wait_for_function("typeof fix === 'function'")
    page.evaluate("""fix({timestamp:Date.now(),coords:{
        latitude:31,longitude:74,accuracy:4,speed:20,altitude:110,heading:90}})""")
    page.wait_for_function("document.querySelector('#speed').textContent === '72'")
    page.get_by_role("button", name="mph", exact=True).click()
    assert page.locator("#speed").inner_text() == "45"
    page.get_by_role("button", name="Finish trip").click()
    page.get_by_role("link", name="Trips", exact=True).click()
    assert page.locator(".trip-row").count() == 1
    page.get_by_role("link", name="Settings", exact=True).click()
    page.locator("#theme").select_option("light")
    page.reload()
    assert page.locator("#theme").input_value() == "light"
    page.get_by_role("link", name="Drive", exact=True).click()
    start.click()
    page.wait_for_function("typeof failure === 'function'")
    page.evaluate("failure({code:1})")
    assert "Location access is off" in page.locator("#notice").inner_text()
    page.evaluate("navigator.serviceWorker.ready")
    page.wait_for_function("Boolean(navigator.serviceWorker.controller)")
    context.set_offline(True)
    page.reload()
    start.click()
    page.wait_for_function("typeof fix === 'function'")
    for width in [320, 360, 393, 412, 768, 1024]:
        page.set_viewport_size({"width": width, "height": 850})
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
    assert not errors, errors
    browser.close()
server.shutdown()
print("Dashboard interactions, GPS denial, offline subpath and responsive layout passed.")
