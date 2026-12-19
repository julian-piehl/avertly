"""Home Assistant's screens for the docs, light and dark, from an instance with the demo setup.

Run by `dev/dev.py screenshots ha`, which starts that instance; needs the `screenshots` group (CONTRIBUTING.md).
Usage: ha_screenshots.py URL USER PASSWORD OUTPUT_DIR
"""

import sys
from pathlib import Path

from playwright.sync_api import Browser, Locator, Page, sync_playwright

# Narrow enough that HA folds its sidebar away, wide enough for the integration page's full rows
VIEWPORT = {"width": 800, "height": 1400}
# Sharp on high-density screens; the site converts them to WebP
SCALE = 2
# Space around what a screenshot shows
MARGIN = 16


def log_in(browser: Browser, url: str, user: str, password: str) -> dict:
    """Signs in through HA's login page; returns the session for the other pages."""
    context = browser.new_context(viewport=VIEWPORT, locale="en-US")
    page = context.new_page()
    page.goto(url)
    page.get_by_role("textbox", name="Username").fill(user)
    page.get_by_role("textbox", name="Password").fill(password)
    page.get_by_role("button", name="Log in").click()
    page.wait_for_url("**/home/**")
    session = context.storage_state()
    context.close()
    return session


def region(top: Locator, *bottom: Locator) -> dict:
    """The page's full width from `top` down to the lowest of `bottom`."""
    start = top.bounding_box()["y"] - MARGIN
    end = max(box["y"] + box["height"] for box in (locator.bounding_box() for locator in bottom)) + MARGIN
    return {"x": 0, "y": start, "width": VIEWPORT["width"], "height": end - start}


def alarm_type_menu(page: Page, url: str) -> dict:
    """The Avertly page with an alarm type's three-dot menu open: Add alarm type, the cog, Rename and Delete."""
    page.goto(f"{url}/config/integrations/integration/avertly")
    row = page.locator("ha-config-sub-entry-row").filter(has_text="Burglary").first
    row.wait_for()
    row.get_by_role("button", name="Menu").first.click()
    # The menu's last item
    delete = page.get_by_role("menuitem", name="Delete")
    delete.wait_for()
    # The menu's opening animation
    page.wait_for_timeout(500)
    return region(page.get_by_role("heading", name="Avertly"), row, delete)


def trigger_alarm_type_chosen(page: Page, url: str) -> dict:
    """The Trigger alarm action with an alarm type chosen, as the docs' My link opens it."""
    page.goto(f"{url}/config/tools/action?service=avertly.trigger")
    box = page.get_by_role("checkbox", name="Alarm type")
    box.wait_for()
    # The form's fields while it is still being drawn
    page.wait_for_timeout(1000)
    # The box is drawn over the input, which Playwright would wait on
    box.check(force=True)
    page.get_by_role("button", name="Select an entity").click()
    page.get_by_role("option", name="Smoke").click()
    chosen = page.get_by_role("button", name="Smoke")
    chosen.wait_for()
    # The picker's closing animation
    page.wait_for_timeout(500)
    return region(page.locator("ha-card").first, chosen)


# File names say what a screenshot shows, so a page's Markdown reads right
SCREENS = {"alarm-type-menu": alarm_type_menu, "trigger-alarm-type-chosen": trigger_alarm_type_chosen}


def main() -> None:
    url, user, password, output = sys.argv[1:]
    out = Path(output)
    out.mkdir(parents=True, exist_ok=True)
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch()
        session = log_in(browser, url, user, password)
        for theme in ("light", "dark"):
            # HA follows the system's theme unless the user chose one
            context = browser.new_context(
                viewport=VIEWPORT,
                device_scale_factor=SCALE,
                color_scheme=theme,
                locale="en-US",
                storage_state=session,
            )
            for name, screen in SCREENS.items():
                page = context.new_page()
                clip = screen(page, url)
                path = out / f"{name}-{theme}.png"
                page.screenshot(path=path, clip=clip)
                print(f"{path}", file=sys.stderr)
                page.close()
            context.close()
        browser.close()


if __name__ == "__main__":
    main()
