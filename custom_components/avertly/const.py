"""Constants for Avertly."""

from enum import StrEnum

DOMAIN = "avertly"
# Everything Avertly keeps, in one folder under .storage (like KNX), so removing it removes all
STORAGE_FOLDER = DOMAIN


API_BASE = f"/api/{DOMAIN}"

APP_PACKAGE = "de.rimuru.avertly"
# The development build, which installs next to the app (docs/technical/development/dev-app.md)
APP_DEV_PACKAGE = f"{APP_PACKAGE}.dev"
# The only packages an installation may have pushes sent to
APP_PACKAGES = (APP_PACKAGE, APP_DEV_PACKAGE)
# Class and action keep the app's names in either build, only the package differs
APP_RECEIVER = f"{APP_PACKAGE}.push.PushReceiver"
APP_PUSH_ACTION = f"{APP_PACKAGE}.action.PUSH"
# Each build's scheme is its package, a reverse domain name as RFC 8252 section 7.1 requires
APP_CALLBACK_PATH = ":/auth-callback"

COMPANION_DOMAIN = "mobile_app"
COMPANION_DEVICE_NAME = "device_name"
COMPANION_USER_ID = "user_id"
COMPANION_BROADCAST = "command_broadcast_intent"

SERVICE_TRIGGER = "trigger"
SERVICE_END = "end"

ATTR_ALARM_ID = "alarm_id"
ATTR_ALARM_TYPE = "alarm_type"
ATTR_ALARM_TYPES = "alarm_types"
ATTR_AUTO_END_AFTER = "auto_end_after"
ATTR_LEVEL = "level"
ATTR_TEXT = "text"
ATTR_TITLE = "title"
ATTR_ICON = "icon"
ATTR_COLOR = "color"
ATTR_SOUND = "sound"
ATTR_RING_FOR = "ring_for"

ATTR_ALL_DEVICES = "all_devices"
ATTR_PEOPLE = "people"
ATTR_DEVICES = "devices"
ATTR_CAN_END = "can_end"
ATTR_END_WHEN_ACKNOWLEDGED = "end_when_acknowledged"
ATTR_WAIT_FOR = "wait_for"
ATTR_TIMEOUT = "timeout"

# Alarm types are config subentries; alarms without one carry these instead of a subentry ID
SUBENTRY_ALARM_TYPE = "alarm_type"
# A paired device; created by the integration, since devices are added through the app
SUBENTRY_DEVICE = "device"
CUSTOM_ALARM_TYPE = "custom"
TEST_ALARM_TYPE = "test"

# Stored alarms, see docs/technical/integration/data.md#alarms
ALARM_RETENTION = 7 * 24 * 60 * 60
MAX_STORED_ALARMS = 100

EVENT_TRIGGERED = f"{DOMAIN}_alarm_triggered"
EVENT_STATUS = f"{DOMAIN}_alarm_status"
EVENT_ENDED = f"{DOMAIN}_alarm_ended"
EVENT_NOT_DELIVERED = f"{DOMAIN}_alarm_not_delivered"

# Limits against flooding devices, see docs/technical/system/protocol.md
MAX_UNPAIRED = 3
UNPAIRED_TTL = 24 * 60 * 60
PAIRING_CODE_TTL = 10 * 60
PAIRING_MAX_ATTEMPTS = 5
PAIRING_COOLDOWN = 30
PAIRING_PUSHES_PER_HOUR = 10
# Test alarms from the app, per installation
TEST_ALARM_COOLDOWN = 10
TEST_ALARM_MAX_DELAY = 60
# Seconds after which an unacknowledged test alarm ends, so it never stays active
TEST_ALARM_AUTO_END = 10 * 60
# An emergency or alert alarm a device has not reported delivered this many seconds after sending gets the
# fallback notification through the Companion app, which Firebase keeps FALLBACK_TTL seconds: as long as the
# app still rings a missed alarm
FALLBACK_AFTER = 60
FALLBACK_TTL = 60 * 60
# Characters; they also bound what is stored per alarm
MAX_TITLE_LENGTH = 100
MAX_TEXT_LENGTH = 500


class Level(StrEnum):
    """Alarm levels, see docs/technical/system/alarms.md#levels."""

    EMERGENCY = "emergency"
    ALERT = "alert"
    INFO = "info"


class Status(StrEnum):
    """Progress an installation reports for an alarm, in this order."""

    DELIVERED = "delivered"
    DISPLAYED = "displayed"
    ACKNOWLEDGED = "acknowledged"


class EndReason(StrEnum):
    APP = "app"
    ACTION = "action"
    SIREN = "siren"
    AUTO_END = "auto_end"
    ACKNOWLEDGED = "acknowledged"


