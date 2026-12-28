package com.flashdrop.reviews.infrastructure.adapter.inbound.rest;

import com.flashdrop.reviews.application.port.outbound.ReviewRepositoryPort;
import com.flashdrop.reviews.domain.model.Review;
import com.flashdrop.reviews.domain.model.ReviewStatus;
import com.flashdrop.reviews.domain.valueobjects.Rating;
import com.flashdrop.reviews.domain.valueobjects.RatingTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ReviewStatsControllerTest {

    @Mock private ReviewRepositoryPort reviewRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ReviewStatsController(reviewRepository)).build();
    }

    @Test
    void getTrend_withPublishedReviews_returnsDistributionAndSeries() throws Exception {
        Review r1 = Review.persisted(1L, 100L, 10L, RatingTarget.TIENDA, 7L, Rating.of(5), "Great",
                ReviewStatus.PUBLICADO, OffsetDateTime.of(2026, 11, 15, 14, 0, 0, 0, ZoneOffset.UTC),
                OffsetDateTime.of(2026, 11, 15, 14, 0, 0, 0, ZoneOffset.UTC));
        Review r2 = Review.persisted(2L, 101L, 11L, RatingTarget.TIENDA, 7L, Rating.of(3), "Ok",
                ReviewStatus.PUBLICADO, OffsetDateTime.of(2026, 12, 2, 14, 0, 0, 0, ZoneOffset.UTC),
                OffsetDateTime.of(2026, 12, 2, 14, 0, 0, 0, ZoneOffset.UTC));
        when(reviewRepository.findPublishedByTargetBetween(eq(RatingTarget.TIENDA), eq(7L), any(), any()))
                .thenReturn(List.of(r1, r2));

        mockMvc.perform(get("/api/reviews/TIENDA/7/stats/trend")
                        .param("from", "2026-11-01T00:00:00Z")
                        .param("to", "2026-12-31T23:59:59Z")
                        .param("groupBy", "month")
                        .param("tz", "UTC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetType").value("TIENDA"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.average").value(4.0))
                .andExpect(jsonPath("$.distribution.5").value(1))
                .andExpect(jsonPath("$.distribution.3").value(1))
                .andExpect(jsonPath("$.series[0].period").value("2026-11"))
                .andExpect(jsonPath("$.series[0].average").value(5.0))
                .andExpect(jsonPath("$.series[1].period").value("2026-12"))
                .andExpect(jsonPath("$.series[1].average").value(3.0));
    }

    @Test
    void getTrend_withInvalidRangeOrGroupBy_returns400() throws Exception {
        mockMvc.perform(get("/api/reviews/TIENDA/7/stats/trend")
                        .param("from", "2026-12-31T00:00:00Z")
                        .param("to", "2026-12-01T00:00:00Z"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/reviews/TIENDA/7/stats/trend")
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-31T00:00:00Z")
                        .param("groupBy", "year"))
                .andExpect(status().isBadRequest());
    }
}
