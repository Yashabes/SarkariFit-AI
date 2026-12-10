package com.sarkarifit.document.service;

import com.sarkarifit.document.DocumentSettings;
import com.sarkarifit.document.dto.DocumentPage;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

@Component
public class PdfDocumentExtractor {

    private static final int MAX_PAGE_CHARACTERS = 100_000;
    private static final int MAX_DOCUMENT_CHARACTERS = 2_000_000;

    private final DocumentSettings settings;

    public PdfDocumentExtractor(DocumentSettings settings) {
        this.settings = settings;
    }

    public List<DocumentPage> extract(InputStream input) throws IOException {
        try (var source = new RandomAccessReadBuffer(input)) {
            return extractPdf(source);
        }
    }

    private List<DocumentPage> extractPdf(RandomAccessReadBuffer source) {
        try (PDDocument pdf = Loader.loadPDF(source)) {
            if (pdf.isEncrypted()) {
                throw new RejectedPdf("ENCRYPTED_PDF");
            }
            int pageCount = pdf.getNumberOfPages();
            if (pageCount < 1) {
                throw new RejectedPdf("INVALID_PDF");
            }
            if (pageCount > settings.maxPages()) {
                throw new RejectedPdf("PAGE_LIMIT_EXCEEDED");
            }
            var extractor = new PageExtractor(pageCount);
            extractor.writeText(pdf, extractor.pageText);
            return extractor.pages();
        } catch (InvalidPasswordException ex) {
            throw new RejectedPdf("ENCRYPTED_PDF");
        } catch (IOException | IllegalArgumentException ex) {
            throw new RejectedPdf("INVALID_PDF");
        }
    }

    private static class PageExtractor extends PDFTextStripper {
        private final PageWriter pageText = new PageWriter();
        private final List<DocumentPage> pages;
        private int glyphCharacters;
        private int totalCharacters;

        PageExtractor(int pageCount) {
            pages = new ArrayList<>(Collections.nCopies(pageCount, null));
            setSortByPosition(true);
            setShouldSeparateByBeads(false);
        }

        @Override
        public void processPage(PDPage page) throws IOException {
            int number = getCurrentPageNo();
            if (number > pages.size()) {
                throw new RejectedPdf("INVALID_PDF");
            }
            glyphCharacters = 0;
            pageText.getBuffer().setLength(0);
            super.processPage(page);
            String text = pageText.toString().replace('\0', '\uFFFD').strip();
            totalCharacters += text.length();
            if (totalCharacters > MAX_DOCUMENT_CHARACTERS) {
                throw new RejectedPdf("TEXT_LIMIT_EXCEEDED");
            }
            boolean needsOcr = needsOcr(text);
            pages.set(number - 1, new DocumentPage(number, needsOcr ? "" : text, needsOcr));
        }

        @Override
        protected void processTextPosition(TextPosition position) {
            String glyph = position.getUnicode();
            if (glyph != null) {
                glyphCharacters += glyph.length();
            }
            if (glyphCharacters > MAX_PAGE_CHARACTERS) {
                throw new RejectedPdf("TEXT_LIMIT_EXCEEDED");
            }
            super.processTextPosition(position);
        }

        List<DocumentPage> pages() {
            for (int i = 0; i < pages.size(); i++) {
                if (pages.get(i) == null) {
                    pages.set(i, new DocumentPage(i + 1, "", true));
                }
            }
            return List.copyOf(pages);
        }

        private static boolean needsOcr(String text) {
            long visible = text.codePoints().filter(cp -> !Character.isWhitespace(cp)).count();
            long suspect = text.codePoints().filter(cp -> cp == 0xFFFD || Character.getType(cp) == Character.PRIVATE_USE
                    || (Character.isISOControl(cp) && !Character.isWhitespace(cp))).count();
            return visible == 0 || suspect * 2 >= visible;
        }
    }

    private static class PageWriter extends StringWriter {
        @Override
        public void write(String text) {
            checkLength(text.length());
            super.write(text);
        }

        @Override
        public void write(String text, int offset, int length) {
            checkLength(length);
            super.write(text, offset, length);
        }

        @Override
        public void write(char[] text, int offset, int length) {
            checkLength(length);
            super.write(text, offset, length);
        }

        @Override
        public void write(int character) {
            checkLength(1);
            super.write(character);
        }

        private void checkLength(int extra) {
            if (getBuffer().length() + extra > MAX_PAGE_CHARACTERS) {
                throw new RejectedPdf("TEXT_LIMIT_EXCEEDED");
            }
        }
    }

    static class RejectedPdf extends RuntimeException {
        RejectedPdf(String code) {
            super(code);
        }
    }
}
