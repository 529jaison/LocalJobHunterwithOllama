package com.jobpilot.scraper.service;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Loads the candidate's latest resume (.docx, .pdf, .md, .txt, .html) directly from disk
 * for accurate >= 80% job criteria matching without requiring a separate template service.
 */
@Slf4j
@Service
public class ResumeFileLoader {

    private final Path resumeDirectory;
    private volatile CachedResume cachedResume;

    public ResumeFileLoader(@Value("${app.resume.directory:C:\\JAISON'S FILES\\Resume_Updated}") String resumeDir) {
        this.resumeDirectory = Paths.get(resumeDir);
    }

    public String loadResumePlainText() {
        Path selected = findPreferredResumeFile();
        try {
            long lastModified = Files.getLastModifiedTime(selected).toMillis();
            CachedResume snapshot = cachedResume;
            if (snapshot != null && snapshot.path().equals(selected) && snapshot.lastModifiedMs() == lastModified) {
                return snapshot.plainText();
            }

            String extracted = extractPlainText(selected);
            if (!StringUtils.hasText(extracted)) {
                throw new IllegalStateException("Resume file contains no readable text: " + selected);
            }
            CachedResume updated = new CachedResume(selected, selected.getFileName().toString(), lastModified, extracted);
            cachedResume = updated;
            log.info("Loaded resume for >=80% matching: {} ({} chars)", selected, extracted.length());
            return extracted;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read resume file " + selected + ": " + ex.getMessage(), ex);
        }
    }

    public ResumeStatus inspectStatus() {
        try {
            Path selected = findPreferredResumeFile();
            String text = loadResumePlainText();
            long modified = Files.getLastModifiedTime(selected).toMillis();
            return new ResumeStatus(
                    true,
                    selected.getFileName().toString(),
                    resumeDirectory.toString(),
                    Instant.ofEpochMilli(modified).toString(),
                    text.length(),
                    null
            );
        } catch (Exception ex) {
            return new ResumeStatus(
                    false,
                    null,
                    resumeDirectory.toString(),
                    null,
                    0,
                    ex.getMessage()
            );
        }
    }

    private Path findPreferredResumeFile() {
        if (!Files.exists(resumeDirectory) || !Files.isDirectory(resumeDirectory)) {
            throw new IllegalStateException("Resume directory not found: " + resumeDirectory);
        }
        try (var stream = Files.list(resumeDirectory)) {
            List<Path> candidates = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> isSupportedResume(p.getFileName().toString()))
                    .sorted(Comparator
                            .comparingInt((Path p) -> extensionPriority(p.getFileName().toString()))
                            .thenComparing(this::safeLastModifiedReversed))
                    .toList();
            if (candidates.isEmpty()) {
                throw new IllegalStateException(
                        "No supported resume (.docx, .pdf, .md, .txt) found in " + resumeDirectory);
            }
            return candidates.get(0);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not scan resume directory " + resumeDirectory + ": " + ex.getMessage(), ex);
        }
    }

    private boolean isSupportedResume(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.startsWith("~$")) {
            return false; // Skip temporary Microsoft Word lock files
        }
        return lower.endsWith(".docx") || lower.endsWith(".pdf") || lower.endsWith(".md")
                || lower.endsWith(".txt") || lower.endsWith(".html") || lower.endsWith(".htm");
    }

    private int extensionPriority(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".docx")) return 1;
        if (lower.endsWith(".pdf")) return 2;
        if (lower.endsWith(".md")) return 3;
        if (lower.endsWith(".txt")) return 4;
        return 5;
    }

    private long safeLastModifiedReversed(Path p) {
        try {
            return -Files.getLastModifiedTime(p).toMillis();
        } catch (IOException ex) {
            return 0L;
        }
    }

    private String extractPlainText(Path file) throws IOException {
        String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".docx")) {
            return extractDocxText(file);
        }
        if (lower.endsWith(".pdf")) {
            return extractPdfText(file);
        }
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            return Jsoup.parse(raw).text();
        }
        return raw.replaceAll("\\s+", " ").trim();
    }

    private String extractDocxText(Path file) throws IOException {
        byte[] docXml = null;
        try (InputStream is = Files.newInputStream(file); ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    docXml = zis.readAllBytes();
                    break;
                }
            }
        }
        if (docXml == null) {
            throw new IllegalStateException("Invalid DOCX file (missing word/document.xml): " + file.getFileName());
        }
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(docXml));

            StringBuilder out = new StringBuilder();
            NodeList paragraphs = doc.getElementsByTagNameNS("*", "p");
            for (int i = 0; i < paragraphs.getLength(); i++) {
                Node p = paragraphs.item(i);
                StringBuilder line = new StringBuilder();
                collectTextNodes(p, line);
                String clean = line.toString().replaceAll("\\s+", " ").trim();
                if (!clean.isEmpty()) {
                    out.append(clean).append('\n');
                }
            }
            return out.toString().trim();
        } catch (Exception ex) {
            throw new IllegalStateException("Could not parse DOCX resume " + file.getFileName() + ": " + ex.getMessage(), ex);
        }
    }

    private void collectTextNodes(Node node, StringBuilder out) {
        if (node.getNodeType() == Node.ELEMENT_NODE && "t".equals(node.getLocalName())) {
            out.append(node.getTextContent());
            return;
        }
        if (node.getNodeType() == Node.ELEMENT_NODE && "tab".equals(node.getLocalName())) {
            out.append(' ');
            return;
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            collectTextNodes(children.item(i), out);
        }
    }

    private String extractPdfText(Path file) throws IOException {
        try (InputStream is = Files.newInputStream(file); PdfReader reader = new PdfReader(is)) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            StringBuilder out = new StringBuilder();
            for (int i = 1; i <= reader.getNumberOfPages(); i++) {
                String page = extractor.getTextFromPage(i);
                if (StringUtils.hasText(page)) {
                    out.append(page).append('\n');
                }
            }
            return out.toString().replaceAll("\\s+", " ").trim();
        }
    }

    private record CachedResume(Path path, String fileName, long lastModifiedMs, String plainText) {
    }

    public record ResumeStatus(
            boolean loaded,
            String fileName,
            String directory,
            String lastModified,
            int charLength,
            String error
    ) {
    }
}
