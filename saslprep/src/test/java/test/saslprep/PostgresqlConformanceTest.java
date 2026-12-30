/*
 * Copyright (c) 2026 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package test.saslprep;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.text.Normalizer;
import java.util.Random;

import com.ongres.saslprep.SASLprep;
import com.ongres.stringprep.Tables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks that the result is the same as {@code pg_saslprep()} of PostgreSQL.
 *
 * <p>The reference is the implementation that does the checks on the normalized output, as required
 * by the RFC 3454 (commit 16951c4ef8, after PostgreSQL 19). The previous versions do them before the
 * normalization, and the result is different for a few characters.
 *
 * <p>PostgreSQL also rejects the passwords that are empty after the preparation. That's not an error
 * for SASLprep, so {@link #saslPrep(String)} does it here as any client should do.
 *
 * @see <a href=
 *      "https://github.com/postgres/postgres/blob/master/src/common/saslprep.c">saslprep.c</a>
 */
class PostgresqlConformanceTest {

  private static final String PROHIBITED = "<PROHIBITED>";
  private static final SASLprep SASLPREP = new SASLprep();

  /**
   * ASCII characters of {@code src/test/modules/test_saslprep}.
   */
  @Test
  void asciiCharacters() {
    for (char c = 0; c < 128; c++) {
      String value = String.valueOf(c);
      assertEquals(c < 32 || c == 127 ? PROHIBITED : value, saslPrep(value), "ASCII " + (int) c);
    }
  }

  /**
   * Other characters of {@code src/test/modules/test_saslprep}.
   */
  @ParameterizedTest
  @CsvSource({
      "a\u0340, \u00E0", // the prohibited character is removed by the normalization
      "\uFB1D, <PROHIBITED>", // normalized to U+05D9 U+05B4, prohibited by bidi rules
      "\u03F9, <PROHIBITED>", // unassigned, normalized to U+03A3 in newer versions
      "\u1D2C, <PROHIBITED>" // unassigned, normalized to U+0041 in newer versions
  })
  void normalizedCharacters(String value, String expected) {
    assertEquals(expected, saslPrep(value));
  }

  @Test
  void zeroWidthSpaceIsMappedToSpace() {
    assertEquals("a b", saslPrep("a\u200Bb"));
    assertEquals(" ", saslPrep("\u200B"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"\u00AD", "\u200C\u200D", "\uFEFF"})
  void emptyResultIsRejected(String value) {
    assertEquals(PROHIBITED, saslPrep(value));
  }

  @ParameterizedTest
  @CsvSource(value = {"''|''", "a|b", "\u0627|\u0627", "1|1"}, delimiter = '|')
  void allCodePoints(String prefix, String suffix) {
    for (int cp = Character.MIN_CODE_POINT; cp <= Character.MAX_CODE_POINT; cp++) {
      // The unassigned ones are always rejected, there is no need to repeat them in each context
      if (!Tables.prohibitionSurrogateCodes(cp)
          && (prefix.isEmpty() || !Tables.unassignedCodePoints(cp))) {
        assertSameResult(prefix + new String(Character.toChars(cp)) + suffix);
      }
    }
  }

  @Test
  void randomStrings() {
    Random random = new Random(3454);
    for (int i = 0; i < 500_000; i++) {
      boolean rightToLeft = random.nextInt(3) == 0;
      StringBuilder value = new StringBuilder(rightToLeft ? "\u05D0" : "");
      for (int length = 1 + random.nextInt(6); length > 0; length--) {
        value.appendCodePoint(randomCodePoint(random));
      }
      assertSameResult(value.append(rightToLeft ? "\u05D0" : "").toString());
    }
  }

  private static int randomCodePoint(Random random) {
    while (true) {
      int cp = random.nextInt(4) == 0 ? random.nextInt(0x80) : random.nextInt(0x1E000);
      // Most of the strings would be rejected if the unassigned code points were not limited
      if (!Tables.prohibitionSurrogateCodes(cp)
          && (!Tables.unassignedCodePoints(cp) || random.nextInt(50) == 0)) {
        return cp;
      }
    }
  }

  private static void assertSameResult(String value) {
    String expected = pgSaslprep(value);
    String actual = saslPrep(value);
    if (!expected.equals(actual)) {
      assertEquals(expected, actual, () -> "Input " + value.codePoints()
          .mapToObj(cp -> "U+" + Integer.toHexString(cp)).toList());
    }
  }

  private static String saslPrep(String value) {
    try {
      String prepared = SASLPREP.prepareStored(value);
      return prepared.isEmpty() ? PROHIBITED : prepared;
    } catch (IllegalArgumentException e) {
      return PROHIBITED;
    }
  }

  /**
   * Port of {@code pg_saslprep()}, it follows the order of the steps of the C function.
   */
  private static String pgSaslprep(String input) {
    StringBuilder mapped = new StringBuilder();
    for (int code : input.codePoints().toArray()) {
      if (Tables.unassignedCodePoints(code)) {
        return PROHIBITED;
      }
      if (Tables.prohibitionNonAsciiSpace(code)) {
        mapped.append(' ');
      } else if (!Tables.mapToNothing(code)) {
        mapped.appendCodePoint(code);
      }
    }
    if (mapped.length() == 0) {
      return PROHIBITED;
    }
    String normalized = Normalizer.normalize(mapped, Normalizer.Form.NFKC);
    int[] output = normalized.codePoints().toArray();
    boolean containsRandAlCat = false;
    boolean containsLcat = false;
    for (int code : output) {
      if (isProhibitedOutput(code)) {
        return PROHIBITED;
      }
      containsRandAlCat |= Tables.bidirectionalPropertyRorAL(code);
      containsLcat |= Tables.bidirectionalPropertyL(code);
    }
    if (containsRandAlCat && (containsLcat
        || !Tables.bidirectionalPropertyRorAL(output[0])
        || !Tables.bidirectionalPropertyRorAL(output[output.length - 1]))) {
      return PROHIBITED;
    }
    return normalized;
  }

  private static boolean isProhibitedOutput(int code) {
    return Tables.prohibitionNonAsciiSpace(code)
        || Tables.prohibitionAsciiControl(code)
        || Tables.prohibitionNonAsciiControl(code)
        || Tables.prohibitionPrivateUse(code)
        || Tables.prohibitionNonCharacterCodePoints(code)
        || Tables.prohibitionSurrogateCodes(code)
        || Tables.prohibitionInappropriatePlainText(code)
        || Tables.prohibitionInappropriateCanonicalRepresentation(code)
        || Tables.prohibitionChangeDisplayProperties(code)
        || Tables.prohibitionTaggingCharacters(code);
  }

}
