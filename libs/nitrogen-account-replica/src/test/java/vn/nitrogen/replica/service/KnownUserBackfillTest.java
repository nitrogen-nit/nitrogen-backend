package vn.nitrogen.replica.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class KnownUserBackfillTest {

    private static final LearnerAccountClient.Page EMPTY = new LearnerAccountClient.Page(List.of(), null);

    private final LearnerAccountClient learner = mock(LearnerAccountClient.class);

    @Test
    void failedRunIsRepeatedAtTheNextTickThenWaitsForTheInterval() {
        KnownUserBackfill backfill = backfill(Duration.ofHours(6));
        when(learner.page(any(), anyInt())).thenThrow(new LearnerUnavailableException("starting")).thenReturn(EMPTY);

        backfill.runWhenDue();
        backfill.runWhenDue();
        backfill.runWhenDue();

        verify(learner, times(2)).page(any(), anyInt());
    }

    @Test
    void runsAgainOnceTheIntervalHasPassed() {
        KnownUserBackfill backfill = backfill(Duration.ZERO);
        when(learner.page(any(), anyInt())).thenReturn(EMPTY);

        backfill.runWhenDue();
        backfill.runWhenDue();

        verify(learner, times(2)).page(any(), anyInt());
    }

    private KnownUserBackfill backfill(Duration interval) {
        return new KnownUserBackfill(learner, mock(KnownUserService.class), interval);
    }
}
