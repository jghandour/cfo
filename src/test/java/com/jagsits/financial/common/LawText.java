package com.jagsits.financial.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reads stored statute and regulation files ({@code .txt} or Justice Canada LIMS {@code .xml}) as plain text. */
public final class LawText {

    private LawText() {}

    public static String normalized(String text) {
        int len = text.length();
        var out = new StringBuilder(len);
        boolean pendingSpace = false;
        for (int i = 0; i < len; ) {
            char ch = text.charAt(i);
            int cp;
            if (Character.isHighSurrogate(ch) && i + 1 < len && Character.isLowSurrogate(text.charAt(i + 1))) {
                cp = Character.toCodePoint(ch, text.charAt(i + 1));
                i += 2;
            } else {
                cp = ch;
                i++;
            }
            int type = Character.getType(cp);
            if (type == Character.FORMAT) {
                continue;
            }
            if (isRegexSpaceOrSeparator(cp, type)) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '(') {
                    pendingSpace = true;
                }
                continue;
            }
            if (pendingSpace) {
                if (cp != ',' && cp != '.' && cp != ';' && cp != ':' && cp != ')') {
                    out.append(' ');
                }
                pendingSpace = false;
            }
            out.appendCodePoint(cp);
        }
        return out.toString().trim();
    }

    private static boolean isRegexSpaceOrSeparator(int cp, int type) {
        return cp == ' '
                || cp == '\n'
                || cp == '\r'
                || cp == '\t'
                || cp == '\f'
                || cp == 0x0B
                || type == Character.SPACE_SEPARATOR
                || type == Character.LINE_SEPARATOR
                || type == Character.PARAGRAPH_SEPARATOR;
    }

    /** Plain text of a stored law file; parses Justice Canada LIMS XML unmodified via a fast streaming scanner. */
    public static String read(Path file) throws IOException {
        String raw = Files.readString(file);
        if (!file.getFileName().toString().endsWith(".xml")) {
            return raw;
        }
        return parseLimsXml(raw);
    }

    private static String parseLimsXml(String xml) {
        int len = xml.length();
        var out = new StringBuilder(len / 2);
        int skipDepth = 0;
        boolean inBody = false;
        int i = 0;
        while (i < len) {
            int lt = xml.indexOf('<', i);
            if (lt < 0) {
                if (inBody && skipDepth == 0) {
                    appendUnescaped(xml, i, len, out);
                }
                break;
            }
            if (lt > i && inBody && skipDepth == 0) {
                appendUnescaped(xml, i, lt, out);
            }
            if (lt + 1 >= len) {
                break;
            }
            char next = xml.charAt(lt + 1);
            if (next == '?') {
                int end = xml.indexOf("?>", lt + 2);
                i = end < 0 ? len : end + 2;
                continue;
            }
            if (next == '!') {
                if (xml.startsWith("<!--", lt)) {
                    int end = xml.indexOf("-->", lt + 4);
                    i = end < 0 ? len : end + 3;
                } else if (xml.startsWith("<![CDATA[", lt)) {
                    int end = xml.indexOf("]]>", lt + 9);
                    int textEnd = end < 0 ? len : end;
                    if (inBody && skipDepth == 0) {
                        out.append(xml, lt + 9, textEnd);
                    }
                    i = end < 0 ? len : end + 3;
                } else {
                    int end = xml.indexOf('>', lt + 2);
                    i = end < 0 ? len : end + 1;
                }
                continue;
            }
            boolean closing = next == '/';
            int nameStart = closing ? lt + 2 : lt + 1;
            int p = nameStart;
            while (p < len) {
                char c = xml.charAt(p);
                if (c == '>' || c == '/' || c <= ' ') {
                    break;
                }
                p++;
            }
            int nameEnd = p;
            // Strip namespace prefix if present (matches StAX getLocalName()), bounded to [nameStart, nameEnd).
            for (int c = nameStart; c < nameEnd; c++) {
                if (xml.charAt(c) == ':') {
                    nameStart = c + 1;
                    break;
                }
            }
            // Scan to tag end '>', respecting quoted attribute values.
            int gt = p;
            char quote = 0;
            while (gt < len) {
                char c = xml.charAt(gt);
                if (quote != 0) {
                    if (c == quote) {
                        quote = 0;
                    }
                } else if (c == '"' || c == '\'') {
                    quote = c;
                } else if (c == '>') {
                    break;
                }
                gt++;
            }
            boolean selfClosing = !closing && gt > nameEnd && xml.charAt(gt - 1) == '/';
            i = gt < len ? gt + 1 : len;

            if (!closing) {
                if (!inBody
                        && (matches(xml, nameStart, nameEnd, "Body") || matches(xml, nameStart, nameEnd, "Schedule"))) {
                    inBody = true;
                }
                if (skipDepth > 0
                        || matches(xml, nameStart, nameEnd, "HistoricalNote")
                        || matches(xml, nameStart, nameEnd, "OriginatingRef")) {
                    if (!selfClosing) {
                        skipDepth++;
                    }
                    continue;
                }
                if (inBody) {
                    if (matches(xml, nameStart, nameEnd, "Denominator")) {
                        out.append('/');
                    } else {
                        out.append(' ');
                        if (matches(xml, nameStart, nameEnd, "MarginalNote")) {
                            out.append("Marginal note: ");
                        }
                    }
                }
                if (selfClosing && inBody) {
                    appendEndTag(xml, nameStart, nameEnd, out);
                }
            } else {
                if (skipDepth > 0) {
                    skipDepth--;
                } else if (inBody) {
                    appendEndTag(xml, nameStart, nameEnd, out);
                }
            }
        }
        return out.toString();
    }

    private static void appendEndTag(String xml, int nameStart, int nameEnd, StringBuilder out) {
        if (matches(xml, nameStart, nameEnd, "entry")) {
            out.append(" | ");
        } else if (!matches(xml, nameStart, nameEnd, "Numerator")
                && !matches(xml, nameStart, nameEnd, "Denominator")
                && !matches(xml, nameStart, nameEnd, "Fraction")) {
            out.append(' ');
        }
    }

    private static boolean matches(String xml, int start, int end, String target) {
        int len = target.length();
        return end - start == len && xml.regionMatches(start, target, 0, len);
    }

    private static void appendUnescaped(String xml, int start, int end, StringBuilder out) {
        int pos = start;
        for (int j = start; j < end; j++) {
            if (xml.charAt(j) != '&') {
                continue;
            }
            if (j > pos) {
                out.append(xml, pos, j);
            }
            int semi = -1;
            int maxSemi = Math.min(end, j + 12);
            for (int k = j + 1; k < maxSemi; k++) {
                if (xml.charAt(k) == ';') {
                    semi = k;
                    break;
                }
            }
            if (semi < 0) {
                out.append('&');
                pos = j + 1;
                continue;
            }
            if (matches(xml, j + 1, semi, "amp")) {
                out.append('&');
            } else if (matches(xml, j + 1, semi, "lt")) {
                out.append('<');
            } else if (matches(xml, j + 1, semi, "gt")) {
                out.append('>');
            } else if (matches(xml, j + 1, semi, "quot")) {
                out.append('"');
            } else if (matches(xml, j + 1, semi, "apos")) {
                out.append('\'');
            } else if (j + 2 < semi && xml.charAt(j + 1) == '#') {
                char second = xml.charAt(j + 2);
                int cp = (second == 'x' || second == 'X')
                        ? Integer.parseInt(xml, j + 3, semi, 16)
                        : Integer.parseInt(xml, j + 2, semi, 10);
                out.appendCodePoint(cp);
            } else {
                out.append(xml, j, semi + 1);
            }
            pos = semi + 1;
            j = semi;
        }
        if (pos < end) {
            out.append(xml, pos, end);
        }
    }
}
