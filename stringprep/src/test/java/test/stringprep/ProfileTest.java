/*
 * Copyright (c) 2021 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package test.stringprep;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.ongres.stringprep.Option;
import com.ongres.stringprep.Profile;
import com.ongres.stringprep.Stringprep;
import com.ongres.stringprep.Tables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ProfileTest {

  @Test
  void nullProvider() {
    assertThrows(NullPointerException.class, () -> Stringprep.getProvider(null));
    assertThrows(IllegalArgumentException.class, () -> Stringprep.getProvider(""));
  }

  @Test
  void testAllOptions() {
    Profile profile = () -> EnumSet.allOf(Option.class);
    char[] example1 = "A\u00ADDⅨ".toCharArray();
    assertArrayEquals("adix".toCharArray(), profile.prepareStored(example1));
    assertArrayEquals("adix".toCharArray(), profile.prepareQuery(example1));
  }

  @Test
  void testNoneOptions() {
    Profile profile = () -> EnumSet.noneOf(Option.class);
    char[] example1 = "A\u00AD\u200A\u0BBCZ".toCharArray();
    assertArrayEquals(example1, profile.prepareQuery(example1));
    IllegalArgumentException storedIllegal =
        assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example1));
    assertEquals("Unassigned code point \"0x0BBC\"", storedIllegal.getMessage());
  }

  @ParameterizedTest
  @CsvSource(value = {"℡,TEL", "⑳,20", "㎓,GHz", "A\u00ADD ⑳,AD 20"})
  void testNormKcOptions(String value, String expected) {
    Profile profile = () -> EnumSet.of(Option.NORMALIZE_KC, Option.MAP_TO_NOTHING);
    char[] valueChars = value.toCharArray();
    char[] expectedChars = expected.toCharArray();
    assertArrayEquals(expectedChars, profile.prepareStored(valueChars));
    assertArrayEquals(expectedChars, profile.prepareQuery(valueChars));
  }

  @Test
  void testAdditionalProhibitionsOptions() {
    Profile profile = new Profile() {
      @Override
      public Set<Option> profile() {
        return EnumSet.of(Option.FORBID_ADDITIONAL_CHARACTERS);
      }

      @Override
      public boolean prohibitedAdditionalCharacters(int codePoint) {
        return codePoint >= 'a' && codePoint <= 'c';
      }
    };
    char[] example1 = "xAbcydefz".toCharArray();
    IllegalArgumentException storedIllegal =
        assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example1));
    assertEquals("Prohibited code point \"0x0062\"", storedIllegal.getMessage());
    IllegalArgumentException queryIllegal =
        assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example1));
    assertEquals("Prohibited code point \"0x0062\"", queryIllegal.getMessage());
  }

  @Test
  void testEmptyAdditionalMappingOptions() {
    Profile profile = () -> EnumSet.of(Option.ADDITIONAL_MAPPING);
    char[] example = "ab".toCharArray();
    assertArrayEquals(example, profile.prepareStored(example));
    assertArrayEquals(example, profile.prepareQuery(example));
  }

  @Test
  void testAdditionalMappingOptions() {
    Profile profile = new Profile() {
      @Override
      public Set<Option> profile() {
        return EnumSet.of(Option.ADDITIONAL_MAPPING);
      }

      @Override
      public int[] additionalMappingTable(int codePoint) {
        if (codePoint == 'd' || codePoint == 'e' || codePoint == 'f') {
          return new int[] {'a', 'b', 'c'};
        } else {
          return new int[] {codePoint};
        }
      }
    };
    char[] example1 = "xabcydefz".toCharArray();
    assertArrayEquals("xabcyabcabcabcz".toCharArray(), profile.prepareStored(example1));
    assertArrayEquals("xabcyabcabcabcz".toCharArray(), profile.prepareQuery(example1));
  }

  @Test
  void testAdditionalMappingPrecedence() {
    Profile profile = new Profile() {
      @Override
      public Set<Option> profile() {
        return EnumSet.of(Option.ADDITIONAL_MAPPING, Option.MAP_TO_NOTHING, Option.CASE_FOLD_NFKC,
            Option.NORMALIZE_KC);
      }

      @Override
      public int[] additionalMappingTable(int codePoint) {
        switch (codePoint) {
          case 0x3002: // IDEOGRAPHIC FULL STOP
            return new int[] {'.'};
          case 0x00AD: // SOFT HYPHEN, also in B.1
            return new int[] {'-'};
          case 'X': // Removed
            return new int[0];
          case 'Y': // The result is not mapped again
            return new int[] {'Z', 0x200B};
          default:
            return new int[] {codePoint};
        }
      }
    };
    assertEquals("iqn.com-aZ\u200B", profile.prepareStored("IQN\u3002CO\u200CM\u00ADXAY"));
  }

  @Test
  void testCaseFoldNfkc() {
    Profile profile = () -> EnumSet.of(Option.CASE_FOLD_NFKC, Option.NORMALIZE_KC);
    assertEquals("strasse", profile.prepareStored("STRA\u00DFE"));
    assertEquals("\u03B0", profile.prepareStored("\u1FE3"));
    // Only in B.2: characters that need a mapping for the later NFKC
    assertEquals("\u03C5", profile.prepareStored("\u03D2"));
    assertEquals("hpa", profile.prepareStored("\u3371"));
    assertEquals("\uD801\uDC28", profile.prepareStored("\uD801\uDC00"));
  }

  @Test
  void testCaseFoldNoNormalization() {
    Profile profile = () -> EnumSet.of(Option.CASE_FOLD_NO_NORMALIZATION);
    assertEquals("strasse", profile.prepareStored("STRA\u00DFE"));
    assertEquals("\u03C5\u0308\u0301", profile.prepareStored("\u1FE3"));
    assertEquals("\u3371\u03D2", profile.prepareStored("\u3371\u03D2"));
  }

  @Test
  void testCaseFoldWithoutItsNormalizationOption() {
    Profile nfkc = () -> EnumSet.of(Option.CASE_FOLD_NFKC);
    assertEquals("ADMIN", nfkc.prepareStored("ADMIN"));
    Profile none = () -> EnumSet.of(Option.CASE_FOLD_NO_NORMALIZATION, Option.NORMALIZE_KC);
    assertEquals("ADMIN", none.prepareStored("ADMIN"));
  }

  @Test
  void testEmptyOptionsCollection() {
    Profile profile = Collections::emptySet;
    assertEquals("A\u00AD", profile.prepareStored("A\u00AD"));
  }

  @Test
  void testNullOptions() {
    Profile profile = () -> null;
    assertThrows(NullPointerException.class, () -> profile.prepareStored("a"));
  }

  @Test
  void testSurrogatesAreNotJoined() {
    Profile profile = () -> EnumSet.of(Option.MAP_TO_NOTHING, Option.FORBID_SURROGATE);
    String split = "\uD801\u00AD\uDC00";
    IllegalArgumentException stored =
        assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(split));
    assertEquals("Prohibited surrogate code point \"0xD801\"", stored.getMessage());
    assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(split));
    assertEquals("\uD801\uDC00", profile.prepareStored("\uD801\uDC00"));
  }

  @Test
  void testBidiSupplementary() {
    // U+1D7CE MATHEMATICAL BOLD DIGIT ZERO has neither the property RorAL nor L
    Profile profile = () -> EnumSet.of(Option.CHECK_BIDI);
    String digit = new String(Character.toChars(0x1D7CE));
    assertThrows(IllegalArgumentException.class, () -> profile.prepareStored("\u05D0" + digit));
    assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(digit + "\u05D0"));
    assertEquals("\u05D0" + digit + "\u05D0", profile.prepareStored("\u05D0" + digit + "\u05D0"));
    // U+1D400 MATHEMATICAL BOLD CAPITAL A has the property L
    String letter = new String(Character.toChars(0x1D400));
    IllegalArgumentException mixed = assertThrows(IllegalArgumentException.class,
        () -> profile.prepareStored("\u05D0" + letter + "\u05D0"));
    assertEquals("Prohibited string with RandALCat and LCat", mixed.getMessage());
  }

  @ParameterizedTest
  @ValueSource(ints = {0x00A0, 0x1680, 0x2000, 0x2001, 0x2002, 0x2003, 0x2004,
      0x2005, 0x2006, 0x2007, 0x2008, 0x2009, 0x200A, 0x200B, 0x202F, 0x205F, 0x3000})
  void testNonAsciiSpaces(int codePoint) {
    Profile profile = () -> EnumSet.of(Option.FORBID_NON_ASCII_SPACES);
    String character = String.valueOf(Character.toChars(codePoint));
    String characterHex = String.format(Locale.ROOT, "0x%4X", codePoint).replace(' ', '0');
    char[] example = ("I" + character + "X").toCharArray();
    IllegalArgumentException storedIllegal =
        assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example));
    assertEquals("Prohibited non-ASCII space \"" + characterHex + "\"", storedIllegal.getMessage());
    IllegalArgumentException queryIllegal =
        assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example));
    assertEquals("Prohibited non-ASCII space \"" + characterHex + "\"", queryIllegal.getMessage());
  }

  @Test
  void testUndefinedPreparation() {
    Profile profile = () -> EnumSet.noneOf(Option.class);
    IntStream unassigned = IntStream.rangeClosed(Character.MIN_CODE_POINT, Character.MAX_CODE_POINT)
        .filter(Tables::unassignedCodePoints);

    for (int cp : unassigned.toArray()) {
      String chars = new String(Character.toChars(cp));
      char[] example = ("abc" + chars + "def").toCharArray();
      assertDoesNotThrow(() -> profile.prepareQuery(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
      assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
    }
  }

  @Test
  void testProhibitionSurrogate() {
    Profile profile = () -> EnumSet.of(Option.FORBID_SURROGATE);
    IntStream unassigned = IntStream.rangeClosed(Character.MIN_CODE_POINT, Character.MAX_CODE_POINT)
        .filter(u -> Character.getType(u) == Character.SURROGATE);

    for (int cp : unassigned.toArray()) {
      String chars = new String(Character.toChars(cp));
      char[] example = ("abc" + chars + "def").toCharArray();
      assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
      assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
    }
  }

  @Test
  void testProhibitionPrivateUse() {
    Profile profile = () -> EnumSet.of(Option.FORBID_PRIVATE_USE);
    IntStream unassigned = IntStream.rangeClosed(Character.MIN_CODE_POINT, Character.MAX_CODE_POINT)
        .filter(u -> Character.getType(u) == Character.PRIVATE_USE);

    for (int cp : unassigned.toArray()) {
      String chars = new String(Character.toChars(cp));
      char[] example = ("abc" + chars + "def").toCharArray();
      assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
      assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
    }
  }

  @Test
  void testProhibitionControlCharacter() {
    Profile profile =
        () -> EnumSet.of(Option.FORBID_ASCII_CONTROL, Option.FORBID_NON_ASCII_CONTROL);
    IntStream unassigned = IntStream.rangeClosed(Character.MIN_CODE_POINT, Character.MAX_CODE_POINT)
        .filter(u -> Character.getType(u) == Character.CONTROL);

    for (int cp : unassigned.toArray()) {
      String chars = new String(Character.toChars(cp));
      char[] example = ("abc" + chars + "def").toCharArray();
      assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
      assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example),
          () -> "Character: " + chars + ", CodePoint: " + cp);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {0x0020, 0x00A0, 0x1680, 0x2000, 0x2001, 0x2002, 0x2003, 0x2004, 0x2005,
      0x2006, 0x2007, 0x2008, 0x2009, 0x200A, 0x200B, 0x202F, 0x205F, 0x3000})
  void testProhibitionSpaces(int cp) {
    Profile profile =
        () -> EnumSet.of(Option.FORBID_ASCII_SPACES, Option.FORBID_NON_ASCII_SPACES);

    String chars = new String(Character.toChars(cp));
    char[] example = ("abc" + chars + "def").toCharArray();
    assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example),
        () -> "Character: " + chars + ", CodePoint: " + cp);
    assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example),
        () -> "Character: " + chars + ", CodePoint: " + cp);
  }

  @ParameterizedTest
  @ValueSource(ints = {0x0340, 0x0341, 0x200E, 0x200F, 0x202A, 0x202B, 0x202C, 0x202D, 0x202E,
      0x206A, 0x206B, 0x206C, 0x206D, 0x206E, 0x206F})
  void testCheckBidiChangeDisplayProperties(int cp) {
    Profile profile = () -> EnumSet.of(Option.CHECK_BIDI);

    String chars = new String(Character.toChars(cp));
    char[] example = ("abc" + chars + "def").toCharArray();
    assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example),
        () -> "Character: " + chars + ", CodePoint: " + cp);
    assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example),
        () -> "Character: " + chars + ", CodePoint: " + cp);
  }

  @ParameterizedTest
  @ValueSource(ints = {0x0340, 0x0341, 0x200E, 0x200F, 0x202A, 0x202B, 0x202C, 0x202D, 0x202E,
      0x206A, 0x206B, 0x206C, 0x206D, 0x206E, 0x206F})
  void testProhibitionChangeDisplayProperties(int cp) {
    Profile profile = () -> EnumSet.of(Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED);

    String chars = new String(Character.toChars(cp));
    char[] example = ("abc" + chars + "def").toCharArray();
    assertThrows(IllegalArgumentException.class, () -> profile.prepareQuery(example),
        () -> "Character: " + chars + ", CodePoint: " + cp);
    assertThrows(IllegalArgumentException.class, () -> profile.prepareStored(example),
        () -> "Character: " + chars + ", CodePoint: " + cp);
  }

  @ParameterizedTest
  @ValueSource(strings = { "\u200B\u200C\u200D\u034F", "\uFEFF" })
  @EmptySource
  void testEmptyMap(String string) {
    Profile profile = () -> EnumSet.of(
        Option.MAP_TO_NOTHING,
        Option.NORMALIZE_KC,
        Option.CHECK_BIDI);
    String stored = profile.prepareStored(string);
    assertTrue(stored.isEmpty(), () -> stored.codePoints()
        .mapToObj(cp -> String.format(Locale.ROOT, "0x%04X", cp))
        .collect(Collectors.joining(", ")));
  }

}
