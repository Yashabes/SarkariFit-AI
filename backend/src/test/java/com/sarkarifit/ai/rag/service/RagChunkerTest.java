package com.sarkarifit.ai.rag.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.EncodingType;
import com.sarkarifit.ai.rag.RagSettings;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Passage;
import java.util.List;
import org.junit.jupiter.api.Test;

class RagChunkerTest {

    @Test
    void retainsPageAndSectionWithBoundedOverlappingMultilingualChunks() {
        String text = "SYLLABUS\n" + "सामान्य अध्ययन और गणित का पाठ्यक्रम। 😀 ".repeat(130) + "समाप्त।";
        var chunker = new RagChunker(new RagSettings(128, 24, 0.35, 8), new ObjectMapper());
        var chunks = chunker.split(List.of(new Passage(12, "Page 12", text)), true);
        var encoding = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);
        assertThat(chunks).hasSizeGreaterThan(2).allSatisfy(chunk -> {
            assertThat(chunk.page()).isEqualTo(12);
            assertThat(chunk.section()).isEqualTo("SYLLABUS");
            assertThat(text).contains(chunk.excerpt());
            assertThat(encoding.countTokensOrdinary(chunk.excerpt())).isLessThanOrEqualTo(128);
        });
        assertThat(chunks.getLast().excerpt()).endsWith("समाप्त।");
        String following = chunks.get(1).excerpt();
        assertThat(following.length()).isGreaterThan(15);
        assertThat(chunks.getFirst().excerpt()).contains(following.substring(0, 15));
    }
}
