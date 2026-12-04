"""Constants for Avertly."""

from enum import StrEnum

DOMAIN = "avertly"

CONF_DEVICE_ID = "device_id"
CONF_KID = "kid"
CONF_KEY = "key"

KEY_EXPORT_PREFIX = "avk1"

APP_PACKAGE = "de.rimuru.avertly"
APP_RECEIVER = f"{APP_PACKAGE}.push.PushReceiver"
APP_PUSH_ACTION = f"{APP_PACKAGE}.action.PUSH"

COMPANION_DOMAIN = "mobile_app"
COMPANION_DEVICE_NAME = "device_name"
COMPANION_BROADCAST = "command_broadcast_intent"

SERVICE_TRIGGER = "trigger"
SERVICE_END = "end"

ATTR_ALARM_ID = "alarm_id"
ATTR_AUTO_END_AFTER = "auto_end_after"
ATTR_LEVEL = "level"
ATTR_TEXT = "text"
ATTR_TITLE = "title"

# Alarm type until subentries arrive in phase 3
PROTOTYPE_ALARM_TYPE = "prototype"


class Level(StrEnum):
    """Alarm levels, see docs/technical/architecture.md."""

    EMERGENCY = "emergency"
    ALERT = "alert"
    INFO = "info"


PROTOTYPE_LEVELS = [Level.EMERGENCY, Level.INFO]
