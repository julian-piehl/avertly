"""Send push messages through the Companion app, see docs/technical/protocol.md."""

from typing import TYPE_CHECKING

from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers import device_registry as dr
from homeassistant.util import slugify

from .const import (
    APP_PACKAGE,
    APP_PUSH_ACTION,
    APP_RECEIVER,
    COMPANION_BROADCAST,
    COMPANION_DEVICE_NAME,
    COMPANION_DOMAIN,
    DOMAIN,
)
from .crypto import encrypt
from .messages import PushMessage

if TYPE_CHECKING:
    from . import AvertlyConfigEntry

NOTIFY_DOMAIN = "notify"


def notify_action(hass: HomeAssistant, device_id: str) -> str:
    """Companion notify action of a device, e.g. `mobile_app_pixel_9`."""
    device = dr.async_get(hass).async_get(device_id)
    for entry_id in device.config_entries if device else ():
        entry = hass.config_entries.async_get_entry(entry_id)
        if entry is None or entry.domain != COMPANION_DOMAIN:
            continue
        action = slugify(f"{COMPANION_DOMAIN}_{entry.data[COMPANION_DEVICE_NAME]}")
        if hass.services.has_service(NOTIFY_DOMAIN, action):
            return action
    raise HomeAssistantError(
        translation_domain=DOMAIN,
        translation_key="target_unavailable",
        translation_placeholders={"device": device.name_by_user or device.name or device_id if device else device_id},
    )


async def async_send(hass: HomeAssistant, entry: AvertlyConfigEntry, message: PushMessage) -> None:
    """Encrypt and send a message to the entry's phone."""
    target = entry.runtime_data
    envelope = encrypt(target.key, message.encode())
    await hass.services.async_call(
        NOTIFY_DOMAIN,
        notify_action(hass, target.device_id),
        {
            "message": COMPANION_BROADCAST,
            "data": {
                "intent_package_name": APP_PACKAGE,
                "intent_class_name": APP_RECEIVER,
                "intent_action": APP_PUSH_ACTION,
                "intent_extras": envelope.intent_extras,
                "priority": "high",
                "ttl": 0,
            },
        },
        blocking=True,
    )
