package org.ruoyi.nail.reception.document;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

@Component
public class KnowledgeDocumentCleaner {

    public String clean(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
            .replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ');
        StringBuilder printable = new StringBuilder(normalized.length());
        normalized.codePoints().forEach(codePoint -> {
            if (codePoint == '\n' || codePoint == '\t' || !Character.isISOControl(codePoint)) {
                printable.appendCodePoint(codePoint);
            }
        });
        List<String> paragraphs = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        for (String line : printable.toString().split("\n", -1)) {
            String cleanedLine = line.replaceAll("[\\t \\x0B\\f]+", " ").trim();
            if (cleanedLine.isEmpty()) {
                flush(paragraphs, paragraph);
            } else {
                if (!paragraph.isEmpty()) {
                    paragraph.append('\n');
                }
                paragraph.append(cleanedLine);
            }
        }
        flush(paragraphs, paragraph);
        return String.join("\n\n", paragraphs).trim();
    }

    private static void flush(List<String> paragraphs, StringBuilder paragraph) {
        if (!paragraph.isEmpty()) {
            paragraphs.add(paragraph.toString());
            paragraph.setLength(0);
        }
    }
}
