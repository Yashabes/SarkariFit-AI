package com.sarkarifit.ai.rag.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.rag.RagSettings;
import com.sarkarifit.ai.rag.provider.RagProvider;
import com.sarkarifit.ai.rag.repository.RagSourceRepository;
import com.sarkarifit.ai.rag.repository.RagSourceRepository.Source;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RagIndexer {

    private final RagSourceRepository repository;
    private final RagChunker chunker;
    private final ObjectMapper mapper;
    private final String indexKey;

    RagIndexer(RagSourceRepository repository, RagChunker chunker, ObjectMapper mapper, RagSettings settings) {
        this.repository = repository;
        this.chunker = chunker;
        this.mapper = mapper;
        this.indexKey = "v1:" + RagSettings.EMBEDDING_MODEL + ":" + settings.chunkTokens() + ":" + settings.overlapTokens();
    }

    String indexKey() {
        return indexKey;
    }

    @Transactional(timeout = 35)
    public void ensureIndexed(UUID owner, Source source, RagProvider provider) {
        if (repository.findIndex(source, indexKey).isPresent()) {
            return;
        }
        if (!repository.tryIndexLock(source, indexKey)) {
            throw ChatFailure.unavailable("The document index is being prepared. Retry shortly.");
        }
        if (repository.findIndex(source, indexKey).isPresent()) {
            return;
        }
        boolean privatePdf = source.review() == null;
        var passages = privatePdf ? repository.privatePages(owner, source.documentId()) : chunker.reviewedPassages(source.review());
        var chunks = chunker.split(passages, privatePdf);
        var distinct = new LinkedHashMap<String, String>();
        var input = chunks.stream().map(p -> p.section() + "\n" + p.excerpt()).toList();
        input.forEach(text -> distinct.putIfAbsent(text, ""));
        if (!privatePdf) distinct.putAll(repository.reusableOfficialVectors(source.postId(), indexKey, List.copyOf(distinct.keySet())));
        var missing = distinct.entrySet().stream().filter(entry -> entry.getValue().isEmpty())
                .map(java.util.Map.Entry::getKey).toList();
        if (!missing.isEmpty()) {
            var vectors = embeddings(provider, missing);
            for (int i = 0; i < missing.size(); i++) distinct.put(missing.get(i), vectors.get(i));
        }
        UUID index = repository.insertIndex(source, indexKey);
        var rows = new ArrayList<IndexedChunk>();
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);
            rows.add(new IndexedChunk(i + 1, chunk.page(), chunk.section(), chunk.excerpt(), distinct.get(input.get(i))));
        }
        if (!rows.isEmpty()) {
            try {
                repository.insertChunks(index, mapper.writeValueAsString(rows));
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("Chat index could not be serialized.");
            }
        }
    }

    static List<String> embeddings(RagProvider provider, List<String> input) {
        try {
            var vectors = provider.embed(input);
            if (vectors.size() != input.size()) {
                throw new IllegalStateException("Wrong embedding count.");
            }
            return vectors.stream().map(RagIndexer::vector).toList();
        } catch (RuntimeException failure) {
            throw ChatFailure.unavailable("The chat embedding provider is temporarily unavailable.");
        }
    }

    private static String vector(float[] vector) {
        if (vector.length != RagSettings.DIMENSIONS) {
            throw new IllegalStateException("Wrong embedding dimension.");
        }
        boolean nonZero = false;
        for (float value : vector) {
            if (!Float.isFinite(value)) {
                throw new IllegalStateException("Non-finite embedding.");
            }
            nonZero |= value != 0;
        }
        if (!nonZero) {
            throw new IllegalStateException("Empty embedding.");
        }
        return Arrays.toString(vector);
    }

    private record IndexedChunk(int ordinal, int page, String section, String excerpt, String vector) {}
}
