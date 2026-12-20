"""Send push messages through the Companion app, see docs/technical/system/protocol.md."""

from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers import device_registry as dr
from homeassistant.util import slugify

from .const import (
    APP_PUSH_ACTION,
    APP_RECEIVER,
    COMPANION_BROADCAST,
    COMPANION_DEVICE_NAME,
    COMPANION_DOMAIN,
    DOMAIN,
    FALLBACK_TTL,
)
from .crypto import Key, encrypt
from .devices import display_name
from .messages import PushMessage

NOTIFY_DOMAIN = "notify"


def notify_action(hass: HomeAssistant, device_id: str) -> str:
    """Companion notify action of a device, e.g. `mobile_app_pixel_9`."""
    device = dr.async_get(hass).async_get(device_id)
    entry = hass.config_entries.async_get_entry(device.config_entry_id) if device else None
    if entry is not None and entry.domain == COMPANION_DOMAIN:
        action = slugify(f"{COMPANION_DOMAIN}_{entry.data[COMPANION_DEVICE_NAME]}")
        if hass.services.has_service(NOTIFY_DOMAIN, action):
            return action
    raise HomeAssistantError(
        translation_domain=DOMAIN,
        translation_key="target_unavailable",
        translation_placeholders={"device": (display_name(device) if device else None) or device_id},
    )


async def async_send_fallback(
    hass: HomeAssistant, device_id: str, package: str, title: str, text: str, tag: str
) -> None:
    """A plain Companion notification on the alarm stream that opens the app in `package`; it passes Firebase
    unencrypted, so it must not carry alarm content."""
    await hass.services.async_call(
        NOTIFY_DOMAIN,
        notify_action(hass, device_id),
        {
            "title": title,
            "message": text,
            "data": {
                "tag": tag,
                "channel": "alarm_stream",
                "priority": "high",
                # The Companion push relay hands it to the Firebase Admin SDK, which counts milliseconds, and
                # skips 0
                "ttl": FALLBACK_TTL * 1000,
                "clickAction": f"app://{package}",
            },
        },
        blocking=True,
    )


async def async_clear_notification(hass: HomeAssistant, device_id: str, tag: str) -> None:
    await hass.services.async_call(
        NOTIFY_DOMAIN,
        notify_action(hass, device_id),
        {"message": "clear_notification", "data": {"tag": tag}},
        blocking=True,
    )


async def async_send(
    hass: HomeAssistant, device_id: str, package: str, key: Key, message: PushMessage, ttl: int = 0
) -> None:
    """Encrypt and send a message to the app in `package` on a Companion device; Firebase keeps it `ttl`
    seconds for a device that is offline, 0 meaning its default of four weeks."""
    envelope = encrypt(key, message.encode())
    await hass.services.async_call(
        NOTIFY_DOMAIN,
        notify_action(hass, device_id),
        {
            "message": COMPANION_BROADCAST,
            "data": {
                "intent_package_name": package,
                "intent_class_name": APP_RECEIVER,
                "intent_action": APP_PUSH_ACTION,
                "intent_extras": envelope.intent_extras,
                "priority": "high",
                # Milliseconds, see FALLBACK_TTL's note in async_send_fallback
                "ttl": ttl * 1000,
            },
        },
        blocking=True,
    )
