package com.wanderwildwood.ibasho.ui.helper;

import android.content.Context;

import androidx.annotation.StringRes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.wanderwildwood.ibasho.BuildConfig;
import com.wanderwildwood.ibasho.R;


/**
 * One row of the Settings list. Rows come in groups, set apart by space rather than rules:
 * the server and who sees this phone; finding this phone, its commands and who may send them; where a place
 * comes from; backing up; this app; and the logs last.
 */
public class SettingsEntry {

    /** What a row opens. The list is matched on this, never on a row's position. */
    public enum Action {
        SERVER, INVITE, FAMILY, LET_ASK, PLACES, NOTES,
        THIS_PHONE, COMMANDS, ACCESS_CONTROL,
        LOCATION_SOURCES,
        EXPORT, IMPORT,
        LANGUAGE, SETUP_GUIDE,
        LOGS, TROUBLESHOOTING,
    }

    /** The rows in order; true where a row begins a new group. */
    public static final List<Row> ORDER = Collections.unmodifiableList(Arrays.asList(
            new Row(Action.SERVER, R.string.Settings_FMDServer, true),
            new Row(Action.INVITE, R.string.invite_title, false),
            new Row(Action.FAMILY, R.string.Settings_Family, false),
            // A switch, not a way to a page (12-05: moved here from Sharing my place).
            new Row(Action.LET_ASK, R.string.family_let_ask, false),
            new Row(Action.PLACES, R.string.places_title, false),
            new Row(Action.NOTES, R.string.notes_title, false),
            new Row(Action.THIS_PHONE, R.string.Settings_This_Phone, true),
            new Row(Action.COMMANDS, R.string.Settings_FMDConfig, false),
            new Row(Action.ACCESS_CONTROL, R.string.Settings_Access_Control, false),
            new Row(Action.LOCATION_SOURCES, R.string.Settings_OpenCellId, true),
            new Row(Action.EXPORT, R.string.Settings_Export, true),
            new Row(Action.IMPORT, R.string.Settings_Import, false),
            new Row(Action.LANGUAGE, R.string.Settings_Appearance, true),
            new Row(Action.SETUP_GUIDE, R.string.Settings_Setup_Guide, false),
            new Row(Action.LOGS, R.string.Settings_Logs, true),
            new Row(Action.TROUBLESHOOTING, R.string.Settings_Debugging, false)
    ));

    public static final class Row {
        public final Action action;
        @StringRes public final int label;
        public final boolean startsGroup;

        Row(Action action, @StringRes int label, boolean startsGroup) {
            this.action = action;
            this.label = label;
            this.startsGroup = startsGroup;
        }
    }

    /** The rows this build shows: Troubleshooting is for debug builds only. */
    public static List<Row> rows(boolean debug) {
        List<Row> rows = new ArrayList<>();
        for (Row r : ORDER) {
            if (r.action == Action.TROUBLESHOOTING && !debug) continue;
            rows.add(r);
        }
        return rows;
    }

    final String string;
    public final Action action;
    final boolean startsGroup;

    /** [startsGroup]: space above this row (never on the first row drawn). */
    SettingsEntry(Context context, Row row, boolean startsGroup) {
        this.string = context.getString(row.label);
        this.action = row.action;
        this.startsGroup = startsGroup;
    }

    public String label() { return string; }

    /** True for the row that is an on/off switch rather than a way to another page. */
    public boolean isSwitch() { return action == Action.LET_ASK; }

    /** True where this row begins a group (never the first row): it gets space above it. */
    public boolean startsGroup() { return startsGroup; }

    public static List<SettingsEntry> getSettingsEntries(Context context) {
        return getSettingsEntries(context, true);
    }

    /**
     * The rows to draw. Inside This phone (its Settings tab) its own row is left out: it would
     * open the screen it is on. The row after it then begins the group in its place.
     */
    public static List<SettingsEntry> getSettingsEntries(Context context, boolean withThisPhone) {
        List<SettingsEntry> entries = new ArrayList<>();
        boolean carry = false;
        for (Row r : rows(BuildConfig.DEBUG)) {
            // Inviting needs a server account; without one the row is not shown.
            if (r.action == Action.INVITE
                    && !com.wanderwildwood.ibasho.data.SettingsRepository.Companion.getInstance(context).serverAccountExists()) {
                continue;
            }
            // Asking needs family sharing: a server account on the current protocol.
            if (r.action == Action.LET_ASK
                    && !com.wanderwildwood.ibasho.family.FamilyRepository.Companion.getInstance(context).isAvailable()) {
                continue;
            }
            if (r.action == Action.THIS_PHONE && !withThisPhone) {
                carry = r.startsGroup;
                continue;
            }
            boolean starts = (r.startsGroup || carry) && !entries.isEmpty();
            carry = false;
            entries.add(new SettingsEntry(context, r, starts));
        }
        return entries;
    }
}
