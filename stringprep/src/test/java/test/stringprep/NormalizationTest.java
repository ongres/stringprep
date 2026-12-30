/*
 * Copyright (c) 2026 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package test.stringprep;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

import com.ongres.stringprep.Option;
import com.ongres.stringprep.Profile;
import com.ongres.stringprep.Tables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The normalization is done on Unicode 3.2, whatever the Unicode version of the running JDK is.
 */
class NormalizationTest {

  private final Profile normalize = Profiles.of(Option.NORMALIZE_KC);

  @ParameterizedTest
  @CsvSource({
      "e\u0301, \u00E9", // canonical composition
      "a\u0301\u0323, \u1EA1\u0301", // canonical reordering
      "\u1E9B\u0323, \u1E69", // compatibility decomposition, reordering and composition
      "\u1112\u1161\u11AB, \uD55C", // Hangul syllable
      "\u212B, \u00C5",
      "\u0340a, \u0300a",
      "\uD87E\uDC68, \u36FC", // Fixed by the Corrigendum #4, it was U+2136A in Unicode 3.2
  })
  void composition(String value, String expected) {
    assertEquals(expected, normalize.prepareStored(value));
    assertEquals(expected, normalize.prepareQuery(value));
  }

  /**
   * The digest was calculated with the Unicode 17 data of Python: {@code unicodedata.normalize} of
   * all the code points that are not in {@code stringprep.in_table_a1}.
   *
   * <p>A failure means that the running JDK normalizes some code point in a different way, and it
   * will not be interoperable.
   */
  @Test
  void sameResultOnAnyJdk() throws NoSuchAlgorithmException {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    int count = 0;
    for (int cp = Character.MIN_CODE_POINT; cp <= Character.MAX_CODE_POINT; cp++) {
      if (Tables.unassignedCodePoints(cp) || Tables.prohibitionSurrogateCodes(cp)) {
        continue;
      }
      count++;
      String character = new String(Character.toChars(cp));
      digest.update((normalize.prepareStored(character) + "\n").getBytes(UTF_8));
      digest.update((normalize.prepareStored("a\u0323" + character + "\u0301") + "\n")
          .getBytes(UTF_8));
    }
    assertEquals(232755, count);
    assertEquals("56d70f4f300fd90066b5ec071661b7f500a5635540859c97365de1076174499",
        new BigInteger(1, digest.digest()).toString(16));
  }

  @ParameterizedTest
  @ValueSource(ints = {0x03F9, 0x1D2C, 0x1D31, 0x213B, 0x1F130, 0x1F1E6, 0xFE10})
  void unassignedIsRejectedInStoredStrings(int cp) {
    // All of them, but U+1F1E6, are normalized to assigned code points by a modern JDK
    String value = "a" + new String(Character.toChars(cp)) + "b";
    IllegalArgumentException e =
        assertThrows(IllegalArgumentException.class, () -> normalize.prepareStored(value));
    assertEquals(String.format(Locale.ROOT, "Unassigned code point \"0x%04X\"", cp),
        e.getMessage());
  }

  @Test
  void unassignedIsNotChangedInQueries() {
    for (int cp = Character.MIN_CODE_POINT; cp <= Character.MAX_CODE_POINT; cp++) {
      if (Tables.unassignedCodePoints(cp)) {
        String value = new String(Character.toChars(cp));
        assertEquals(value, normalize.prepareQuery(value));
      }
    }
  }

  @Test
  void unassignedSplitsTheNormalizationOfQueries() {
    // U+1DF5 is a combining mark since Unicode 9, nothing is composed or reordered across it
    assertEquals("\u00E9\u1DF5\u0301e\u1DF5", normalize.prepareQuery("e\u0301\u1DF5\u0301e\u1DF5"));
    assertEquals("\u1D31IX\u1D31", normalize.prepareQuery("\u1D31\u2168\u1D31"));
    assertEquals("a\uD83C\uDD30\u00E9", normalize.prepareQuery("a\uD83C\uDD30e\u0301"));
  }

  @Test
  void unassignedInputOfTheProfileMapping() {
    Profile profile = new Profile() {
      @Override
      public Set<Option> profile() {
        return EnumSet.of(Option.ADDITIONAL_MAPPING);
      }

      @Override
      public int[] additionalMappingTable(int codePoint) {
        return new int[] {Character.toLowerCase(codePoint)};
      }
    };
    // U+1E9E is assigned since Unicode 5.1, the profile can't hide it by mapping it to U+00DF
    assertEquals("a\u00DF", profile.prepareQuery("A\u1E9E"));
    assertThrows(IllegalArgumentException.class, () -> profile.prepareStored("A\u1E9E"));
  }

  @Test
  void unassignedOutputOfTheProfileMapping() {
    Profile profile = new Profile() {
      @Override
      public Set<Option> profile() {
        return EnumSet.of(Option.ADDITIONAL_MAPPING);
      }

      @Override
      public int[] additionalMappingTable(int codePoint) {
        return new int[] {codePoint == 'a' ? 0x0221 : codePoint};
      }
    };
    assertEquals("\u0221b", profile.prepareQuery("ab"));
    assertThrows(IllegalArgumentException.class, () -> profile.prepareStored("ab"));
  }

}
