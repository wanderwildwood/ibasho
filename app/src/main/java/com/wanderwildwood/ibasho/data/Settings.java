package com.wanderwildwood.ibasho.data;


import static com.wanderwildwood.ibasho.net.FmdServerRepositoryKt.FMD_SERVER_PROTO_V1;

import androidx.annotation.Keep;

import java.util.HashMap;

import com.wanderwildwood.ibasho.BuildConfig;
import com.wanderwildwood.ibasho.commands.FmdPermission;
import com.wanderwildwood.ibasho.utils.RingerUtils;


@Keep
public class Settings extends HashMap<Integer, Object> {

    public static final int SETTINGS_VERSION = 6;

    public static final int SET_WIPE_ENABLED = 0;
    // public static final int SET_ACCESS_VIA_PIN = 1;
    public static final int SET_LOCKSCREEN_MESSAGE = 2;
    public static final int SET_PIN = 3;
    public static final int SET_FMD_COMMAND = 4;
    public static final int SET_OPENCELLID_API_KEY = 5;
    //public static final int SET_INTRODUCTION_VERSION = 6;
    public static final int SET_RINGER_TONE = 7;
    public static final int SET_SET_VERSION = 8;

    //public static final int SET_FMDSERVER_UPLOAD_SERVICE = 101;
    public static final int SET_FMDSERVER_URL = 102;
    public static final int SET_FMDSERVER_UPDATE_TIME = 103;
    public static final int SET_FMDSERVER_ID = 104;
    //public static final int SET_FMDSERVER_PASSWORD_SET = 105;
    public static final int SET_FMDSERVER_LOCATION_TYPE = 106; // BackgroundLocationType
    //public static final int SET_FMDSERVER_AUTO_UPLOAD = 107;
    public static final int SET_FMD_CRYPT_PUBKEY = 108;
    public static final int SET_FMD_CRYPT_PRIVKEY = 109;
    public static final int SET_FMD_CRYPT_HPW = 110;
    public static final int SET_FMD_LOW_BAT_SEND = 111;
    //public static final int SET_FMD_CRYPT_NEW_SALT = 112;
    public static final int SET_UPDATEBOARDING_MODERN_CRYPTO_COMPLETED = 113;
    public static final int SET_FMDSERVER_PUSH_URL = 114;
    public static final int SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME = 115;
    public static final int SET_FMDSERVER_LAST_CMD_MILLIS = 116;
    public static final int SET_FMD_EDGE_INFO_SHOWN = 117;
    public static final int SET_FMDSERVER_PERMISSIONS = 118;
    public static final int SET_FMD_CRYPT_PROTO = 119;
    public static final int SET_FMDSERVER_PUSH_SOURCE = 120; // PushChoice: built_in or another_app
    // When the regular upload job last started. It says whether Android is still letting the
    // app run at all, which the last upload cannot: no fix indoors also means no upload.
    public static final int SET_FMDSERVER_LAST_UPLOAD_JOB_MILLIS = 121;
    // What the setup guide was told: "" before it is answered, then VAL_SETUP_TEXTS or
    // VAL_SETUP_SERVER. Texts only keeps the server out of sight until one is added.
    public static final int SET_SETUP_MODE = 122;
    public static final String VAL_SETUP_TEXTS = "texts";
    public static final String VAL_SETUP_SERVER = "server";
    public static final int SET_SETUP_GUIDE_DONE = 123;
    // Family sharing (docs/PLAN-family.md): off until the person turns it on; whom this phone
    // shares with (JSON list of account names); the key pinned for each person (JSON map); and
    // the people no longer sealed to because their key changed (JSON list).
    public static final int SET_FAMILY_SHARING = 124;
    public static final int SET_FAMILY_AUDIENCE = 125;
    public static final int SET_FAMILY_PINS = 126;
    public static final int SET_FAMILY_KEY_CHANGED = 127;
    // When the regular upload job first started on this install. Until the server has taken a
    // location, a stall is measured from here, so a server that never takes one is noticed.
    public static final int SET_FMDSERVER_FIRST_UPLOAD_JOB_MILLIS = 128;
    // Whether a plain "locate" (no provider word) also asks BeaconDB and OpenCelliD for the
    // cell towers and Wi-Fi networks the phone sees. Off until the person turns it on;
    // "locate cell" and "locate all" ask them whatever this says.
    public static final int SET_LOCATE_BY_CELL = 129;
    // Named places (family/PlacesLogic.kt), kept on this phone only: the places (JSON list) and
    // where each person was last judged to be, with since when (JSON map by account name).
    public static final int SET_PLACES = 130;
    public static final int SET_PLACE_PRESENCE = 131;
    // Arrive and leave notes (family/FamilyNotes.kt): on or off, the low-battery heads-up, the
    // people this phone tells nothing about (JSON list, so someone new is told about), and the
    // people already warned about a low battery (JSON list).
    public static final int SET_NOTES_ON = 132;
    public static final int SET_NOTES_BATTERY = 133;
    public static final int SET_NOTES_MUTED = 134;
    public static final int SET_NOTES_MUTED_PLACES = 200;
    public static final int SET_NOTES_BATTERY_WARNED = 135;
    // Steady sharing (family/SteadySharing.kt): an upload soon after this phone moves, and when
    // a move last caused one.
    public static final int SET_STEADY_MOTION = 136;
    public static final int SET_STEADY_MOTION_LAST = 137;
    // Was "share with everyone, people who join later included" (join slice, 2026-12-05). Retired
    // the same night: nothing is sealed to an account nobody on this phone chose. Only read once,
    // to turn an old "on" into ticks for the people then present.
    public static final int SET_FAMILY_SHARE_ALL = 138;
    // The people this phone has seen on the server: anyone else is new here, and is ticked on
    // the next look (everyone shares at once, 12-05; FamilyLogic.welcome).
    public static final int SET_FAMILY_KNOWN = 139;
    // When this phone first looked at its family on this account (about when it joined), so
    // people who have not sent a place since read gentler than "Not sharing with you".
    public static final int SET_FAMILY_JOINED_MILLIS = 140;
    // "Where are you now?" (family/FamilyAsks.kt): this phone's copy of the server's switch that
    // lets the people it shares with ask it for a fresh place (on by default, as on the server);
    // the asks waiting for the next sharing upload to answer them (JSON list); and when an ask
    // last started a locate, so a burst of asks costs one.
    public static final int SET_FAMILY_ASK_ALLOWED = 141;
    public static final int SET_FAMILY_ASKS_PENDING = 142;
    public static final int SET_FAMILY_ASK_LOCATE_MILLIS = 143;
    // Joining from an invite (ui/join/JoinActivity.kt): the account is made but the wizard's
    // permission pages and "share with everyone here" are not done yet. The main screen then
    // offers "Finish setting up", and the wizard picks up where it stopped.
    public static final int SET_JOIN_UNFINISHED = 144;
    // Names the family sees (12-05): this account's own ("Ada Whitlock"; the server's account
    // name stays one word), sealed inside each shared place so the server never needs it; and
    // the names the others' places carried, by account name (JSON map), so a person keeps
    // their name on screen when no place of theirs is open. Empty: the account name is shown.
    public static final int SET_FAMILY_SHOWN_NAME = 145;
    public static final int SET_FAMILY_NAMES = 146;

