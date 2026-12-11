package com.sarkarifit.discovery.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sarkarifit.discovery.model.Discovery.Candidate;
import com.sarkarifit.discovery.model.Discovery.Kind;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RrbChandigarhAdapterTest {

    private final RrbChandigarhAdapter adapter = new RrbChandigarhAdapter();

    @Test
    void parsesOnlyRelevantOfficialPdfLinksFromSyntheticListing() throws Exception {
        try (var fixture = getClass().getResourceAsStream("/discovery/rrb-chandigarh-synthetic.html")) {
            var notices = adapter.discover(fixture.readAllBytes(), adapter.listing());
            assertThat(notices).extracting(Candidate::kind).containsExactly(Kind.AMENDMENT, Kind.NOTICE);
            assertThat(notices.getFirst().date()).isEqualTo(LocalDate.of(2026, 6, 1));
            assertThat(notices.getLast().identifier()).isEqualTo("01/2026");
            assertThat(notices.getLast().url().toASCIIString())
                    .isEqualTo("https://www.rrbcdg.gov.in/uploads/2026/01/main%20notice.pdf");
        }
    }

    @Test
    void reportsAnUnrecognizedListingInsteadOfSuccessOnAnHtmlChallenge() {
        byte[] challenge = "<html><title>Please verify you are human</title></html>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> adapter.discover(challenge, adapter.listing()))
                .isInstanceOf(DiscoveryFailure.class).hasMessage("LISTING_UNRECOGNIZED");
    }
}
