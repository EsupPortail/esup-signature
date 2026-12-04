package org.esupportail.esupsignature.dto.page.user.signbook;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

public class SignBookDateFilters {

    private static final LocalDate EARLIEST_DAY = LocalDate.of(1, 1, 1);
    private static final LocalDate LATEST_DAY = LocalDate.of(9999, 12, 31);
    private static final LocalTime LAST_MICROSECOND = LocalTime.of(23, 59, 59, 999_999_000);

    public static final SignBookDateFilters NONE = new SignBookDateFilters(Bounds.NONE, Bounds.NONE, Bounds.NONE);

    private final Bounds ended;
    private final Bounds updated;
    private final Bounds deleted;

    private SignBookDateFilters(Bounds ended, Bounds updated, Bounds deleted) {
        this.ended = ended;
        this.updated = updated;
        this.deleted = deleted;
    }

    public static SignBookDateFilters fromRequest(Map<String, String> requestParams) {
        Bounds ended = bounds(requestParams.get("endDateFilter"), requestParams.get("endDateOperator"));
        Bounds updated = bounds(requestParams.get("updateDateFilter"), requestParams.get("updateDateOperator"));
        Bounds deleted = bounds(requestParams.get("deleteDateFilter"), requestParams.get("deleteDateOperator"));
        if (ended == Bounds.NONE && updated == Bounds.NONE && deleted == Bounds.NONE) {
            return NONE;
        }
        return new SignBookDateFilters(ended, updated, deleted);
    }

    public boolean isEndedInactive() {
        return ended == Bounds.NONE;
    }

    public Timestamp getEndedStart() {
        return ended.start;
    }

    public Timestamp getEndedEnd() {
        return ended.end;
    }

    public boolean isUpdatedInactive() {
        return updated == Bounds.NONE;
    }

    public Timestamp getUpdatedStart() {
        return updated.start;
    }

    public Timestamp getUpdatedEnd() {
        return updated.end;
    }

    public boolean isDeletedInactive() {
        return deleted == Bounds.NONE;
    }

    public Timestamp getDeletedStart() {
        return deleted.start;
    }

    public Timestamp getDeletedEnd() {
        return deleted.end;
    }

    private static Bounds bounds(String value, String operator) {
        if (value == null || value.isEmpty()) {
            return Bounds.NONE;
        }
        try {
            LocalDate day = LocalDate.parse(value);
            if (day.isBefore(EARLIEST_DAY) || day.isAfter(LATEST_DAY)) {
                return Bounds.NONE;
            }
            if ("before".equals(operator)) {
                return new Bounds(EARLIEST_DAY.atStartOfDay(), day.atStartOfDay().minusNanos(1_000));
            }
            if ("after".equals(operator)) {
                return new Bounds(day.plusDays(1).atStartOfDay(), LATEST_DAY.atTime(LAST_MICROSECOND));
            }
            return new Bounds(day.atStartOfDay(), day.atTime(LAST_MICROSECOND));
        } catch (DateTimeParseException e) {
            return Bounds.NONE;
        }
    }

    private static class Bounds {
        private static final Bounds NONE = new Bounds(EARLIEST_DAY.atStartOfDay(), LATEST_DAY.atTime(LAST_MICROSECOND));

        private final Timestamp start;
        private final Timestamp end;

        private Bounds(LocalDateTime start, LocalDateTime end) {
            this.start = Timestamp.valueOf(start);
            this.end = Timestamp.valueOf(end);
        }
    }
}
