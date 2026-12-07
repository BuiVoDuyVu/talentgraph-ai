package com.talentgraph.ai.resumes.extraction;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.ApiException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class ExtractionReadService {

    private final ExtractionRepository repository;
    private final ObjectMapper mapper;

    ExtractionReadService(ExtractionRepository repository, ObjectMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ExtractionView read(UUID account, UUID resume) {
        if (!repository.hasLiveProfile(account)) throw new ApiException(INVALID_STATE, null);
        var row = repository.findOwned(account, resume).orElseThrow(() -> new ApiException(NOT_FOUND, null));
        if ("PENDING".equals(row.state()) || "PROCESSING".equals(row.state())) throw new ApiException(
            EXTRACTION_PENDING,
            null
        );
        if (!"COMPLETED".equals(row.state()) || row.payload() == null) throw new ApiException(
            INVALID_STATE,
            null
        );
        try {
            return mapper.readValue(row.payload(), ExtractionView.class);
        } catch (JsonProcessingException invalid) {
            throw new ApiException(INVALID_STATE, null);
        }
    }
}
