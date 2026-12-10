package com.sarkarifit.recruitment;

import static org.assertj.core.api.Assertions.assertThat;

import com.sarkarifit.recruitment.entity.ApplicationStatus;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ApplicationStatusUnitTest {

    @Test
    void usesInclusiveDaysAndKeepsMissingDatesUnknownUntilAKnownBoundaryIsCrossed() {
        LocalDate today = LocalDate.of(2026, 12, 10);
        LocalDate yesterday = today.minusDays(1);
        LocalDate tomorrow = today.plusDays(1);

        assertThat(ApplicationStatus.at(today, today, today)).isEqualTo(ApplicationStatus.OPEN);
        assertThat(ApplicationStatus.at(tomorrow, null, today)).isEqualTo(ApplicationStatus.UPCOMING);
        assertThat(ApplicationStatus.at(null, yesterday, today)).isEqualTo(ApplicationStatus.CLOSED);
        assertThat(ApplicationStatus.at(yesterday, null, today)).isEqualTo(ApplicationStatus.UNKNOWN);
        assertThat(ApplicationStatus.at(null, tomorrow, today)).isEqualTo(ApplicationStatus.UNKNOWN);
        assertThat(ApplicationStatus.at(null, null, today)).isEqualTo(ApplicationStatus.UNKNOWN);
    }
}
