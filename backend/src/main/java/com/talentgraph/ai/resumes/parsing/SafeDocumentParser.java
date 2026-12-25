package com.talentgraph.ai.resumes.parsing;

import com.talentgraph.ai.resumes.UploadContentValidator;
import jakarta.annotation.PreDestroy;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.fontbox.FontBoxFont;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.OperatorName;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.CIDFontMapping;
import org.apache.pdfbox.pdmodel.font.FontMapper;
import org.apache.pdfbox.pdmodel.font.FontMappers;
import org.apache.pdfbox.pdmodel.font.FontMapping;
import org.apache.pdfbox.pdmodel.font.PDCIDSystemInfo;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFSDT;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;

/**
 * Safe bounded local Java parser for synthetic PDF and DOCX resumes (FR-07, FR-24, FR-25, TG-007).
 * Enforces bounded ThreadPoolExecutor concurrency with worker-side slot release, single cooperative
 * wall-time deadline, working-buffer caps, hardened OOXML ZIP+StAX inspection, deep PDF active-content
 * & cycle-guarded traversal, and the P2 scan-only PDF policy without OCR.
 */
@Component
public class SafeDocumentParser {

    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    private static final int MAX_ACTION_DEPTH = 32;
    private static final int MAX_RESOURCE_DEPTH = 16;
    private static final int MAX_STREAM_TOKENS_PER_STREAM = 50_000;
    private static final Object ZIP_SECURE_LOCK = new Object();

    static {
        installHeadlessStandard14FontMapper();
    }

    private static final byte[] PDF_MAGIC = new byte[] { '%', 'P', 'D', 'F', '-' };
    private static final Set<String> DANGEROUS_PDF_ACTION_TYPES = Set.of(
        "JavaScript",
        "JS",
        "Launch",
        "SubmitForm",
        "ImportData",
        "RichMediaExecute",
        "RichMedia",
        "Rendition",
        "Sound",
        "Movie",
        "GoToR",
        "GoToE",
        "ResetForm",
        "SetOCGState"
    );
    private static final Set<String> DANGEROUS_ANNOT_SUBTYPES = Set.of(
        "RichMedia",
        "FileAttachment",
        "Screen",
        "Movie",
        "Sound",
        "3D"
    );
    private static final Set<String> GRAPHIC_PAINT_OPERATORS = Set.of(
        "f",
        "F",
        "f*",
        "S",
        "s",
        "B",
        "B*",
        "b",
        "b*",
        "sh"
    );

    private final ParserProperties props;
    private final PiiRedactor redactor;
    private final Semaphore parseSlots;
    private final ThreadPoolExecutor executor;

