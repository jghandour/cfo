package com.jagsits.financial.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LawTextTest implements WithAssertions {

    @Test
    void normalizedMatchesRegexSemanticsAcrossUnicodeAndPunctuation() {
        String sample = "  \u200BHello\u00A0\t\n  ( world ) , foo ; bar : baz .  \u200E ";
        String expected = sample.replaceAll("\\p{Cf}", "")
                .replaceAll("[\\s\\p{Z}]+", " ")
                .replaceAll(" ([,.;:)])", "$1")
                .replace("( ", "(")
                .trim();

        assertThat(LawText.normalized(sample)).isEqualTo(expected).isEqualTo("Hello (world), foo; bar: baz.");
    }

    @Test
    void readParsesLimsXmlEntitiesSkipsNotesAndFormatsFractions(@TempDir Path dir) throws IOException {
        Path xml = dir.resolve("sample.xml");
        Files.writeString(xml, """
                <?xml version="1.0" encoding="utf-8"?>
                <Statute xmlns:lims="http://justice.gc.ca/lims">
                  <Identification><Title>Ignored Header</Title></Identification>
                  <Body>
                    <!-- ignored comment -->
                    <Section>
                      <MarginalNote>Rate &amp; Rules</MarginalNote>
                      <Text>A &lt; B &gt; C &quot;q&quot; &apos;a&apos;&#160;&#x2014;<Fraction><Numerator>1</Numerator><Denominator>2</Denominator></Fraction></Text>
                      <HistoricalNote>1999, c. 1</HistoricalNote>
                      <OriginatingRef>orig</OriginatingRef>
                      <entry>Col1</entry>
                    </Section>
                  </Body>
                </Statute>
                """);

        String normalized = LawText.normalized(LawText.read(xml));
        assertThat(normalized)
                .doesNotContain("Ignored Header")
                .doesNotContain("1999, c. 1")
                .doesNotContain("orig")
                .contains("Marginal note: Rate & Rules")
                .contains("A < B > C \"q\" 'a' \u2014 1/2")
                .contains("Col1 |");
    }
}
