package com.flashdrop.reviews.infrastructure.adapter.inbound.rest;

import com.flashdrop.reviews.application.port.outbound.ReviewRepositoryPort;
import com.flashdrop.reviews.domain.model.Review;
import com.flashdrop.reviews.domain.valueobjects.RatingTarget;
import com.flashdrop.reviews.infrastructure.adapter.inbound.rest.dto.TargetRatingTrendResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Time-series rating trend endpoint built on existing {@code internal.reviews} records.
 */
@RestController
@RequestMapping("/api/reviews")
public class ReviewStatsController {

    private static final int MAX_WINDOW_DAYS = 365;
    private static final String DEFAULT_TIMEZONE = "America/Santiago";
    private static final Set<String> VALID_GROUP_BY = Set.of("day", "week", "month");
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private final ReviewRepositoryPort reviewRepository;

    public ReviewStatsController(ReviewRepositoryPort reviewRepository) {
        this.reviewRepository = reviewRepository;
    }

    @GetMapping("/{targetType}/{targetId}/stats/trend")
    public TargetRatingTrendResponse getTrend(
            @PathVariable String targetType,
            @PathVariable Long targetId,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(value = "groupBy", defaultValue = "month") String rawGroupBy,
            @RequestParam(value = "tz", defaultValue = DEFAULT_TIMEZONE) String rawTimezone) {
        RatingTarget target = RatingTarget.fromValue(targetType);
        if (from == null || to == null || !from.isBefore(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must be strictly before 'to'");
        }
        if (Duration.between(from, to).compareTo(Duration.ofDays(MAX_WINDOW_DAYS)) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Date range cannot exceed " + MAX_WINDOW_DAYS + " days");
        }
        String groupBy = parseGroupBy(rawGroupBy);
        ZoneId zoneId = parseZoneId(rawTimezone);

        List<Review> reviews = reviewRepository.findPublishedByTargetBetween(target, targetId, from, to);

        Map<String, Long> distribution = new LinkedHashMap<>();
        for (int rating = 1; rating <= 5; rating++) {
            distribution.put(String.valueOf(rating), 0L);
        }

        long totalCount = 0;
        long totalSum = 0;
        Map<String, BucketAccumulator> buckets = new TreeMap<>();

        for (Review review : reviews) {
            int rating = review.getRating().value();
            totalCount++;
            totalSum += rating;
            distribution.merge(String.valueOf(rating), 1L, Long::sum);

            String period = formatPeriod(review.getCreatedAt(), groupBy, zoneId);
            buckets.computeIfAbsent(period, k -> new BucketAccumulator()).add(rating);
        }

        double overallAvg = totalCount > 0 ? roundTwoDecimals((double) totalSum / totalCount) : 0.0;
        List<TargetRatingTrendResponse.PeriodPoint> series = buckets.entrySet().stream()
                .map(e -> new TargetRatingTrendResponse.PeriodPoint(
                        e.getKey(),
                        e.getValue().count,
                        roundTwoDecimals(e.getValue().average())))
                .toList();

        return new TargetRatingTrendResponse(
                target.name(),
                targetId,
                from,
                to,
                groupBy,
                zoneId.getId(),
                overallAvg,
                totalCount,
                distribution,
                series);
    }

    private static String parseGroupBy(String rawGroupBy) {
        String normalized = rawGroupBy == null || rawGroupBy.isBlank()
                ? "month"
                : rawGroupBy.trim().toLowerCase(Locale.ROOT);
        if (!VALID_GROUP_BY.contains(normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid groupBy: " + rawGroupBy + ". Valid values: day, week, month");
        }
        return normalized;
    }

    private static ZoneId parseZoneId(String rawTimezone) {
        if (rawTimezone == null || rawTimezone.isBlank()) {
            return ZoneId.of(DEFAULT_TIMEZONE);
        }
        try {
            return ZoneId.of(rawTimezone.trim());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid timezone: " + rawTimezone);
        }
    }

    private static String formatPeriod(OffsetDateTime timestamp, String groupBy, ZoneId zoneId) {
        if (timestamp == null) {
            return "unknown";
        }
        var date = timestamp.atZoneSameInstant(zoneId).toLocalDate();
        return switch (groupBy) {
            case "week" -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).format(DAY_FMT);
            case "month" -> date.format(MONTH_FMT);
            default -> date.format(DAY_FMT);
        };
    }

    private static double roundTwoDecimals(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static final class BucketAccumulator {
        private long count;
        private long sum;

        void add(int rating) {
            count++;
            sum += rating;
        }

        double average() {
            return count == 0 ? 0.0 : (double) sum / count;
        }
    }
}
