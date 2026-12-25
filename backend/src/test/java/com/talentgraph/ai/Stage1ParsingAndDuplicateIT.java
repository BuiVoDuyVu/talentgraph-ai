package com.talentgraph.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.talentgraph.ai.resumes.UploadContentValidator;
import com.talentgraph.ai.resumes.parsing.Stage1CvQualityGate;
import com.talentgraph.ai.resumes.parsing.Stage1ScreeningEvaluator;
import com.talentgraph.ai.resumes.parsing.TextNormalizer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.sql.Array;
import java.sql.Connection;
import java.util.HexFormat;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@Tag("postgres-it")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "app.processing.scheduler-enabled=false",
        "app.cleanup.scheduler-enabled=false",
        "app.storage.reaper-enabled=false",
    }
)
@ActiveProfiles("postgres-it")
@ContextConfiguration(initializers = PostgresSchemaAndFlywayIT.TestDatabaseOnly.class)
class Stage1ParsingAndDuplicateIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Stage1ScreeningEvaluator evaluator;

    private final String prefix = "tg24-" + UUID.randomUUID().toString().substring(0, 8) + "-";

    @BeforeEach
    void setUp() {
        cleanup();
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    private void cleanup() {
        String pattern = prefix + "%";
        jdbc.update(
            """
            DELETE FROM cv_screening_result WHERE profile_id IN (
                SELECT p.id FROM profile p JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        jdbc.update(
            """
            DELETE FROM processing_job WHERE resume_id IN (
                SELECT r.id FROM resume r JOIN profile p ON p.id = r.profile_id
                JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        jdbc.update(
            """
            DELETE FROM resume WHERE profile_id IN (
                SELECT p.id FROM profile p JOIN account a ON a.id = p.account_id WHERE a.login LIKE ?)
            """,
            pattern
        );
        jdbc.update(
            "DELETE FROM profile WHERE account_id IN (SELECT id FROM account WHERE login LIKE ?)",
            pattern
        );
        jdbc.update("DELETE FROM account WHERE login LIKE ?", pattern);
    }

    @Test
    void enforcesOwnerScopedExactAndNearDuplicatesWhilePreventingCrossOwnerDisclosure() throws Exception {
        UUID profileA = createCandidateProfile("cand-a");
        UUID profileB = createCandidateProfile("cand-b");

        String baseResumeText =
            "Software Engineer Intern. Skills: Java 21, Spring Boot, PostgreSQL, Docker, React, TypeScript. " +
            "Experience: Built REST APIs with Flyway migrations, Spring Security, and unit tests. " +
            "Education: Bachelor of Computer Science, GPA 3.7, Expected Graduation 2026.";
        byte[] pdfV1 = buildSingleLinePdf(baseResumeText);
        String digestV1 = sha256Hex(pdfV1);

        // 1. Candidate A first upload -> VALID, persisted to cv_screening_result under talentgraph_app
        var r1 = insertResumeAndJob(profileA, digestV1, UploadContentValidator.MEDIA_PDF, pdfV1.length);
        var eval1 = evaluator.evaluateBytes(
            profileA,
            r1.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            digestV1,
            pdfV1
        );
        assertThat(eval1.decision().screeningStatus()).isEqualTo("VALID");
        assertThat(eval1.decision().stage2Eligible()).isTrue();
        assertThat(eval1.decision().duplicateOfResumeId()).isNull();
        persistDecision(r1.jobId(), profileA, r1.resumeId(), eval1.decision());

        // 2. Candidate A uploads exact same PDF bytes again -> DUPLICATE (EXACT_BINARY_DUPLICATE)
        var r2 = insertResumeAndJob(profileA, digestV1, UploadContentValidator.MEDIA_PDF, pdfV1.length);
        var eval2 = evaluator.evaluateBytes(
            profileA,
            r2.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            digestV1,
            pdfV1
        );
        assertThat(eval2.decision().screeningStatus()).isEqualTo("DUPLICATE");
        assertThat(eval2.decision().reasonCodes()).containsExactly("EXACT_BINARY_DUPLICATE");
        assertThat(eval2.decision().stage2Eligible()).isFalse();
        assertThat(eval2.decision().duplicateOfResumeId()).isEqualTo(r1.resumeId());
        persistDecision(r2.jobId(), profileA, r2.resumeId(), eval2.decision());

        // 3. Candidate A uploads a DOCX with identical normalized text (different binary digest!) -> DUPLICATE (EXACT_NORMALIZED_TEXT_DUPLICATE)
        byte[] docxSameText = buildDocx(baseResumeText);
        String digestDocx = sha256Hex(docxSameText);
        assertThat(digestDocx).isNotEqualTo(digestV1);
        var r3 = insertResumeAndJob(
            profileA,
            digestDocx,
            UploadContentValidator.MEDIA_DOCX,
            docxSameText.length
        );
        var eval3 = evaluator.evaluateBytes(
            profileA,
            r3.resumeId(),
            UploadContentValidator.MEDIA_DOCX,
            digestDocx,
            docxSameText
        );
        assertThat(eval3.decision().screeningStatus()).isEqualTo("DUPLICATE");
        assertThat(eval3.decision().reasonCodes()).containsExactly("EXACT_NORMALIZED_TEXT_DUPLICATE");
        assertThat(eval3.decision().duplicateOfResumeId()).isEqualTo(r1.resumeId());
        assertThat(eval3.decision().stage2Eligible()).isFalse();
        persistDecision(r3.jobId(), profileA, r3.resumeId(), eval3.decision());

        // 4. Candidate A uploads a revised PDF (minor GPA edit -> near-duplicate revision) -> VALID + NEAR_DUPLICATE_REVISION
        byte[] pdfRevised = buildSingleLinePdf(baseResumeText.replace("GPA 3.7", "GPA 3.8"));
        String digestRev = sha256Hex(pdfRevised);
        var r4 = insertResumeAndJob(profileA, digestRev, UploadContentValidator.MEDIA_PDF, pdfRevised.length);
        var eval4 = evaluator.evaluateBytes(
            profileA,
            r4.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            digestRev,
            pdfRevised
        );
        assertThat(eval4.decision().screeningStatus()).isEqualTo("VALID");
        assertThat(eval4.decision().stage2Eligible()).isTrue();
        assertThat(eval4.decision().reasonCodes()).contains(
            "LEGITIMATE_RESUME_VERIFIED",
            "NEAR_DUPLICATE_REVISION"
        );
        assertThat(eval4.decision().duplicateOfResumeId()).isEqualTo(r1.resumeId());
        persistDecision(r4.jobId(), profileA, r4.resumeId(), eval4.decision());

        // 5. CRITICAL PRIVACY INVARIANT (ADR-016): Candidate B uploads EXACT SAME PDF bytes as Candidate A!
        // Must NEVER be marked DUPLICATE and MUST NOT disclose r1 via duplicateOfResumeId!
        var rB = insertResumeAndJob(profileB, digestV1, UploadContentValidator.MEDIA_PDF, pdfV1.length);
        var evalB = evaluator.evaluateBytes(
            profileB,
            rB.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            digestV1,
            pdfV1
        );
        assertThat(evalB.decision().screeningStatus()).isEqualTo("VALID");
        assertThat(evalB.decision().stage2Eligible()).isTrue();
        assertThat(evalB.decision().duplicateOfResumeId()).isNull();
        assertThat(evalB.decision().reasonCodes()).containsExactly("LEGITIMATE_RESUME_VERIFIED");
        persistDecision(rB.jobId(), profileB, rB.resumeId(), evalB.decision());

        // 6. Curated scan-only PDF persists cleanly as INVALID_FILE / SCAN_ONLY_UNSUPPORTED
        byte[] scanOnly = new ClassPathResource(
            "fixtures/synthetic/synthetic-candidate-scan-only.pdf"
        ).getContentAsByteArray();
        String scanDigest = sha256Hex(scanOnly);
        var rScan = insertResumeAndJob(
            profileB,
            scanDigest,
            UploadContentValidator.MEDIA_PDF,
            scanOnly.length
        );
        var evalScan = evaluator.evaluateBytes(
            profileB,
            rScan.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            scanDigest,
            scanOnly
        );
        assertThat(evalScan.decision().screeningStatus()).isEqualTo("INVALID_FILE");
        assertThat(evalScan.decision().reasonCodes()).containsExactly("SCAN_ONLY_UNSUPPORTED");
        assertThat(evalScan.decision().stage2Eligible()).isFalse();
        persistDecision(rScan.jobId(), profileB, rScan.resumeId(), evalScan.decision());

        // Verify persisted DB counts under talentgraph_app
        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM cv_screening_result WHERE profile_id = ? AND screening_status = 'DUPLICATE'",
                Integer.class,
                profileA
            )
        ).isEqualTo(2);
        assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM cv_screening_result WHERE profile_id = ? AND duplicate_of_resume_id IS NOT NULL",
                Integer.class,
                profileB
            )
        ).isZero();

        // 7. MEDIUM-3 regression: Multi-version reprocessing where v1=VALID is superseded by v2=NEEDS_REVIEW
        // must NOT trigger DUPLICATE, and revoked prior resumes must also be excluded!
        UUID profileC = createCandidateProfile("cand-c");
        var rC1 = insertResumeAndJob(profileC, digestV1, UploadContentValidator.MEDIA_PDF, pdfV1.length);
        var evalC1 = evaluator.evaluateBytes(
            profileC,
            rC1.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            digestV1,
            pdfV1
        );
        assertThat(evalC1.decision().screeningStatus()).isEqualTo("VALID");
        persistDecision(rC1.jobId(), profileC, rC1.resumeId(), evalC1.decision());

        // Supersede rC1's v1 VALID with v2 NEEDS_REVIEW -> latest version is no longer VALID!
        UUID jobC1v2 = UUID.randomUUID();
        jdbc.update(
            """
            INSERT INTO processing_job(id, resume_id, processing_version, state, generation, attempts, lease_until)
            VALUES (?, ?, 2, 'PROCESSING', 1, 1, clock_timestamp() + INTERVAL '2 minutes')
            """,
            jobC1v2,
            rC1.resumeId()
        );
        jdbc.update(
            """
            INSERT INTO cv_screening_result(
                processing_job_id, profile_id, resume_id, screening_status, reason_codes,
                evidence_summary, confidence_level, rule_version, human_review_required, stage2_eligible,
                normalized_text_sha256, simhash64)
            VALUES (?, ?, ?, 'NEEDS_REVIEW', ARRAY['MULTILINGUAL_EDGE_CASE_REVIEW'],
                    'Superseded by v2 review.', 'LOW', 'stage1-v2.0.0', TRUE, FALSE, ?, ?)
            """,
            jobC1v2,
            profileC,
            rC1.resumeId(),
            evalC1.decision().normalizedTextSha256(),
            evalC1.decision().simhash64()
        );

        var rC2 = insertResumeAndJob(profileC, digestV1, UploadContentValidator.MEDIA_PDF, pdfV1.length);
        var evalC2 = evaluator.evaluateBytes(
            profileC,
            rC2.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            digestV1,
            pdfV1
        );
        assertThat(evalC2.decision().screeningStatus()).isEqualTo("VALID");
        assertThat(evalC2.decision().duplicateOfResumeId()).isNull();
        persistDecision(rC2.jobId(), profileC, rC2.resumeId(), evalC2.decision());

        // Revoke rC2 -> rC3 with identical bytes must NOT match revoked rC2!
        jdbc.update("UPDATE resume SET revoked_at = clock_timestamp() WHERE id = ?", rC2.resumeId());
        var rC3 = insertResumeAndJob(profileC, digestV1, UploadContentValidator.MEDIA_PDF, pdfV1.length);
        var evalC3 = evaluator.evaluateBytes(
            profileC,
            rC3.resumeId(),
            UploadContentValidator.MEDIA_PDF,
            digestV1,
            pdfV1
        );
        assertThat(evalC3.decision().screeningStatus()).isEqualTo("VALID");
        assertThat(evalC3.decision().duplicateOfResumeId()).isNull();
    }

    private UUID createCandidateProfile(String suffix) {
        UUID accountId = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO account(id, login, password_digest, role) VALUES (?, ?, 'fixture', 'CANDIDATE')",
            accountId,
            prefix + suffix
        );
        jdbc.update(
            "INSERT INTO profile(id, account_id, headline) VALUES (?, ?, 'Synthetic Intern')",
            profileId,
            accountId
        );
        return profileId;
    }

    private record ResumeAndJob(UUID resumeId, UUID jobId) {}

    private ResumeAndJob insertResumeAndJob(UUID profileId, String digest, String mediaType, int byteSize) {
        UUID resumeId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        jdbc.update(
            """
            INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, media_type, byte_size)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """,
            resumeId,
            profileId,
            UUID.randomUUID(),
            "obj-" + resumeId,
            digest,
            mediaType,
            byteSize
        );
        jdbc.update(
            """
            INSERT INTO processing_job(id, resume_id, processing_version, state, generation, attempts, lease_until)
            VALUES (?, ?, 1, 'PROCESSING', 1, 1, clock_timestamp() + INTERVAL '2 minutes')
            """,
            jobId,
            resumeId
        );
        return new ResumeAndJob(resumeId, jobId);
    }

    private void persistDecision(
        UUID jobId,
        UUID profileId,
        UUID resumeId,
        Stage1CvQualityGate.ScreeningDecision d
    ) {
        jdbc.execute((Connection conn) -> {
            Array reasonArr = conn.createArrayOf("text", d.reasonCodes().toArray(String[]::new));
            try (
                var ps = conn.prepareStatement(
                    """
                    INSERT INTO cv_screening_result(
                        processing_job_id, profile_id, resume_id, screening_status, reason_codes,
                        evidence_summary, quality_score, confidence_level, rule_version,
                        processing_duration_ms, retry_eligible, human_review_required, stage2_eligible,
                        normalized_text_sha256, simhash64, duplicate_of_resume_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """
                )
            ) {
                ps.setObject(1, jobId);
                ps.setObject(2, profileId);
                ps.setObject(3, resumeId);
                ps.setString(4, d.screeningStatus());
                ps.setArray(5, reasonArr);
                ps.setString(6, d.evidenceSummary());
                ps.setObject(7, d.qualityScore());
                ps.setString(8, d.confidenceLevel());
                ps.setString(9, d.ruleVersion());
                ps.setObject(10, d.processingDurationMs());
                ps.setBoolean(11, d.retryEligible());
                ps.setBoolean(12, d.humanReviewRequired());
                ps.setBoolean(13, d.stage2Eligible());
                ps.setString(14, d.normalizedTextSha256());
                ps.setObject(15, d.simhash64());
                ps.setObject(16, d.duplicateOfResumeId());
                ps.executeUpdate();
            }
            return null;
        });
    }

    private static byte[] buildSingleLinePdf(String text) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                cs.newLineAtOffset(30, 720);
                cs.showText(text);
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] buildDocx(String text) throws IOException {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.createParagraph().createRun().setText(TextNormalizer.normalize(text));
            doc.write(out);
            return out.toByteArray();
        }
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
