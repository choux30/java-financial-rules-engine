"""Run against a local Spring service with a fresh synthetic database."""

import json
import os
from pathlib import Path
import time
from urllib.request import Request, urlopen
from playwright.sync_api import sync_playwright, expect

base = os.getenv("BASE_URL", "http://127.0.0.1:8080")
axe = os.getenv("AXE_PATH", "node_modules/axe-core/axe.min.js")


def get(path):
    return json.load(
        urlopen(Request(base + path, headers={"X-API-Key": "demo-reader"}), timeout=10)
    )


for _ in range(120):
    try:
        if get("/metrics")[0]["pass"]:
            break
    except Exception:
        pass
    time.sleep(1)
else:
    raise RuntimeError("Service did not load passing seed metrics")

with sync_playwright() as p:
    browser = p.chromium.launch(
        executable_path=os.getenv("CHROME_BIN"), args=["--no-sandbox"]
    )
    page = browser.new_page(viewport={"width": 1440, "height": 1080})
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto(base)
    expect(page.locator(".item").first).to_be_visible(timeout=30000)
    page.add_script_tag(path=axe)

    def keyboard(target):
        page.locator(target).first.focus()
        page.keyboard.press("Enter")

    def scan(view):
        violations = page.evaluate(
            "async()=> (await axe.run()).violations.map(x=>[x.id,x.nodes[0].html])"
        )
        print(view, violations, flush=True)
        assert not violations
        buttons = page.locator("button").all_text_contents()
        assert not any(
            w in " ".join(buttons).lower()
            for w in ["send money", "transfer funds", "open account", "approve credit"]
        )

    def capture(name):
        if os.getenv("CAPTURE"):
            page.screenshot(path="docs/" + name + ".png")

    capture("decision")
    scan("decisions")
    assert "Grandfathering" in page.locator(".steps").inner_text()
    keyboard("#replay")
    expect(page.locator("dialog")).to_contain_text("Identical decision and trace")
    page.keyboard.press("Escape")
    keyboard("#compare")
    expect(page.locator("dialog")).to_contain_text("$6.00")
    page.keyboard.press("Escape")
    keyboard('[data-key="2"]')
    for step in get("/decisions/2")["result"]["trace"]:
        assert step["text"] in page.locator(".steps").text_content()
    expect(page.locator(".steps")).to_contain_text("42.000")
    keyboard('nav a[href="#registry"]')
    expect(page.locator("h1")).to_have_text("Rule registry")
    scan("registry")
    keyboard('nav a[href="#shadow"]')
    expect(page.locator("h1")).to_have_text("Shadow reports")
    expect(page.locator(".cards")).to_contain_text("1,200")
    capture("shadow")
    scan("shadow")
    keyboard(".openPair")
    expect(page.locator("dialog")).to_contain_text("Changed")
    page.keyboard.press("Escape")
    for view in ["metrics", "audit"]:
        keyboard('nav a[href="#' + view + '"]')
        page.locator(".panel").first.wait_for()
        page.wait_for_timeout(220)
        scan(view)
    keyboard('nav a[href="#decisions"]')
    page.locator(".search input").fill("conflicting")
    expect(page.locator(".item")).to_have_count(1)
    expect(page.locator(".hero")).to_contain_text("§1.1 and §1.9")
    page.locator("#reset").click()
    page.locator("#evaluate").click()
    page.locator("dialog form button").click()
    expect(page.locator(".hero")).to_contain_text("CW-3000", timeout=10000)
    for width in [390, 720]:
        page.set_viewport_size({"width": width, "height": 844})
        for view in ["shadow", "metrics", "audit", "registry", "decisions"]:
            page.locator('nav a[href="#' + view + '"]').click()
            page.wait_for_timeout(200)
            assert page.evaluate("document.documentElement.scrollWidth") <= width
    assert not errors, errors
    print("Live browser checks passed")
    browser.close()