    public SafeDocumentParser(ParserProperties props, PiiRedactor redactor) {
        this.props = props;
        this.redactor = redactor;
        this.parseSlots = new Semaphore(props.maxConcurrentParses(), true);
        AtomicInteger seq = new AtomicInteger(1);
        this.executor = new ThreadPoolExecutor(
            props.maxConcurrentParses(),
            props.maxConcurrentParses(),
            60L,
            TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            r -> {
                Thread t = new Thread(r, "tg-doc-parser-" + seq.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        );
        this.executor.allowCoreThreadTimeOut(true);
        configureZipSecureFile(props);
    }

    private static void configureZipSecureFile(ParserProperties props) {
        synchronized (ZIP_SECURE_LOCK) {
            ZipSecureFile.setMinInflateRatio(1.0d / props.maxExpansionRatio());
            ZipSecureFile.setMaxEntrySize(props.maxZipEntryBytes());
            ZipSecureFile.setMaxFileCount(props.maxZipEntries());
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public record ParseResult(
        boolean success,
        String normalizedText,
        int codePointCount,
        int alnumCount,
        int pageCount,
        boolean hasRasterImages,
        Integer minImagePageAlnum,
        String normalizedTextSha256,
        Long simhash64,
        PiiRedactor.RedactedWindow redactedWindow,
        String failureScreeningStatus,
        String safeReason,
        String reasonCode,
        boolean retryEligible,
        boolean humanReviewRequired,
        int durationMs
    ) {
        static ParseResult ok(
            String normalizedText,
            int codePointCount,
            int alnumCount,
            int pageCount,
            boolean hasRasterImages,
            Integer minImagePageAlnum,
            PiiRedactor.RedactedWindow redactedWindow,
            int durationMs
        ) {
            return new ParseResult(
                true,
                normalizedText,
                codePointCount,
                alnumCount,
                pageCount,
                hasRasterImages,
                minImagePageAlnum,
                TextNormalizer.sha256Hex(normalizedText),
                SimHash64.compute(normalizedText),
                redactedWindow,
                null,
                null,
                null,
                false,
                false,
                durationMs
            );
        }

        static ParseResult fail(
            String screeningStatus,
            String safeReason,
            String reasonCode,
            boolean retryEligible,
            boolean humanReviewRequired,
            int durationMs
        ) {
            return new ParseResult(
                false,
                null,
                0,
                0,
                0,
                false,
                null,
                null,
                null,
                null,
                screeningStatus,
                safeReason,
                reasonCode,
                retryEligible,
                humanReviewRequired,
                durationMs
            );
        }
    }

    public ParseResult parseFile(Path file, String mediaType) {
        long startNanos = System.nanoTime();
        if (file == null || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return ParseResult.fail(
                "PROCESSING_FAILED",
                "TEMPORARILY_UNAVAILABLE",
                "TRANSIENT_PARSER_TIMEOUT",
                true,
                false,
                elapsedMs(startNanos)
            );
        }
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(MAX_FILE_BYTES + 1);
            if (bytes.length == 0) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "INVALID_EXTRACTION",
                    "EMPTY_OR_UNREADABLE_TEXT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            if (bytes.length > MAX_FILE_BYTES) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "OVERSIZED",
                    "OVERSIZED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            return parseBytes(bytes, mediaType);
        } catch (IOException io) {
            return ParseResult.fail(
                "PROCESSING_FAILED",
                "TEMPORARILY_UNAVAILABLE",
                "TRANSIENT_PARSER_TIMEOUT",
                true,
                false,
                elapsedMs(startNanos)
            );
        }
    }

    public ParseResult parseBytes(byte[] bytes, String mediaType) {
        return executeBounded(bytes, mediaType, null);
    }

    /**
     * Package-private hook allowing unit tests to deterministically exercise timeout & concurrency-slot isolation
     * without relying on flaky CPU-bound PDF tricks.
     */
    ParseResult executeBounded(byte[] bytes, String mediaType, Runnable testHookBeforeParse) {
        long startNanos = System.nanoTime();
        long deadlineNanos = startNanos + TimeUnit.MILLISECONDS.toNanos(props.timeoutMs());

        if (bytes == null || bytes.length == 0) {
            return ParseResult.fail(
                "INVALID_FILE",
                "INVALID_EXTRACTION",
                "EMPTY_OR_UNREADABLE_TEXT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }
        if (bytes.length > MAX_FILE_BYTES) {
            return ParseResult.fail(
                "INVALID_FILE",
                "OVERSIZED",
                "OVERSIZED_DOCUMENT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }
        if (
            !UploadContentValidator.MEDIA_PDF.equals(mediaType) &&
            !UploadContentValidator.MEDIA_DOCX.equals(mediaType)
        ) {
            return ParseResult.fail(
                "INVALID_FILE",
                "UNSAFE_CONTENT",
                "UNSUPPORTED_FORMAT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }

        long waitNanos = deadlineNanos - System.nanoTime();
        boolean acquired;
        try {
            acquired = waitNanos > 0L && parseSlots.tryAcquire(waitNanos, TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ParseResult.fail(
                "PROCESSING_FAILED",
                "TEMPORARILY_UNAVAILABLE",
                "TRANSIENT_PARSER_TIMEOUT",
                true,
                false,
                elapsedMs(startNanos)
            );
        }
        if (!acquired) {
            return ParseResult.fail(
                "PROCESSING_FAILED",
                "TEMPORARILY_UNAVAILABLE",
                "TRANSIENT_PARSER_TIMEOUT",
                true,
                false,
                elapsedMs(startNanos)
            );
        }

        AtomicBoolean workerStarted = new AtomicBoolean(false);
        AtomicBoolean permitReleased = new AtomicBoolean(false);
        Future<ParseResult> future = null;
        try {
            future = executor.submit(() -> {
                workerStarted.set(true);
                try {
                    if (testHookBeforeParse != null) {
                        testHookBeforeParse.run();
                    }
                    return UploadContentValidator.MEDIA_PDF.equals(mediaType)
                        ? parsePdfInternal(bytes, startNanos)
                        : parseDocxInternal(bytes, startNanos);
                } finally {
                    // Release slot ONLY when the worker actually finishes/exits, preventing zombie-thread oversubscription (HIGH-4).
                    if (permitReleased.compareAndSet(false, true)) {
                        parseSlots.release();
                    }
                }
            });
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0L) {
                throw new TimeoutException("Deadline expired before worker completion");
            }
            return future.get(remainingNanos, TimeUnit.NANOSECONDS);
        } catch (RejectedExecutionException rejected) {
            if (permitReleased.compareAndSet(false, true)) {
                parseSlots.release();
            }
            return ParseResult.fail(
                "PROCESSING_FAILED",
                "TEMPORARILY_UNAVAILABLE",
                "TRANSIENT_PARSER_TIMEOUT",
                true,
                false,
                elapsedMs(startNanos)
            );
        } catch (TimeoutException timeout) {
            if (future != null) {
                future.cancel(true);
            }
            if (!workerStarted.get() && permitReleased.compareAndSet(false, true)) {
                parseSlots.release();
            }
            return ParseResult.fail(
                "PROCESSING_FAILED",
                "UNSAFE_CONTENT",
                "TRANSIENT_PARSER_TIMEOUT",
                true,
                false,
                elapsedMs(startNanos)
            );
        } catch (InterruptedException interrupted) {
            if (future != null) {
                future.cancel(true);
            }
            if (!workerStarted.get() && permitReleased.compareAndSet(false, true)) {
                parseSlots.release();
            }
            Thread.currentThread().interrupt();
            return ParseResult.fail(
                "PROCESSING_FAILED",
                "TEMPORARILY_UNAVAILABLE",
                "TRANSIENT_PARSER_TIMEOUT",
                true,
                false,
                elapsedMs(startNanos)
            );
        } catch (ExecutionException exec) {
            Throwable cause = exec.getCause();
            if (cause instanceof OutOfMemoryError) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "UNSAFE_CONTENT",
                    "OVERSIZED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            return ParseResult.fail(
                "INVALID_FILE",
                "CORRUPT_ARCHIVE",
                "CORRUPT_DOCUMENT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }
    }

    private ParseResult parsePdfInternal(byte[] bytes, long startNanos) throws InterruptedException {
        if (!matchesPrefix(bytes, PDF_MAGIC)) {
            return ParseResult.fail(
                "INVALID_FILE",
                "CORRUPT_ARCHIVE",
                "UNSUPPORTED_FORMAT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }
        int tailLen = Math.min(bytes.length, 2048);
        String tail = new String(bytes, bytes.length - tailLen, tailLen, StandardCharsets.ISO_8859_1);
        if (!tail.contains("%%EOF")) {
            return ParseResult.fail(
                "INVALID_FILE",
                "CORRUPT_ARCHIVE",
                "CORRUPT_DOCUMENT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }

        var streamCache = MemoryUsageSetting.setupMainMemoryOnly(props.maxWorkingBufferBytes()).streamCache;
        try (
            PDDocument doc = Loader.loadPDF(new RandomAccessReadBuffer(bytes), "", null, null, streamCache)
        ) {
            if (doc.isEncrypted()) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "UNSAFE_CONTENT",
                    "ENCRYPTED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            int xrefSize = doc.getDocument().getXrefTable().size();
            if (xrefSize > props.maxPdfObjects()) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "OVERSIZED",
                    "OVERSIZED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            int numPages = doc.getNumberOfPages();
            if (numPages <= 0) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "INVALID_EXTRACTION",
                    "EMPTY_OR_UNREADABLE_TEXT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            if (numPages > props.maxPages()) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "OVERSIZED",
                    "OVERSIZED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            if (hasActivePdfContent(doc)) {
                return ParseResult.fail(
                    "QUARANTINED",
                    "UNSAFE_CONTENT",
                    "ACTIVE_CONTENT_BLOCKED",
                    false,
                    true,
                    elapsedMs(startNanos)
                );
            }

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);

            StringBuilder combined = new StringBuilder();
            boolean anyRasterImages = false;
            boolean anyGraphicPaintOps = false;
            Integer minImagePageAlnum = null;
            int runningCodePoints = 0;

            for (int pageIdx = 1; pageIdx <= numPages; pageIdx++) {
                checkInterrupted();
                PDPage page = doc.getPage(pageIdx - 1);
                PageVisuals visuals = inspectPageVisuals(page);
                boolean pageHasImages = visuals.hasRasterImages();
                if (pageHasImages) {
                    anyRasterImages = true;
                }
                if (visuals.hasGraphicPaintOps()) {
                    anyGraphicPaintOps = true;
                }

                stripper.setStartPage(pageIdx);
                stripper.setEndPage(pageIdx);
                String rawPageText = stripper.getText(doc);
                String normPageText = TextNormalizer.normalize(rawPageText);
                int pageAlnum = TextNormalizer.countAlnumCodePoints(normPageText);

                if (pageHasImages) {
                    minImagePageAlnum = (minImagePageAlnum == null)
                        ? pageAlnum
                        : Math.min(minImagePageAlnum, pageAlnum);
                }
                if (!normPageText.isEmpty()) {
                    if (!combined.isEmpty()) {
                        combined.append('\n');
                        runningCodePoints += 1;
                    }
                    int pageCp = TextNormalizer.codePointLength(normPageText);
                    runningCodePoints += pageCp;
                    if (runningCodePoints > props.maxCodePoints()) {
                        return ParseResult.fail(
                            "INVALID_FILE",
                            "OVERSIZED",
                            "OVERSIZED_DOCUMENT",
                            false,
                            false,
                            elapsedMs(startNanos)
                        );
                    }
                    combined.append(normPageText);
                }
            }

            String normalized = TextNormalizer.normalize(combined.toString());
            int totalCp = TextNormalizer.codePointLength(normalized);
            if (totalCp > props.maxCodePoints()) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "OVERSIZED",
                    "OVERSIZED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            int totalAlnum = TextNormalizer.countAlnumCodePoints(normalized);

            // Exact TG-007 P2 Scan-Only PDF Policy (raster scans + vector-outlined/graphic-only zero-text PDFs).
            boolean rasterScanOnly =
                anyRasterImages &&
                (totalAlnum < props.minDocAlnumWithImages() ||
                    (minImagePageAlnum != null && minImagePageAlnum < props.minImagePageAlnum()));
            boolean graphicOnlyNoText = totalAlnum == 0 && anyGraphicPaintOps;
            if (rasterScanOnly || graphicOnlyNoText) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "SCAN_ONLY_UNSUPPORTED",
                    "SCAN_ONLY_UNSUPPORTED",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            if (totalAlnum == 0) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "INVALID_EXTRACTION",
                    "EMPTY_OR_UNREADABLE_TEXT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }

            PiiRedactor.RedactedWindow window = redactor.redactAndWindow(
                normalized,
                props.maxRedactedWindowCodePoints()
            );
            return ParseResult.ok(
                normalized,
                totalCp,
                totalAlnum,
                numPages,
                anyRasterImages,
                minImagePageAlnum,
                window,
                elapsedMs(startNanos)
            );
        } catch (InvalidPasswordException encrypted) {
            return ParseResult.fail(
                "INVALID_FILE",
                "UNSAFE_CONTENT",
                "ENCRYPTED_DOCUMENT",
                false,
                false,
                elapsedMs(startNanos)
            );
        } catch (IOException ioEx) {
            if (isWorkingBufferExhaustion(ioEx)) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "UNSAFE_CONTENT",
                    "OVERSIZED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            return ParseResult.fail(
                "INVALID_FILE",
                "CORRUPT_ARCHIVE",
                "CORRUPT_DOCUMENT",
                false,
                false,
                elapsedMs(startNanos)
            );
        } catch (RuntimeException corruptPdf) {
            return ParseResult.fail(
                "INVALID_FILE",
                "CORRUPT_ARCHIVE",
                "CORRUPT_DOCUMENT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }
    }

    private ParseResult parseDocxInternal(byte[] bytes, long startNanos) throws InterruptedException {
        OoxmlSecurityInspector.InspectionFailure secFail = OoxmlSecurityInspector.inspect(
            bytes,
            props.maxZipEntries(),
            props.maxZipEntryBytes(),
            props.maxZipTotalBytes(),
            props.maxExpansionRatio(),
            true
        );
        if (secFail != null) {
            return ParseResult.fail(
                secFail.screeningStatus(),
                secFail.safeReason(),
                secFail.reasonCode(),
                false,
                secFail.humanReviewRequired(),
                elapsedMs(startNanos)
            );
        }

        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            List<String> blocks = new ArrayList<>();
            int runningCodePoints = 0;
            // Read body paragraphs, tables, and SDT content controls strictly in document order; ignore headers/footers in v1.
            for (IBodyElement element : doc.getBodyElements()) {
                checkInterrupted();
                runningCodePoints = appendBodyElement(element, blocks, runningCodePoints, 0);
                if (runningCodePoints > props.maxCodePoints()) {
                    return ParseResult.fail(
                        "INVALID_FILE",
                        "OVERSIZED",
                        "OVERSIZED_DOCUMENT",
                        false,
                        false,
                        elapsedMs(startNanos)
                    );
                }
            }

            String normalized = TextNormalizer.normalize(String.join("\n", blocks));
            int totalCp = TextNormalizer.codePointLength(normalized);
            if (totalCp > props.maxCodePoints()) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "OVERSIZED",
                    "OVERSIZED_DOCUMENT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }
            int totalAlnum = TextNormalizer.countAlnumCodePoints(normalized);
            if (totalAlnum == 0) {
                return ParseResult.fail(
                    "INVALID_FILE",
                    "INVALID_EXTRACTION",
                    "EMPTY_OR_UNREADABLE_TEXT",
                    false,
                    false,
                    elapsedMs(startNanos)
                );
            }

            PiiRedactor.RedactedWindow window = redactor.redactAndWindow(
                normalized,
                props.maxRedactedWindowCodePoints()
            );
            return ParseResult.ok(
                normalized,
                totalCp,
                totalAlnum,
                1,
                false,
                null,
                window,
                elapsedMs(startNanos)
            );
        } catch (IOException | RuntimeException corruptDocx) {
            return ParseResult.fail(
                "INVALID_FILE",
                "CORRUPT_ARCHIVE",
                "CORRUPT_DOCUMENT",
                false,
                false,
                elapsedMs(startNanos)
            );
        }
    }

    private int appendBodyElement(IBodyElement element, List<String> blocks, int runningCodePoints, int depth)
        throws InterruptedException {
        if (element instanceof XWPFParagraph paragraph) {
            String text = TextNormalizer.normalize(paragraph.getText());
            if (!text.isEmpty()) {
                runningCodePoints += TextNormalizer.codePointLength(text) + (blocks.isEmpty() ? 0 : 1);
                if (runningCodePoints <= props.maxCodePoints()) {
                    blocks.add(text);
                }
            }
        } else if (element instanceof XWPFTable table) {
            runningCodePoints = appendTableText(table, blocks, runningCodePoints, depth);
        } else if (element instanceof XWPFSDT sdt) {
            String text = TextNormalizer.normalize(sdt.getContent().getText());
            if (!text.isEmpty()) {
                runningCodePoints += TextNormalizer.codePointLength(text) + (blocks.isEmpty() ? 0 : 1);
                if (runningCodePoints <= props.maxCodePoints()) {
                    blocks.add(text);
                }
            }
        }
        return runningCodePoints;
    }

    private int appendTableText(XWPFTable table, List<String> blocks, int runningCodePoints, int depth)
        throws InterruptedException {
        if (depth > 4) {
            return runningCodePoints;
        }
        for (XWPFTableRow row : table.getRows()) {
            checkInterrupted();
            List<String> cellTexts = new ArrayList<>();
            List<XWPFTable> nestedTablesAfterRow = new ArrayList<>();
            for (XWPFTableCell cell : row.getTableCells()) {
                checkInterrupted();
                for (IBodyElement el : cell.getBodyElements()) {
                    checkInterrupted();
                    if (el instanceof XWPFParagraph p) {
                        String pNorm = TextNormalizer.normalize(p.getText());
                        if (!pNorm.isEmpty()) {
                            cellTexts.add(pNorm.replace('\n', ' '));
                        }
                    } else if (el instanceof XWPFSDT sdt) {
                        String sdtNorm = TextNormalizer.normalize(sdt.getContent().getText());
                        if (!sdtNorm.isEmpty()) {
                            cellTexts.add(sdtNorm.replace('\n', ' '));
                        }
                    } else if (el instanceof XWPFTable nested) {
                        nestedTablesAfterRow.add(nested);
                    }
                }
            }
            if (!cellTexts.isEmpty()) {
                String line = TextNormalizer.normalize(String.join(" | ", cellTexts));
                if (!line.isEmpty()) {
                    runningCodePoints += TextNormalizer.codePointLength(line) + (blocks.isEmpty() ? 0 : 1);
                    if (runningCodePoints > props.maxCodePoints()) {
                        return runningCodePoints;
                    }
                    blocks.add(line);
                }
            }
            for (XWPFTable nested : nestedTablesAfterRow) {
                runningCodePoints = appendTableText(nested, blocks, runningCodePoints, depth + 1);
                if (runningCodePoints > props.maxCodePoints()) {
                    return runningCodePoints;
                }
            }
        }
        return runningCodePoints;
    }

    /**
     * Deep, cycle-guarded & depth-capped PDF active-content scanner (HIGH-1):
     * dereferences indirect COSObject targets in /Next arrays, blocks active annotation subtypes
     * (/RichMedia, /FileAttachment, /Screen, /Movie, /Sound, /3D) and embedded files (/FS, /EF),
     * and inspects /OpenAction, /Names, /AcroForm (/XFA, /Fields, /CO), /Outlines, and page /AA & /Annots.
     */
    private boolean hasActivePdfContent(PDDocument doc) throws IOException, InterruptedException {
        // 3-color DFS separation (R2-MEDIUM-1): activePath detects true cycles; safeVisited memoizes
        // already-verified-safe nodes so legitimate PDFs with deduplicated benign /URI or merged AcroForm
        // widgets are never falsely quarantined.
        Set<COSBase> activePath = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<COSBase> safeVisited = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<COSBase> outlineVisited = Collections.newSetFromMap(new IdentityHashMap<>());
        COSDictionary catalog = doc.getDocumentCatalog().getCOSObject();

        COSBase openAction = deref(catalog.getDictionaryObject(COSName.OPEN_ACTION));
        if (openAction instanceof COSDictionary openDict) {
            String actionType = openDict.getNameAsString(COSName.S);
            if (!"GoTo".equals(actionType) || isDangerousAction(openDict, activePath, safeVisited, 0)) {
                return true;
            }
        }
        if (
            catalog.containsKey(COSName.AA) ||
            catalog.containsKey(COSName.JS) ||
            catalog.containsKey(COSName.JAVA_SCRIPT)
        ) {
            return true;
        }
        COSDictionary names = catalog.getCOSDictionary(COSName.NAMES);
        if (
            names != null &&
            (names.containsKey(COSName.JAVA_SCRIPT) || names.containsKey(COSName.EMBEDDED_FILES))
        ) {
            return true;
        }
        COSDictionary acroForm = catalog.getCOSDictionary(COSName.ACRO_FORM);
        if (acroForm != null) {
            if (acroForm.containsKey(COSName.XFA) || acroForm.containsKey(COSName.CO)) {
                return true;
            }
            COSBase fields = deref(acroForm.getDictionaryObject(COSName.FIELDS));
            if (
                fields instanceof COSArray fieldArray &&
                hasDangerousFieldOrKid(fieldArray, activePath, safeVisited, 0)
            ) {
                return true;
            }
        }
        COSDictionary outlines = catalog.getCOSDictionary(COSName.OUTLINES);
        if (outlines != null && hasDangerousOutline(outlines, outlineVisited, activePath, safeVisited, 0)) {
            return true;
        }
        for (PDPage page : doc.getPages()) {
            checkInterrupted();
            COSDictionary pageDict = page.getCOSObject();
            if (pageDict.containsKey(COSName.AA)) {
                return true;
            }
            for (PDAnnotation annot : page.getAnnotations()) {
                checkInterrupted();
                COSDictionary aDict = annot.getCOSObject();
                String subtype = aDict.getNameAsString(COSName.SUBTYPE);
                if (subtype != null && DANGEROUS_ANNOT_SUBTYPES.contains(subtype)) {
                    return true;
                }
                if (
                    aDict.containsKey(COSName.AA) ||
                    aDict.containsKey(COSName.FS) ||
                    aDict.containsKey(COSName.EF) ||
                    isDangerousAction(aDict.getCOSDictionary(COSName.A), activePath, safeVisited, 0)
                ) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasDangerousFieldOrKid(
        COSArray array,
        Set<COSBase> activePath,
        Set<COSBase> safeVisited,
        int depth
    ) throws InterruptedException {
        checkInterrupted();
        if (safeVisited.contains(array)) {
            return false;
        }
        if (depth > MAX_ACTION_DEPTH || !activePath.add(array)) {
            return true; // True cycle or excessive nesting -> fail closed.
        }
        try {
            for (int i = 0; i < array.size(); i++) {
                COSBase item = deref(array.getObject(i));
                if (item instanceof COSDictionary field) {
                    if (safeVisited.contains(field)) {
                        continue;
                    }
                    if (!activePath.add(field)) {
                        return true;
                    }
                    try {
                        if (
                            field.containsKey(COSName.AA) ||
                            field.containsKey(COSName.JS) ||
                            field.containsKey(COSName.JAVA_SCRIPT) ||
                            isDangerousAction(
                                field.getCOSDictionary(COSName.A),
                                activePath,
                                safeVisited,
                                depth + 1
                            )
                        ) {
                            return true;
                        }
                        COSBase kids = deref(field.getDictionaryObject(COSName.KIDS));
                        if (
                            kids instanceof COSArray kidsArr &&
                            hasDangerousFieldOrKid(kidsArr, activePath, safeVisited, depth + 1)
                        ) {
                            return true;
                        }
                        safeVisited.add(field);
                    } finally {
                        activePath.remove(field);
                    }
                }
            }
            safeVisited.add(array);
            return false;
        } finally {
            activePath.remove(array);
        }
    }

    private boolean hasDangerousOutline(
        COSDictionary root,
        Set<COSBase> outlineVisited,
        Set<COSBase> activePath,
        Set<COSBase> safeVisited,
        int depth
    ) throws InterruptedException {
        checkInterrupted();
        if (depth > MAX_ACTION_DEPTH) {
            return true;
        }
        COSDictionary current = root.getCOSDictionary(COSName.FIRST);
        int siblingGuard = 0;
        while (current != null) {
            checkInterrupted();
            if (++siblingGuard > 2000 || !outlineVisited.add(current)) {
                return true;
            }
            if (
                current.containsKey(COSName.AA) ||
                isDangerousAction(current.getCOSDictionary(COSName.A), activePath, safeVisited, depth + 1)
            ) {
                return true;
            }
            if (
                current.containsKey(COSName.FIRST) &&
                hasDangerousOutline(current, outlineVisited, activePath, safeVisited, depth + 1)
            ) {
                return true;
            }
            current = current.getCOSDictionary(COSName.NEXT);
        }
        return false;
    }

    private boolean isDangerousAction(
        COSDictionary action,
        Set<COSBase> activePath,
        Set<COSBase> safeVisited,
        int depth
    ) throws InterruptedException {
        checkInterrupted();
        if (action == null) {
            return false;
        }
        if (safeVisited.contains(action)) {
            return false;
        }
        if (depth > MAX_ACTION_DEPTH || !activePath.add(action)) {
            return true; // Fail closed on true cyclic /Next or excessive chain depth!
        }
        try {
            if (
                action.containsKey(COSName.JS) ||
                action.containsKey(COSName.JAVA_SCRIPT) ||
                action.containsKey(COSName.FS) ||
                action.containsKey(COSName.EF)
            ) {
                return true;
            }
            String actionType = action.getNameAsString(COSName.S);
            if (actionType != null && DANGEROUS_PDF_ACTION_TYPES.contains(actionType)) {
                return true;
            }
            COSBase next = deref(action.getDictionaryObject(COSName.NEXT));
            if (
                next instanceof COSDictionary nextDict &&
                isDangerousAction(nextDict, activePath, safeVisited, depth + 1)
            ) {
                return true;
            }
            if (next instanceof COSArray arr) {
                for (int i = 0; i < arr.size(); i++) {
                    COSBase item = deref(arr.getObject(i));
                    if (
                        item instanceof COSDictionary d &&
                        isDangerousAction(d, activePath, safeVisited, depth + 1)
                    ) {
                        return true;
                    }
                }
            }
            safeVisited.add(action);
            return false;
        } finally {
            activePath.remove(action);
        }
    }

    private static COSBase deref(COSBase base) {
        int hops = 0;
        while (base instanceof COSObject obj && hops++ < 8) {
            base = obj.getObject();
        }
        return base;
    }

    private record PageVisuals(boolean hasRasterImages, boolean hasGraphicPaintOps) {}

    private PageVisuals inspectPageVisuals(PDPage page) throws IOException, InterruptedException {
        Set<COSBase> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        PageVisuals resVisuals = resourcesVisuals(page.getResources(), visited, 0);
        boolean hasRaster = resVisuals.hasRasterImages();
        boolean hasGraphic = resVisuals.hasGraphicPaintOps();
        if (!(hasRaster && hasGraphic)) {
            PageVisuals streamVisuals = scanContentStream(new PDFStreamParser(page));
            hasRaster = hasRaster || streamVisuals.hasRasterImages();
            hasGraphic = hasGraphic || streamVisuals.hasGraphicPaintOps();
        }
        return new PageVisuals(hasRaster, hasGraphic);
    }

    private PageVisuals resourcesVisuals(PDResources resources, Set<COSBase> visited, int depth)
        throws IOException, InterruptedException {
        checkInterrupted();
        if (resources == null || depth > MAX_RESOURCE_DEPTH) {
            return new PageVisuals(false, false);
        }
        COSBase cos = resources.getCOSObject();
        if (cos != null && !visited.add(cos)) {
            return new PageVisuals(false, false);
        }
        boolean hasRaster = false;
        boolean hasGraphic = false;
        for (COSName name : resources.getXObjectNames()) {
            checkInterrupted();
            PDXObject xobj = resources.getXObject(name);
            if (xobj instanceof PDImageXObject) {
                hasRaster = true;
            } else if (xobj instanceof PDFormXObject form) {
                PageVisuals child = resourcesVisuals(form.getResources(), visited, depth + 1);
                hasRaster = hasRaster || child.hasRasterImages();
                hasGraphic = hasGraphic || child.hasGraphicPaintOps();
                if (!(hasRaster && hasGraphic)) {
                    PageVisuals formStream = scanContentStream(new PDFStreamParser(form));
                    hasRaster = hasRaster || formStream.hasRasterImages();
                    hasGraphic = hasGraphic || formStream.hasGraphicPaintOps();
                }
            }
            if (hasRaster && hasGraphic) {
                break;
            }
        }
        return new PageVisuals(hasRaster, hasGraphic);
    }

    private PageVisuals scanContentStream(PDFStreamParser streamParser)
        throws IOException, InterruptedException {
        boolean hasRaster = false;
        boolean hasGraphic = false;
        int tokens = 0;
        Object token;
        while ((token = streamParser.parseNextToken()) != null) {
            if ((++tokens & 0x3FF) == 0) {
                checkInterrupted();
            }
            if (tokens > MAX_STREAM_TOKENS_PER_STREAM) {
                break;
            }
            if (token instanceof Operator op) {
                String name = op.getName();
                if (OperatorName.BEGIN_INLINE_IMAGE.equals(name)) {
                    hasRaster = true;
                } else if (GRAPHIC_PAINT_OPERATORS.contains(name)) {
                    hasGraphic = true;
                }
                if (hasRaster && hasGraphic) {
                    break;
                }
            }
        }
        return new PageVisuals(hasRaster, hasGraphic);
    }

    private static boolean isWorkingBufferExhaustion(IOException ex) {
        String msg = ex.getMessage();
        if (msg == null) {
            return false;
        }
        String lower = msg.toLowerCase(Locale.ROOT);
        return lower.contains("scratch") || lower.contains("maximum allowed") || lower.contains("memory");
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Document parse interrupted by deadline");
        }
    }

    private static int elapsedMs(long startNanos) {
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, ms));
    }

    private static boolean matchesPrefix(byte[] actual, byte[] expected) {
        if (actual.length < expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (actual[i] != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static void installHeadlessStandard14FontMapper() {
        synchronized (FontMappers.class) {
            FontMapper current = FontMappers.instance();
            if (!(current instanceof HeadlessStandard14FontMapper)) {
                FontMappers.set(new HeadlessStandard14FontMapper(current));
            }
        }
    }

    /**
     * On headless Linux JVMs without system Helvetica/Arial fonts, PDFBox substitutes its bundled
     * LiberationSans-Regular.ttf for PDF Standard-14 base fonts but marks the mapping as fallback,
     * emitting repeated WARN logs during text extraction. Treating PDFBox's bundled substitute for
     * Standard-14 fonts as intentional eliminates OS font dependence while preserving fallback
     * warnings for non-Standard-14 fonts.
     */
    private static final class HeadlessStandard14FontMapper implements FontMapper {

        private final FontMapper delegate;

        private HeadlessStandard14FontMapper(FontMapper delegate) {
            this.delegate = delegate;
        }

        @Override
        public FontMapping<TrueTypeFont> getTrueTypeFont(String baseFont, PDFontDescriptor fontDescriptor) {
            FontMapping<TrueTypeFont> mapped = delegate.getTrueTypeFont(baseFont, fontDescriptor);
            if (
                mapped != null &&
                mapped.isFallback() &&
                mapped.getFont() != null &&
                baseFont != null &&
                Standard14Fonts.containsName(baseFont)
            ) {
                return new FontMapping<>(mapped.getFont(), false);
            }
            return mapped;
        }

        @Override
        public FontMapping<FontBoxFont> getFontBoxFont(String baseFont, PDFontDescriptor fontDescriptor) {
            FontMapping<FontBoxFont> mapped = delegate.getFontBoxFont(baseFont, fontDescriptor);
            if (
                mapped != null &&
                mapped.isFallback() &&
                mapped.getFont() != null &&
                baseFont != null &&
                Standard14Fonts.containsName(baseFont)
            ) {
                return new FontMapping<>(mapped.getFont(), false);
            }
            return mapped;
        }

        @Override
        public CIDFontMapping getCIDFont(
            String baseFont,
            PDFontDescriptor fontDescriptor,
            PDCIDSystemInfo cidSystemInfo
        ) {
            return delegate.getCIDFont(baseFont, fontDescriptor, cidSystemInfo);
        }
    }
}
