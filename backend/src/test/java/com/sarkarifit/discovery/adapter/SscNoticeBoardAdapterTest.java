package com.sarkarifit.discovery.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.discovery.model.Discovery.Candidate;
import com.sarkarifit.discovery.model.Discovery.Kind;
import com.sarkarifit.discovery.net.DiscoveryFailure;
import com.sarkarifit.discovery.net.OfficialUrls;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class SscNoticeBoardAdapterTest {

    private final SscNoticeBoardAdapter adapter = new SscNoticeBoardAdapter(new ObjectMapper());

    @Test
    void admitsOnlyPinnedPublicListingQueriesAndSingleOfficialPdfPaths() {
        assertThat(OfficialUrls.require(adapter.listing(), adapter, RecruitmentSourceAdapter.Resource.LISTING))
                .isEqualTo(adapter.listing());
        assertThatThrownBy(() -> OfficialUrls.require(URI.create(adapter.listing() + "&page=9"), adapter,
                RecruitmentSourceAdapter.Resource.LISTING)).isInstanceOf(DiscoveryFailure.class);
    }

    @Test
    void parsesRecruitmentNoticesAndAmendmentsWithoutInventingNoticeNumbers() {
        byte[] listing = """
                {"statusCode":"200","data":[
                  {"headline":"Notice of Synthetic Examination, 2026",
                   "attachments":[{"type":"application/pdf","path":"uploads/masterData/NoticeBoards/notice candidate.pdf"},
                                  {"type":"application/pdf","path":"uploads/masterData/NoticeBoards/../outside.pdf"}]},
                  {"headline":"Corrigendum to the Synthetic Examination",
                   "attachments":[{"type":"application/pdf","path":"uploads/masterData/NoticeBoards/correction.pdf"}]},
                  {"headline":"Uploading of tentative answer keys",
                   "attachments":[{"type":"application/pdf","path":"uploads/masterData/NoticeBoards/skip.pdf"}]}
                ]}
                """.getBytes(StandardCharsets.UTF_8);
        var result = adapter.discover(listing, adapter.listing());
        assertThat(result).extracting(Candidate::kind).containsExactly(Kind.NOTICE, Kind.AMENDMENT);
        assertThat(result.getFirst().url().toASCIIString())
                .isEqualTo("https://ssc.gov.in/api/attachment/uploads/masterData/NoticeBoards/notice%20candidate.pdf");
        assertThat(result.getFirst().identifier()).isNull();
    }
}
