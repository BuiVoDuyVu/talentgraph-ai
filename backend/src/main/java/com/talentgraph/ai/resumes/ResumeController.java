package com.talentgraph.ai.resumes;

import static com.talentgraph.ai.shared.api.ApiErrorCode.INVALID_REQUEST;
import static com.talentgraph.ai.shared.api.ApiErrorCode.OVERSIZED;
import static com.talentgraph.ai.shared.api.ApiErrorCode.UNSUPPORTED_MEDIA;
import static com.talentgraph.ai.shared.api.ContractValidation.requireOnlyQueryParams;

import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.resumes.ResumeModels.ProcessingView;
import com.talentgraph.ai.resumes.ResumeModels.ResumeView;
import com.talentgraph.ai.resumes.ResumeModels.ScreeningView;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/**
 * Candidate-scoped resume upload and status routes (TG-006).
 * With spring.servlet.multipart.resolve-lazily=true, validates headers/Content-Length and acquires
 * the bounded Semaphore slot BEFORE triggering multipart parsing or temp disk spills (HIGH-3).
 * Strictly exposes zero raw-file download endpoints for any role (A2).
 */
@RestController
@RequestMapping("/api/v1")
class ResumeController {
    private static final Set<String> PAGE_PARAMS = Set.of("cursor", "limit");
    private static final Set<String> ALLOWED_UPLOAD_FIELDS = Set.of("syntheticFixture");
    private static final Set<String> ALLOWED_UPLOAD_FILES = Set.of("file");
    private static final long MULTIPART_ENVELOPE_OVERHEAD_BYTES = 1_048_576L;

    private final ResumeService resumes;
    private final ScreeningService screening;
    private final StorageProperties storageProps;

    ResumeController(ResumeService resumes, ScreeningService screening, StorageProperties storageProps) {
        this.resumes = resumes;
        this.screening = screening;
        this.storageProps = storageProps;
    }

    @PostMapping("/resumes")
    ResponseEntity<ResumeView> uploadResume(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String rawIdempotencyKey) {
        String contentType = request.getContentType();
        if (contentType == null || !contentType.split(";", 2)[0].strip().toLowerCase(Locale.ROOT)
                .equals("multipart/form-data")) {
            throw new ApiException(UNSUPPORTED_MEDIA, null);
        }
        if (request.getQueryString() != null && !request.getQueryString().isBlank()) {
            throw new ApiException(INVALID_REQUEST, null);
        }
        UUID requestKey = parseIdempotencyHeader(rawIdempotencyKey);
        long contentLength = request.getContentLengthLong();
        if (contentLength > storageProps.maxUploadBytes() + MULTIPART_ENVELOPE_OVERHEAD_BYTES) {
            throw new ApiException(OVERSIZED, null);
        }

        // Acquire bounded concurrency slot BEFORE lazy multipart parsing touches disk or heap (HIGH-3).
        resumes.acquireUploadSlot();
        try {
            if (!(request instanceof MultipartHttpServletRequest multipart)) {
                throw new ApiException(INVALID_REQUEST, null);
            }
            for (String paramName : multipart.getParameterMap().keySet()) {
                String[] values = multipart.getParameterMap().get(paramName);
                if (!ALLOWED_UPLOAD_FIELDS.contains(paramName) || values == null || values.length != 1) {
                    throw new ApiException(INVALID_REQUEST, null);
                }
            }
            for (String fileField : multipart.getMultiFileMap().keySet()) {
                var files = multipart.getMultiFileMap().get(fileField);
                if (!ALLOWED_UPLOAD_FILES.contains(fileField) || files == null || files.size() != 1) {
                    throw new ApiException(INVALID_REQUEST, null);
                }
            }
            String syntheticRaw = multipart.getParameter("syntheticFixture");
            if (!"true".equals(syntheticRaw)) {
                throw ApiException.invalidField("syntheticFixture");
            }
            MultipartFile file = multipart.getFile("file");
            if (file == null) {
                throw ApiException.invalidField("file");
            }

            var outcome = resumes.uploadResumeWithSlotHeld(principal, requestKey, file);
            return ResponseEntity.status(outcome.created() ? HttpStatus.ACCEPTED : HttpStatus.OK)
                    .cacheControl(CacheControl.noStore())
                    .body(outcome.resume());
        } finally {
            resumes.releaseUploadSlot();
        }
    }

    @GetMapping("/resumes")
    ResponseEntity<PageResponse<ResumeView>> listResumes(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        requireOnlyQueryParams(request, PAGE_PARAMS);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(resumes.listResumes(principal, cursor, limit));
    }

    @GetMapping("/resumes/{resumeId}")
    ResponseEntity<ResumeView> getResume(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID resumeId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(resumes.getResume(principal, resumeId));
    }

    @GetMapping("/resumes/{resumeId}/screening")
    ResponseEntity<ScreeningView> getResumeScreening(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID resumeId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(screening.getCandidateScreening(principal, resumeId));
    }

    @GetMapping("/processing-jobs/{jobId}")
    ResponseEntity<ProcessingView> getProcessingJob(
            HttpServletRequest request,
            @RequestAttribute("authenticatedPrincipal") AuthenticatedPrincipal principal,
            @PathVariable UUID jobId) {
        requireOnlyQueryParams(request, Set.of());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(resumes.getProcessingJob(principal, jobId));
    }

    private static UUID parseIdempotencyHeader(String raw) {
        if (raw == null) {
            throw new ApiException(INVALID_REQUEST, null);
        }
        try {
            UUID parsed = UUID.fromString(raw);
            if (!parsed.toString().equalsIgnoreCase(raw)) {
                throw new ApiException(INVALID_REQUEST, null);
            }
            return parsed;
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(INVALID_REQUEST, null);
        }
    }
}