    public static final int SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS = 201;
    public static final int SET_FMD_SERVER_CONNECTIVITY_CHECK_NOTIFY_AFTER_HOURS = 202;
    public static final int SET_FMD_SERVER_LAST_CONNECTIVITY_UNIX_TIME = 203;

    public static final int SET_FIRST_TIME_WHITELIST = 301;
    public static final int SET_FIRST_TIME_CONTACT_ADDED = 302;
    //public static final int SET_FIRST_TIME_FMD_SERVER = 303;

    public static final int SET_APP_CRASHED_LOG_ENTRY = 401; // 0=no crash, 1=crash to show
    public static final int SET_FMDSMS_COUNTER = 402;

    //public static final int SET_GPS_STATE = 501;         // 0=GPS is off 1=GPS is on 2=GPS is turned on by FMD
    public static final int SET_LAST_KNOWN_LOCATION_LAT = 502;
    public static final int SET_LAST_KNOWN_LOCATION_LON = 503;
    public static final int SET_LAST_KNOWN_LOCATION_TIME = 504;
    public static final int SET_LAST_LOW_BAT_UPLOAD = 505;
    public static final int SET_LAST_KNOWN_LOCATION_ACCURACY = 506;
    public static final int SET_LAST_KNOWN_LOCATION_ALTITUDE = 507;
    public static final int SET_LAST_KNOWN_LOCATION_BEARING = 508;
    public static final int SET_LAST_KNOWN_LOCATION_SPEED = 509;

    public static final int SET_THEME = 601;
    public static final String VAL_THEME_FOLLOW_SYSTEM = "follow_system";
    public static final String VAL_THEME_LIGHT = "light";
    public static final String VAL_THEME_DARK = "dark";
    public static final int SET_DYNAMIC_COLORS = 602;

    public static final int SET_LOCAL_PASSWORD_SALT_B64 = 702;

    public Settings() {
    }

    // Warning: for numbers, all default values must be either Long or Double!