# Material Design Icons only: the app draws these (spec/openapi.yaml, AlarmContent.icon)
ICON_PATTERN = r"^mdi:[a-z0-9]+(-[a-z0-9]+)*$"


class AlarmColor(StrEnum):
    """Colors an alarm can have, named like HA's theme colors; see docs/technical/system/alarms.md#look."""

    RED = "red"
    PINK = "pink"
    PURPLE = "purple"
    DEEP_PURPLE = "deep-purple"
    INDIGO = "indigo"
    BLUE = "blue"
    LIGHT_BLUE = "light-blue"
    CYAN = "cyan"
    TEAL = "teal"
    GREEN = "green"
    LIGHT_GREEN = "light-green"
    LIME = "lime"
    YELLOW = "yellow"
    AMBER = "amber"
    ORANGE = "orange"
    DEEP_ORANGE = "deep-orange"
    BROWN = "brown"
    BLUE_GREY = "blue-grey"
    DARK_GREY = "dark-grey"
    GREY = "grey"
    BLACK = "black"


class BuiltInSound(StrEnum):
    """Sounds every app has, named for their character; never renamed or removed, see
    docs/technical/system/sounds.md."""

    FALLING_TONE = "falling_tone"
    GLASS = "glass"
    MARIMBA = "marimba"
    DEVICE_ALARM = "device_alarm"
    DEVICE_RINGTONE = "device_ringtone"


# Test alarms take the emergency path at full volume, but with a calm sound: the evacuation signal
# out of nowhere makes people panic, and the path, not the sound, is what a test proves
TEST_ALARM_SOUND = BuiltInSound.GLASS

# An own sound as an alarm names it: the prefix and its ID
OWN_SOUND_PREFIX = "own:"
OWN_SOUND_PATTERN = r"^own:[A-Za-z0-9_-]{22}$"

# Only these levels ring with a chosen sound; `info` rings once through its notification channel
RINGING_LEVELS = (Level.EMERGENCY, Level.ALERT)
# The oldest app version this integration works with; raised only by a change that cannot stay
# compatible (docs/technical/development/releases.md)
MIN_APP_VERSION = "0.0.0"
# The longest an alarm may ring, for every level; the app cuts a longer ring_for to this
MAX_RING_FOR = 30 * 60


class EndWhen(StrEnum):
    """Whether acknowledging ends an alarm: never, on the first acknowledgement, or once all did."""

    NEVER = "never"
    FIRST = "first"
    ALL = "all"


# Person entities link a user and carry its profile picture; read through states only
PERSON_DOMAIN = "person"
PERSON_USER_ID = "user_id"

# The app reports daily, but Android may delay that by hours; silent this long counts as dropped out
NOT_REPORTING_AFTER = 48 * 60 * 60
# A burst of requests, e.g. during an alarm, is one contact: the last contact moves at most this often
LAST_SEEN_STEP = 60
# Installation keys renew by themselves after this many seconds
KEY_MAX_AGE = 90 * 24 * 60 * 60
# New keys an installation may get per hour; normally one every 90 days, more only after lost answers
KEY_HANDOUTS_PER_HOUR = 5
# More new keys than this within a day raise a repair hint: someone else may use the login
KEY_HANDOUTS_HINT = 3
# The silent end-to-end test: once a week per device at a random time of day, daily while it fails or
# is slow; failed if the app has not answered CHECK_ANSWER_WITHIN seconds after its first contact
# since. Firebase keeps it CHECK_TTL seconds for a device that is offline; after that it is sent again.
CHECK_EVERY_DAYS = 7
CHECK_AGAIN_DAYS = 1
CHECK_ANSWER_WITHIN = 30 * 60
CHECK_TTL = 24 * 60 * 60
# A delivery delay above CHECK_SLOW_AFTER seconds is slow; this many slow tests in a row are a problem, as
# one alone may be a device that was offline for a moment
CHECK_SLOW_AFTER = 60
CHECK_SLOW_TIMES = 2
# The longest time the app may say it held a silent test before answering (spec: SelfTestReport.check_age)
CHECK_AGE_MAX = 30 * 24 * 60 * 60
# Crashes reported within this many seconds of the last one only count (spec: reportCrash)
CRASH_REPEAT = 60
# Lengths of a reported crash (spec: CrashReport)
CRASH_ERROR_MAX = 200
CRASH_TRACE_MAX = 4000
# Self-test checks with their own repair issue text; others are shown by name
SELF_TEST_CHECKS = (
    "notifications",
    "alarm_channels",
    "alarm_sound",
    "full_screen_intent",
    "battery_optimization",
    "local_network",
    "companion_app",
    "companion_running",
    "companion_battery",
    "play_services",
    "sounds",
    "keystore",
    "compatible",
)
