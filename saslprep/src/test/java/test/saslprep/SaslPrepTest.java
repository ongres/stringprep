/*
 * Copyright (c) 2019 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package test.saslprep;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.util.EnumSet;
import java.util.Locale;
import java.util.stream.Collectors;

import com.ongres.saslprep.SASLprep;
import com.ongres.stringprep.Option;
import com.ongres.stringprep.Profile;
import com.ongres.stringprep.Stringprep;
import com.ongres.stringprep.Tables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class SaslPrepTest {

  final SASLprep saslPrep = new SASLprep();

  @Test
  void service() {
    assertThrows(NullPointerException.class, () -> Stringprep.getProvider(null));
    Profile service = assertDoesNotThrow(() -> Stringprep.getProvider("SASLprep"));
    assertEquals(saslPrep.profile(), service.profile());
    assertEquals(EnumSet.of(
        Option.ADDITIONAL_MAPPING, // [StringPrep, C.1.2]
        Option.MAP_TO_NOTHING, // [StringPrep, B.1]
        Option.NORMALIZE_KC, // Normalization form KC
        Option.FORBID_NON_ASCII_SPACES, // [StringPrep, C.1.2]
        Option.FORBID_ASCII_CONTROL, // [StringPrep, C.2.1]
        Option.FORBID_NON_ASCII_CONTROL, // [StringPrep, C.2.2]
        Option.FORBID_PRIVATE_USE, // [StringPrep, C.3]
        Option.FORBID_NON_CHARACTER, // [StringPrep, C.4]
        Option.FORBID_SURROGATE, // [StringPrep, C.5]
        Option.FORBID_INAPPROPRIATE_FOR_PLAIN_TEXT, // [StringPrep, C.6]
        Option.FORBID_INAPPROPRIATE_FOR_CANON_REP, // [StringPrep, C.7]
        Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED, // [StringPrep, C.8]
        Option.FORBID_TAGGING, // [StringPrep, C.9]
        Option.CHECK_BIDI), // Bidirectional Characters
        service.profile());
    String withUnassignedChar = "\u0380";
    assertDoesNotThrow(() -> service.prepareQuery(withUnassignedChar));
    assertThrows(IllegalArgumentException.class,
        () -> service.prepareStored(withUnassignedChar));
  }

  @Test
  void examplesRtf() throws IOException {
    String example1 = "I\u00ADX";
    assertEquals("IX", saslPrep.prepareStored(example1));
    String example2 = "user";
    assertEquals(example2, saslPrep.prepareStored(example2));
    String example3 = "USER";
    assertEquals(example3, saslPrep.prepareStored(example3));
    String example4 = "ª";
    assertEquals("a", saslPrep.prepareStored(example4));
    String example5 = "Ⅸ";
    assertEquals("IX", saslPrep.prepareStored(example5));
    String example6 = "\u0007";
    try {
      saslPrep.prepareStored(example6);
      fail();
    } catch (IllegalArgumentException e) {
      assertEquals("Prohibited ASCII control \"0x0007\"", e.getMessage());
    }
    String example7 = "ا1";
    try {
      saslPrep.prepareStored(example7);
      fail();
    } catch (IllegalArgumentException e) {
      assertEquals("RandALCat character is not the first and the last character",
          e.getMessage());
    }
    String supplementary = "𠀀";
    assertEquals(supplementary, saslPrep.prepareStored(supplementary));

    String example8 = "\u2487\u017F\uFB03\u212A\u037E";
    assertEquals("(20)sffiK;", saslPrep.prepareStored(example8));
    String example9 = "¯\\_(⊙︿⊙)_/¯";
    assertEquals(" ̄\\_(⊙〈⊙)_/ ̄", saslPrep.prepareStored(example9));
    String example10 = "";
    assertEquals("", saslPrep.prepareStored(example10));
    String example11 = "I\u00ADX \u2168";
    assertEquals("IX IX", saslPrep.prepareStored(example11));

    assertThrows(NullPointerException.class, () -> saslPrep.prepareStored((String) null));

  }

  @Test
  void mappedToSpace() {
    assertEquals("a bcde", saslPrep.prepareStored("a\u00A0bcde"));
    assertEquals("ab cde", saslPrep.prepareStored("ab\u1680cde"));
    assertEquals("ABc de", saslPrep.prepareStored("ABc\u2000de"));
    assertEquals("a bcde ", saslPrep.prepareStored("a bcde\u2006"));
    assertEquals(" abcde", saslPrep.prepareStored("\u202Fabcde"));
    assertEquals("a bc d e", saslPrep.prepareStored("a\u202Fbc\u3000d\u205Fe"));
    // It's also in the table B.1 "Commonly mapped to nothing"
    assertEquals("a b", saslPrep.prepareStored("a\u200Bb"));
    assertEquals("a b", saslPrep.prepareQuery("a\u200Bb"));
  }

  @Test
  void bidi2() {
    // RandALCat character first *and* last is OK
    assertEquals("\u0627\u0031\u0627", saslPrep.prepareStored("\u0627\u0031\u0627"));
    // Both RandALCat character and LCat is not allowed
    try {
      saslPrep.prepareStored("\u0627\u0041\u0627");
      fail("Should throw IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      assertEquals("Prohibited string with RandALCat and LCat", e.getMessage());
    }
    // Both first and last RandALCat
    try {
      saslPrep.prepareStored("\u0627\u0031");
      fail("Should throw IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      assertEquals(
          "RandALCat character is not the first and the last character",
          e.getMessage());
    }
    try {
      saslPrep.prepareStored("\u0031\u0627");
      fail("Should throw IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      assertEquals(
          "RandALCat character is not the first and the last character",
          e.getMessage());
    }
    try {
      saslPrep.prepareStored("\u05BE\uFBA8a\u05BE\uFBA8"); // <right><right><left><right><right>
      fail("Should throw IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      assertEquals(
          "Prohibited string with RandALCat and LCat",
          e.getMessage());
    }
    try {
      saslPrep.prepareStored("a\u05BE\uFBA8abc\u05BE\uFBA8c"); // <right><right><left><right><right>
      fail("Should throw IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      assertEquals(
          "Prohibited string with RandALCat and LCat",
          e.getMessage());
    }
  }

  @Test
  void unassigned() {
    String withUnassignedChar = "a\u0588\u0380b";
    assertEquals(withUnassignedChar, saslPrep.prepareQuery(withUnassignedChar));
    IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
        () -> saslPrep.prepareStored(withUnassignedChar));
    assertEquals("Unassigned code point \"0x0588\"", e.getMessage());
  }

  @Test
  void unassignedIsNotNormalized() {
    // U+1F130 is assigned since Unicode 5.2, and its NFKC is "A"
    String admin = "\uD83C\uDD30dmin";
    assertThrows(IllegalArgumentException.class, () -> saslPrep.prepareStored(admin));
    assertEquals(admin, saslPrep.prepareQuery(admin));
  }

  @Test
  void prohibitedCharacters() {
    for (int cp = Character.MIN_CODE_POINT; cp <= Character.MAX_CODE_POINT; cp++) {
      if (isProhibited(cp) && !isRemovedBeforeTheCheck(cp)) {
        String value = "a" + new String(Character.toChars(cp)) + "b";
        String hex = Integer.toHexString(cp);
        assertThrows(IllegalArgumentException.class, () -> saslPrep.prepareStored(value), hex);
        assertThrows(IllegalArgumentException.class, () -> saslPrep.prepareQuery(value), hex);
      }
    }
  }

  @Test
  void prohibitedCharactersRemovedBeforeTheCheck() {
    // The prohibition is for the output, see the errata 1812 of the RFC 4013
    assertEquals("\u00E0b", saslPrep.prepareStored("a\u0340b"));
    assertEquals("\u00E1b", saslPrep.prepareStored("a\u0341b"));
    assertEquals("ab", saslPrep.prepareStored("a\u200C\u200D\u2060\uFEFFb"));
  }

  private static boolean isProhibited(int cp) {
    return Tables.prohibitionAsciiControl(cp)
        || Tables.prohibitionNonAsciiControl(cp)
        || Tables.prohibitionPrivateUse(cp)
        || Tables.prohibitionNonCharacterCodePoints(cp)
        || Tables.prohibitionSurrogateCodes(cp)
        || Tables.prohibitionInappropriatePlainText(cp)
        || Tables.prohibitionInappropriateCanonicalRepresentation(cp)
        || Tables.prohibitionChangeDisplayProperties(cp)
        || Tables.prohibitionTaggingCharacters(cp);
  }

  private static boolean isRemovedBeforeTheCheck(int cp) {
    // U+0340 and U+0341 are normalized to U+0300 and U+0301
    return Tables.mapToNothing(cp) || cp == 0x0340 || cp == 0x0341;
  }

  @Test
  void profileCannotBeModified() {
    assertThrows(UnsupportedOperationException.class,
        () -> saslPrep.profile().remove(Option.FORBID_ASCII_CONTROL));
    assertThrows(IllegalArgumentException.class, () -> saslPrep.prepareStored("\u0007"));
  }

  @Test
  void returnsNewArray() {
    char[] ascii = "pencil ~!".toCharArray();
    assertArrayEquals(ascii, saslPrep.prepareStored(ascii));
    assertNotSame(ascii, saslPrep.prepareStored(ascii));
    assertNotSame(ascii, saslPrep.prepareQuery(ascii));
    char[] latin = "contrase\u00F1a".toCharArray();
    assertArrayEquals(latin, saslPrep.prepareStored(latin));
    assertNotSame(latin, saslPrep.prepareStored(latin));
  }

  @Test
  void nullArray() {
    assertThrows(NullPointerException.class, () -> saslPrep.prepareStored((char[]) null));
    assertThrows(NullPointerException.class, () -> saslPrep.prepareQuery((char[]) null));
  }

  @ParameterizedTest
  @ValueSource(strings = { "\u200C\u200D\u034F", "\uFEFF" })
  @EmptySource
  void testEmptyMap(String string) {
    String stored = saslPrep.prepareStored(string);
    assertTrue(stored.isEmpty(), () -> stored.codePoints()
        .mapToObj(cp -> String.format(Locale.ROOT, "0x%04X", cp))
        .collect(Collectors.joining(", ")));
  }

  @Test
  void testAdditionalMappingOptions() {
    String stored = saslPrep.prepareStored("\uFEFF\u2000\u3000\u00A0\uFEFF");
    assertEquals("   ", stored,
        stored.codePoints()
            .mapToObj(cp -> String.format(Locale.ROOT, "0x%04X", cp))
            .collect(Collectors.joining(", ")));
  }

}
