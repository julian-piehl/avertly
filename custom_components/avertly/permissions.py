"""Who may do what through HA, beyond HA's own entity permissions.

See docs/technical/security.md#actions-and-entities-integration.

HA checks entity actions (siren, buttons, switches) itself: read-only users may not control entities. Avertly's
own actions are checked with `verify_domain_control` where they are registered. What HA has no notion of lives
here: who may end an alarm for everyone, a flood limit, and a device's settings. A call without a user is an
automation or HA itself and may do everything.
"""

import time
from collections import deque
from collections.abc import Iterable

from homeassistant.auth.models import User
from homeassistant.core import Context, HomeAssistant
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError, UnknownUser

from .const import DOMAIN

# Alarms a user who is no admin may trigger per window; automations and admins are not limited
TRIGGER_LIMIT = 10
TRIGGER_WINDOW = 60


async def async_caller(hass: HomeAssistant, context: Context | None) -> User | None:
    """The user behind a call, or None for an automation or HA itself."""
    if context is None or context.user_id is None:
        return None
    if (user := await hass.auth.async_get_user(context.user_id)) is None:
        raise UnknownUser(context=context)
    return user


async def async_check_may_end(hass: HomeAssistant, can_end: Iterable[tuple[str, bool]], context: Context) -> None:
    """Whether the caller may end these alarms (title, whether the type allows ending for everyone); all or none."""
    user = await async_caller(hass, context)
    if user is None or user.is_admin:
        return
    if refused := sorted(title for title, allowed in can_end if not allowed):
        raise ServiceValidationError(
            translation_domain=DOMAIN,
            translation_key="may_not_end",
            translation_placeholders={"alarms": ", ".join(refused)},
        )


async def async_check_device_owner(hass: HomeAssistant, owner_id: str, context: Context | None) -> None:
    """A device's settings are for its own user and admins."""
    user = await async_caller(hass, context)
    if user is not None and not user.is_admin and user.id != owner_id:
        raise ServiceValidationError(translation_domain=DOMAIN, translation_key="not_your_device")


class TriggerLimit:
    """At most TRIGGER_LIMIT alarms per user who is no admin within TRIGGER_WINDOW seconds, against floods."""

    def __init__(self, hass: HomeAssistant) -> None:
        self.hass = hass
        self._recent: dict[str, deque[float]] = {}

    async def async_count(self, context: Context | None) -> None:
        """Counts one alarm for the caller, or raises if that would be too many."""
        user = await async_caller(self.hass, context)
        if user is None or user.is_admin:
            return
        now = time.monotonic()
        recent = self._recent.setdefault(user.id, deque())
        while recent and recent[0] <= now - TRIGGER_WINDOW:
            recent.popleft()
        if len(recent) >= TRIGGER_LIMIT:
            raise HomeAssistantError(
                translation_domain=DOMAIN,
                translation_key="too_many_alarms",
                translation_placeholders={"limit": str(TRIGGER_LIMIT), "seconds": str(TRIGGER_WINDOW)},
            )
        recent.append(now)