    public Object get(int key) {
        if (super.containsKey(key)) {
            return super.get(key);
        } else {
            switch (key) {
                case SET_WIPE_ENABLED: // the wipe command is gone; only the migration removes it
                    // case SET_ACCESS_VIA_PIN:
                case SET_FIRST_TIME_WHITELIST:
                case SET_FIRST_TIME_CONTACT_ADDED:
                    //case SET_FIRST_TIME_FMD_SERVER:
                    //case SET_FMDSERVER_PASSWORD_SET:
                    //case SET_FMD_CRYPT_NEW_SALT:
                case SET_UPDATEBOARDING_MODERN_CRYPTO_COMPLETED:
                case SET_FMD_EDGE_INFO_SHOWN:
                case SET_SETUP_GUIDE_DONE:
                case SET_FAMILY_SHARING:
                case SET_LOCATE_BY_CELL:
                case SET_NOTES_ON:
                case SET_STEADY_MOTION:
                case SET_FAMILY_SHARE_ALL:
                case SET_JOIN_UNFINISHED:
                case SET_NOTES_MUTED_PLACES:
                    return false;
                case SET_NOTES_BATTERY:
                    return true;
                case SET_STEADY_MOTION_LAST:
                case SET_FAMILY_JOINED_MILLIS:
                case SET_FAMILY_ASK_LOCATE_MILLIS:
                    return 0L;
                case SET_FAMILY_ASK_ALLOWED:
                    return true;
                case SET_FMD_LOW_BAT_SEND:
                    return true;
                case SET_FMD_COMMAND:
                    return BuildConfig.DEFAULT_FMD_COMMAND;
                case SET_FMDSERVER_UPDATE_TIME:
                    return 60L;
                //case SET_INTRODUCTION_VERSION:
                case SET_FMDSMS_COUNTER:
                case SET_SET_VERSION:
                    return 0L;
                case SET_FMDSERVER_LOCATION_TYPE:
                    return (long) BackgroundLocationType.Companion.getEMPTY();
                case SET_RINGER_TONE:
                    return RingerUtils.getDefaultRingtoneAsString();
                case SET_PIN:
                case SET_FMDSERVER_ID:
                case SET_LAST_KNOWN_LOCATION_LAT:
                case SET_LAST_KNOWN_LOCATION_LON:
                case SET_FMD_CRYPT_HPW:
                case SET_FMD_CRYPT_PRIVKEY:
                case SET_FMD_CRYPT_PUBKEY:
                case SET_FMDSERVER_URL:
                case SET_FMDSERVER_PUSH_URL:
                case SET_FMDSERVER_PUSH_SOURCE:
                case SET_SETUP_MODE:
                case SET_FAMILY_AUDIENCE:
                case SET_FAMILY_PINS:
                case SET_FAMILY_KEY_CHANGED:
                case SET_FAMILY_KNOWN:
                case SET_PLACES:
                case SET_PLACE_PRESENCE:
                case SET_NOTES_MUTED:
                case SET_NOTES_BATTERY_WARNED:
                case SET_FAMILY_ASKS_PENDING:
                case SET_FAMILY_SHOWN_NAME:
                case SET_FAMILY_NAMES:
                    return "";
                case SET_FMDSERVER_LAST_CMD_MILLIS:
                case SET_FMDSERVER_LAST_UPLOAD_JOB_MILLIS:
                case SET_FMDSERVER_FIRST_UPLOAD_JOB_MILLIS:
                    return 0L;
                case SET_FMDSERVER_PERMISSIONS:
                    // Use ALL instead of DEFAULT for FMD Server because
                    // 1) the server currently has no response channel for "access denied" error messages
                    // 2) the server is primarily for your own usage, not for giving access to
                    //    your phone to others (unlike SMS/Notification Reply).
                    // Except lock: it can put any text on the screen, so whoever has the server
                    // login could make the phone show a message of theirs. Off until switched on
                    // under the server's permissions. Phones set up before keep what they had
                    // (see SettingsRepository.migrateSettings).
                    return FmdPermission.Companion.getALL() & ~FmdPermission.LOCK.getBit();
                case SET_FMD_CRYPT_PROTO:
                    return FMD_SERVER_PROTO_V1;
                //case SET_GPS_STATE:
                //    return 1;
                case SET_APP_CRASHED_LOG_ENTRY:
                    return 0L;
                case SET_LAST_KNOWN_LOCATION_TIME:
                case SET_LAST_LOW_BAT_UPLOAD:
                case SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME:
                    return -1L;
                case SET_THEME:
                    return VAL_THEME_FOLLOW_SYSTEM;
                case SET_DYNAMIC_COLORS:
                    return false;

                case SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS:
                    return 0L;
                case SET_FMD_SERVER_CONNECTIVITY_CHECK_NOTIFY_AFTER_HOURS:
                    return 36L;
                case SET_FMD_SERVER_LAST_CONNECTIVITY_UNIX_TIME:
                    return 0L;

                case SET_LAST_KNOWN_LOCATION_ACCURACY,
                     SET_LAST_KNOWN_LOCATION_ALTITUDE,
                     SET_LAST_KNOWN_LOCATION_BEARING,
                     SET_LAST_KNOWN_LOCATION_SPEED:
                    return Double.NaN;
                case SET_LOCAL_PASSWORD_SALT_B64:
                    return "";
            }
        }
        return "";
    }

}
