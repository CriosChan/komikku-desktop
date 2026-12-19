package android.text.format;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

/**
 * Desktop DateUtils (android.jar only has stubs): the constants and the relative time spans ("5 minutes ago"),
 * in English or French like the system locale, otherwise a localized date.
 */
public class DateUtils {
    public static final long SECOND_IN_MILLIS = 1000;
    public static final long MINUTE_IN_MILLIS = SECOND_IN_MILLIS * 60;
    public static final long HOUR_IN_MILLIS = MINUTE_IN_MILLIS * 60;
    public static final long DAY_IN_MILLIS = HOUR_IN_MILLIS * 24;
    public static final long WEEK_IN_MILLIS = DAY_IN_MILLIS * 7;
    public static final long YEAR_IN_MILLIS = WEEK_IN_MILLIS * 52;

    public static final int FORMAT_SHOW_TIME = 0x00001;
    public static final int FORMAT_SHOW_WEEKDAY = 0x00002;
    public static final int FORMAT_SHOW_YEAR = 0x00004;
    public static final int FORMAT_NO_YEAR = 0x00008;
    public static final int FORMAT_SHOW_DATE = 0x00010;
    public static final int FORMAT_NO_MONTH_DAY = 0x00020;
    public static final int FORMAT_NO_NOON = 0x00200;
    public static final int FORMAT_NO_MIDNIGHT = 0x00800;
    public static final int FORMAT_UTC = 0x02000;
    public static final int FORMAT_ABBREV_TIME = 0x04000;
    public static final int FORMAT_ABBREV_WEEKDAY = 0x08000;
    public static final int FORMAT_ABBREV_MONTH = 0x10000;
    public static final int FORMAT_NUMERIC_DATE = 0x20000;
    public static final int FORMAT_ABBREV_RELATIVE = 0x40000;
    public static final int FORMAT_ABBREV_ALL = 0x80000;

    public DateUtils() {
    }

    public static CharSequence getRelativeTimeSpanString(long startTime) {
        return getRelativeTimeSpanString(startTime, System.currentTimeMillis(), MINUTE_IN_MILLIS);
    }

    public static CharSequence getRelativeTimeSpanString(long time, long now, long minResolution) {
        return getRelativeTimeSpanString(time, now, minResolution, FORMAT_ABBREV_MONTH);
    }

    public static CharSequence getRelativeTimeSpanString(long time, long now, long minResolution, int flags) {
        boolean past = now >= time;
        long duration = Math.abs(now - time);
        long count;
        Unit unit;
        if (duration < MINUTE_IN_MILLIS && minResolution < MINUTE_IN_MILLIS) {
            count = duration / SECOND_IN_MILLIS;
            unit = Unit.SECOND;
        } else if (duration < HOUR_IN_MILLIS && minResolution < HOUR_IN_MILLIS) {
            count = Math.max(duration / MINUTE_IN_MILLIS, 0);
            unit = Unit.MINUTE;
        } else if (duration < DAY_IN_MILLIS && minResolution < DAY_IN_MILLIS) {
            count = duration / HOUR_IN_MILLIS;
            unit = Unit.HOUR;
        } else if (duration < WEEK_IN_MILLIS && minResolution < WEEK_IN_MILLIS) {
            count = Math.max(daysBetween(time, now), 1);
            unit = Unit.DAY;
        } else {
            DateTimeFormatter formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault());
            return formatter.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
        }
        return phrase(count, unit, past);
    }

    public static boolean isToday(long when) {
        return LocalDate.now().equals(Instant.ofEpochMilli(when).atZone(ZoneId.systemDefault()).toLocalDate());
    }

    public static String formatElapsedTime(long elapsedSeconds) {
        long hours = elapsedSeconds / 3600;
        long minutes = (elapsedSeconds % 3600) / 60;
        long seconds = elapsedSeconds % 60;
        return hours > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
            : String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private enum Unit { SECOND, MINUTE, HOUR, DAY }

    private static long daysBetween(long a, long b) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate da = Instant.ofEpochMilli(Math.min(a, b)).atZone(zone).toLocalDate();
        LocalDate db = Instant.ofEpochMilli(Math.max(a, b)).atZone(zone).toLocalDate();
        return da.until(db, java.time.temporal.ChronoUnit.DAYS);
    }

    private static String phrase(long count, Unit unit, boolean past) {
        boolean french = "fr".equals(Locale.getDefault().getLanguage());
        if (unit == Unit.DAY && count == 1) {
            if (french) return past ? "Hier" : "Demain";
            return past ? "Yesterday" : "Tomorrow";
        }
        String word;
        if (french) {
            switch (unit) {
                case SECOND: word = count > 1 ? "secondes" : "seconde"; break;
                case MINUTE: word = count > 1 ? "minutes" : "minute"; break;
                case HOUR: word = count > 1 ? "heures" : "heure"; break;
                default: word = count > 1 ? "jours" : "jour"; break;
            }
            return (past ? "Il y a " : "Dans ") + count + " " + word;
        }
        switch (unit) {
            case SECOND: word = count == 1 ? "second" : "seconds"; break;
            case MINUTE: word = count == 1 ? "minute" : "minutes"; break;
            case HOUR: word = count == 1 ? "hour" : "hours"; break;
            default: word = count == 1 ? "day" : "days"; break;
        }
        return past ? count + " " + word + " ago" : "In " + count + " " + word;
    }
}
