"""Tests for integration setup."""

from pathlib import Path
from typing import Any

import pytest
from homeassistant.core import HomeAssistant
from homeassistant.helpers.storage import STORAGE_DIR
from homeassistant.setup import async_setup_component
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.avertly.const import DOMAIN, STORAGE_FOLDER
from custom_components.avertly.sounds import sound_dir


async def test_setup(hass: HomeAssistant) -> None:
    """The integration loads."""
    assert await async_setup_component(hass, DOMAIN, {})


@pytest.mark.usefixtures("installation")
async def test_everything_kept_goes_with_the_integration(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_storage: dict[str, Any]
) -> None:
    """Alarms, devices with their keys and own sounds share one folder, which removing the integration deletes."""
    await hass.config_entries.async_unload(avertly_entry.entry_id)
    assert {key for key in hass_storage if key.startswith(f"{STORAGE_FOLDER}/")} >= {
        f"{STORAGE_FOLDER}/alarms",
        f"{STORAGE_FOLDER}/installations",
    }
    folder = Path(hass.config.path(STORAGE_DIR, STORAGE_FOLDER))
    assert sound_dir(hass).parent == folder
    sound_dir(hass).mkdir(parents=True)
    (sound_dir(hass) / "AAAAAAAAAAAAAAAAAAAAAA.ogg").write_bytes(b"x")

    await hass.config_entries.async_remove(avertly_entry.entry_id)
    await hass.async_block_till_done()
    assert not folder.exists()
