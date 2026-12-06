package com.modeltech.datamasteryhub.modules.course;

import com.modeltech.datamasteryhub.modules.course.service.TrackingInsights;
import com.modeltech.datamasteryhub.modules.course.service.TrackingInsights.Segment;
import com.modeltech.datamasteryhub.modules.course.service.TrackingInsights.Thresholds;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TrackingInsightsTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 12, 0);
    private static final Thresholds T = Thresholds.of(48, 7);

    private static Segment seg(boolean open, boolean started, boolean finished, LocalDateTime last) {
        return TrackingInsights.segment(open, started, finished, last, NOW, T);
    }

    @Test
    void accessNotOpenYet_isWaiting_whateverElse() {
        assertThat(seg(false, false, false, null)).isEqualTo(Segment.WAITING);
        assertThat(seg(false, true, false, NOW.minusDays(1))).isEqualTo(Segment.WAITING);
    }

    @Test
    void openButNothingTouched_isNotStarted_evenIfTheLearnerLoggedIn() {
        assertThat(seg(true, false, false, null)).isEqualTo(Segment.NOT_STARTED);
        assertThat(seg(true, false, false, NOW.minusHours(1))).isEqualTo(Segment.NOT_STARTED);
    }

    @Test
    void startedLearner_isClassifiedBySilence() {
        assertThat(seg(true, true, false, NOW.minusHours(2))).isEqualTo(Segment.ACTIVE);
        assertThat(seg(true, true, false, NOW.minusHours(48))).as("limite incluse").isEqualTo(Segment.ACTIVE);
        assertThat(seg(true, true, false, NOW.minusHours(49))).isEqualTo(Segment.SLOWING);
        assertThat(seg(true, true, false, NOW.minusDays(7))).as("limite incluse").isEqualTo(Segment.SLOWING);
        assertThat(seg(true, true, false, NOW.minusDays(8))).isEqualTo(Segment.DROPPED);
    }

    @Test
    void startedWithoutAnyKnownActivity_isDropped() {
        assertThat(seg(true, true, false, null)).isEqualTo(Segment.DROPPED);
    }

    @Test
    void finishedLearner_isCompleted_evenWhenSilent() {
        assertThat(seg(true, true, true, NOW.minusDays(30))).isEqualTo(Segment.COMPLETED);
    }

    @Test
    void thresholdsAreClampedToAtLeastOne() {
        Thresholds t = Thresholds.of(0, -3);
        assertThat(t.active().toHours()).isEqualTo(1);
        assertThat(t.slowing().toDays()).isEqualTo(1);
    }

    @Test
    void latest_ignoresMissingDates() {
        assertThat(TrackingInsights.latest(null, null)).isNull();
        assertThat(TrackingInsights.latest(NOW.minusDays(1), null, NOW)).isEqualTo(NOW);
    }

    @Test
    void average_isRoundedAndNullWithoutScores() {
        assertThat(TrackingInsights.average(Map.of())).isNull();
        assertThat(TrackingInsights.average(Map.of(UUID.randomUUID(), 70, UUID.randomUUID(), 85))).isEqualTo(78);
    }

    @Test
    void percent_handlesAnEmptyTotal() {
        assertThat(TrackingInsights.percent(1, 3)).isEqualTo(33);
        assertThat(TrackingInsights.percent(0, 0)).isZero();
    }
}
