package org.esupportail.esupsignature.service.utils.pdf;

import org.apache.pdfbox.pdmodel.font.PDFont;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class TextAnnotationLayout {
    private TextAnnotationLayout() {
    }

    // Keep these rules and integer font units identical to TextAnnotationLayout.js.
    public static List<String> wrap(String text, double fontSize, double width, PDFont font) throws IOException {
        if (!(fontSize > 0) || !(width > 2)) {
            throw new IllegalArgumentException("Invalid text annotation dimensions");
        }
        int limit = (int) Math.floor((width - 2) * 1000 / fontSize + 0.000001);
        List<String> lines = new ArrayList<>();
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        for (String paragraph : normalized.split("\n", -1)) {
            int[] characters = paragraph.codePoints().toArray();
            int[] units = new int[characters.length];
            for (int index = 0; index < characters.length; index++) {
                if (characters[index] == '\t') {
                    units[index] = Math.round(font.getStringWidth(" ")) * 4;
                } else {
                    units[index] = Math.round(font.getStringWidth(new String(Character.toChars(characters[index]))));
                }
                if (units[index] > limit) {
                    throw new IllegalArgumentException("Character does not fit in text annotation");
                }
            }
            int start = 0;
            do {
                int end = start;
                int advance = 0;
                int lastBreak = start;
                while (end < characters.length && advance + units[end] <= limit) {
                    advance += units[end];
                    if (characters[end] == ' ' || characters[end] == '\t') {
                        lastBreak = end + 1;
                    }
                    end++;
                }
                if (end < characters.length && lastBreak > start) {
                    end = lastBreak;
                }
                lines.add(new String(characters, start, end - start));
                start = end;
            } while (start < characters.length);
        }
        return lines;
    }

    public static double height(int lineCount, double fontSize) {
        return Math.ceil(lineCount * fontSize * 1.2 + 2);
    }
}
