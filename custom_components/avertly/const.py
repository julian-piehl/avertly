"""Constants for Avertly."""

from enum import StrEnum

DOMAIN = "avertly"

KEY_EXPORT_PREFIX = "avk1"

API_BASE = f"/api/{DOMAIN}"
APP_CALLBACK = f"{DOMAIN}://auth-callback"

APP_PACKAGE = "de.rimuru.avertly"
APP_RECEIVER = f"{APP_PACKAGE}.push.PushReceiver"
APP_PUSH_ACTION = f"{APP_PACKAGE}.action.PUSH"

COMPANION_DOMAIN = "mobile_app"
COMPANION_DEVICE_NAME = "device_name"
COMPANION_USER_ID = "user_id"
COMPANION_BROADCAST = "command_broadcast_intent"

SERVICE_TRIGGER = "trigger"
SERVICE_END = "end"

ATTR_ALARM_ID = "alarm_id"
ATTR_AUTO_END_AFTER = "auto_end_after"
ATTR_LEVEL = "level"
ATTR_TEXT = "text"
ATTR_TITLE = "title"

# Alarm type until subentries arrive in phase 4
PROTOTYPE_ALARM_TYPE = "prototype"
TEST_ALARM_TYPE = "test"

# Limits, see docs/technical/protocol.md: pushes count against the Companion relay's daily quota
MAX_UNPAIRED = 3
UNPAIRED_TTL = 24 * 60 * 60
PAIRING_CODE_TTL = 10 * 60
PAIRING_MAX_ATTEMPTS = 5
PAIRING_COOLDOWN = 30
PAIRING_PUSHES_PER_HOUR = 10


class Level(StrEnum):
    """Alarm levels, see docs/technical/architecture.md."""

    EMERGENCY = "emergency"
    ALERT = "alert"
    INFO = "info"


PROTOTYPE_LEVELS = [Level.EMERGENCY, Level.INFO]

# Person entities link a user and carry its profile picture; read through states only
PERSON_DOMAIN = "person"
PERSON_USER_ID = "user_id"
