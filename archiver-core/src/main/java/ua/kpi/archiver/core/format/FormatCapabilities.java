package ua.kpi.archiver.core.format;

public record FormatCapabilities(
        boolean create,
        boolean modify,
        boolean extract,
        boolean test,
        boolean editComment,
        boolean editDates,
        boolean split) {

    public static FormatCapabilities readOnly() {
        return new FormatCapabilities(false, false, true, true, false, false, false);
    }

    public static FormatCapabilities unavailable() {
        return new FormatCapabilities(false, false, false, false, false, false, false);
    }
}
