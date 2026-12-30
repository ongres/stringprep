/*
 * Copyright (c) 2019 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.stringprep;

import java.nio.CharBuffer;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * Java implementation of StringPrep (RFC 3454).
 *
 * @see <a href="https://tools.ietf.org/html/rfc3454">RFC 3454</a>
 * @version 2.0
 */
public final class Stringprep {

  private static final char LAST_ASCII = 0x7F;
  private static final String UNASSIGNED_MESSAGE = "Unassigned code point";
  private static final String SURROGATE_MESSAGE = "Prohibited surrogate code point";

  private final Profile profile;
  private final Set<Option> options;
  private final boolean forbidUnassigned;

  /**
   * Create a Stringprep instance based on a {@link Profile} {@link Option}s and the two different
   * types of strings in typical protocols where internationalized strings are used: "stored
   * strings" and "queries".
   *
   * @param profile includes the options to implement a Stringprep profile.
   * @param storedStrings "stored strings" MUST NOT contain unassigned code points, "queries" MAY
   *        include them.
   * @throws NullPointerException if {@code profile} is {@code null}.
   */
  Stringprep(Profile profile, boolean storedStrings) {
    this.profile = Objects.requireNonNull(profile);
    this.forbidUnassigned = storedStrings;
    // Not EnumSet.copyOf, it rejects an empty collection that is not itself an EnumSet
    this.options = EnumSet.noneOf(Option.class);
    this.options.addAll(Objects.requireNonNull(profile.profile()));
    if (options.contains(Option.CHECK_BIDI) && !options.contains(Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED)) {
      this.options.add(Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED);
    }
  }

  /**
   * Lookup the provider service that contains the profile.
   *
   * @param profileName name of the profile to lookup from the ServiceLoader.
   * @return Profile if there is a provider match.
   * @throws IllegalArgumentException if no provider is found.
   * @throws NullPointerException if {@code profileName} is {@code null}.
   */
  public static Profile getProvider(String profileName) {
    Objects.requireNonNull(profileName, "The profile name must not be null");
    Profile profile = StringprepLocator.getProfile(profileName);
    if (profile == null) {
      throw new IllegalArgumentException("No provider found for: " + profileName);
    }
    return profile;
  }

  /**
   * Preparation of Internationalized Strings.
   *
   * <p>The steps for preparing strings are:
   *
   * <ol> <li>Map -- For each character in the input, check if it has a mapping and, if so, replace
   * it with its mapping. This is described in <a
   * href="https://tools.ietf.org/html/rfc3454#section-3">section 3</a>.
   *
   * <li>Normalize -- Possibly normalize the result of step 1 using Unicode normalization. This is
   * described in <a href="https://tools.ietf.org/html/rfc3454#section-4">section 4</a>.
   *
   * <li>Prohibit -- Check for any characters that are not allowed in the output. If any are found,
   * return an error. This is described in <a
   * href="https://tools.ietf.org/html/rfc3454#section-5">section 5</a>.
   *
   * <li>Check bidi -- Possibly check for right-to-left characters, and if any are found, make sure
   * that the whole string satisfies the requirements for bidirectional strings. If the string does
   * not satisfy the requirements for bidirectional strings, return an error. This is described in
   * <a href="https://tools.ietf.org/html/rfc3454#section-6">section 6</a>. </ol>
   *
   * @param string to prepare.
   *
   * @return The prepared string following the options of the profile, it's empty if all the
   *         characters are mapped to nothing.
   * @throws IllegalArgumentException if there are prohibited, unassigned or bidi characters
   *         depending on the profile used.
   * @throws NullPointerException if {@code string} is {@code null}.
   */
  char[] prepare(final char[] string) {
    Objects.requireNonNull(string, "The string to prepare must not be null");
    if (string.length == 0) {
      return string;
    }

    // 1) Map -- For each character in the input, check if it has a mapping
    // and, if so, replace it with its mapping.
    return prepareMapped(map(string));
  }

  /**
   * Do the steps that follow the mapping.
   *
   * @param mapped result of the mapping step. This method takes ownership of the array, it's zeroed
   *        out unless it's the one returned.
   * @return The prepared string.
   */
  char[] prepareMapped(final char[] mapped) {
    char[] value = mapped;
    boolean prepared = false;
    try {
      // 2) Normalize -- Possibly normalize the result of step 1 using Unicode
      // normalization.
      if (options.contains(Option.NORMALIZE_KC) && !isAscii(value)) {
        char[] normalized = normalize(value);
        Arrays.fill(value, '\0');
        value = normalized;
      }

      // 3) Prohibit -- Check for any characters that are not allowed in the
      // output. If any are found, return an error.
      int codePoint;
      for (int i = 0; i < value.length; i += Character.charCount(codePoint)) {
        codePoint = Character.codePointAt(value, i);
        prohibitedOutput(codePoint);
      }

      // 4) Check bidi -- Possibly check for right-to-left characters, and if
      // any are found, make sure that the whole string satisfies the
      // requirements for bidirectional strings. If the string does not
      // satisfy the requirements for bidirectional strings, return an
      // error.
      if (options.contains(Option.CHECK_BIDI)) {
        checkBidi(value);
      }

      prepared = true;
      return value;
    } finally {
      if (!prepared) {
        // The string was rejected, don't leave a copy of it in memory.
        Arrays.fill(value, '\0');
      }
    }
  }

  private char[] map(char[] string) {
    try (SecureStringBuilder mapping = new SecureStringBuilder(string.length + 16)) {
      for (int codePoint, i = 0; i < string.length; i += Character.charCount(codePoint)) {
        codePoint = Character.codePointAt(string, i);
        prohibitedInput(codePoint);

        // - Any additional mapping tables specific to the profile. A profile can
        // alter the mapping tables of appendix B, so its mapping goes first.
        if (options.contains(Option.ADDITIONAL_MAPPING)) {
          int[] mapped = profile.additionalMappingTable(codePoint);
          if (mapped.length != 1 || mapped[0] != codePoint) {
            appendAll(mapping, mapped);
            continue;
          }
        }

        if (options.contains(Option.MAP_TO_NOTHING) && Tables.mapToNothing(codePoint)) { // NOPMD
          // The following characters are simply deleted from the input (that is,
          // they are mapped to nothing) because their presence or absence in
          // protocol identifiers should not make two strings different. They are
          // listed in Table B.1.
        } else if (options.contains(Option.NORMALIZE_KC) && options.contains(Option.CASE_FOLD_NFKC)) {
          // appendix B.2 is for profiles that also use Unicode
          // normalization form KC
          appendAll(mapping, Tables.mapWithNfkc(codePoint));
        } else if (!options.contains(Option.NORMALIZE_KC) && options.contains(Option.CASE_FOLD_NO_NORMALIZATION)) {
          // while appendix B.3 is for profiles that do
          // not use Unicode normalization
          appendAll(mapping, Tables.mapWithoutNormalization(codePoint));
        } else {
          mapping.appendCodePoint(codePoint);
        }
      }
      return mapping.toCharArray();
    }
  }

  private static void appendAll(SecureStringBuilder builder, int[] codePoints) {
    for (int codePoint : codePoints) {
      builder.appendCodePoint(codePoint);
    }
  }

  /**
   * Checks that must be done on the input, because the next steps can hide the character.
   *
   * <p>{@link Normalizer} uses the Unicode version of the running JDK, but stringprep is defined on
   * Unicode 3.2. A code point that was unassigned in 3.2 could be normalized, or mapped by the
   * profile, to an assigned one, and the check of the output would never see it.
   *
   * <p>In the same way, two unpaired surrogates become a valid pair if the characters between them
   * are mapped to nothing.
   */
  private void prohibitedInput(int codePoint) {
    checkProhibited(forbidUnassigned,
        Tables::unassignedCodePoints, codePoint, UNASSIGNED_MESSAGE);
    checkProhibited(options.contains(Option.FORBID_SURROGATE),
        Tables::prohibitionSurrogateCodes, codePoint, SURROGATE_MESSAGE);
  }

  private static boolean isAscii(char[] value) {
    for (char c : value) {
      if (c > LAST_ASCII) {
        return false;
      }
    }
    return true;
  }

  /**
   * Normalize with form KC only the code points assigned in Unicode 3.2.
   *
   * <p>The unassigned code points, only present in "queries", are copied as they are and nothing is
   * reordered or composed across them, that's how a Unicode 3.2 normalizer handles them. The
   * normalization of the assigned code points is stable, so the result doesn't depend on the Unicode
   * version of the running JDK.
   */
  private static char[] normalize(char[] value) {
    try (SecureStringBuilder normalized = new SecureStringBuilder(value.length + 16)) {
      int start = 0;
      for (int codePoint, i = 0; i < value.length; i += Character.charCount(codePoint)) {
        codePoint = Character.codePointAt(value, i);
        if (Tables.unassignedCodePoints(codePoint)) {
          appendNormalized(normalized, value, start, i);
          normalized.appendCodePoint(codePoint);
          start = i + Character.charCount(codePoint);
        }
      }
      appendNormalized(normalized, value, start, value.length);
      return normalized.toCharArray();
    }
  }

  private static void appendNormalized(SecureStringBuilder builder, char[] value, int start, int end) {
    if (start < end) {
      String normalized = Normalizer.normalize(CharBuffer.wrap(value, start, end - start),
          Normalizer.Form.NFKC);
      for (int codePoint, i = 0; i < normalized.length(); i += Character.charCount(codePoint)) {
        codePoint = normalized.codePointAt(i);
        builder.appendCodePoint(codePoint);
      }
    }
  }

  private static void checkBidi(char[] value) {
    // 1) The characters in section 5.8 MUST be prohibited.
    // Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED

    if (!contains(value, Tables::bidirectionalPropertyRorAL)) {
      return;
    }
    // 2) If a string contains any RandALCat character,
    // the string MUST NOT contain any LCat character.
    if (contains(value, Tables::bidirectionalPropertyL)) {
      throw new IllegalArgumentException("Prohibited string with RandALCat and LCat");
    }
    // 3) If a string contains any RandALCat character, a RandALCat
    // character MUST be the first character of the string, and a
    // RandALCat character MUST be the last character of the string.
    if (!Tables.bidirectionalPropertyRorAL(Character.codePointAt(value, 0))
        || !Tables.bidirectionalPropertyRorAL(Character.codePointBefore(value, value.length))) {
      throw new IllegalArgumentException(
          "RandALCat character is not the first and the last character");
    }
  }

  private static boolean contains(char[] value, IntPredicate table) {
    for (int codePoint, i = 0; i < value.length; i += Character.charCount(codePoint)) {
      codePoint = Character.codePointAt(value, i);
      if (table.test(codePoint)) {
        return true;
      }
    }
    return false;
  }

  private void prohibitedOutput(int codePoint) {
    // - Any additional characters that are prohibited as output specific to
    // the profile
    checkProhibited(options.contains(Option.FORBID_ADDITIONAL_CHARACTERS),
        profile::prohibitedAdditionalCharacters, codePoint, "Prohibited code point");

    checkProhibited(options.contains(Option.FORBID_ASCII_SPACES),
        Tables::prohibitionAsciiSpace, codePoint, "Prohibited ASCII space");
    checkProhibited(options.contains(Option.FORBID_NON_ASCII_SPACES),
        Tables::prohibitionNonAsciiSpace, codePoint, "Prohibited non-ASCII space");
    checkProhibited(options.contains(Option.FORBID_ASCII_CONTROL),
        Tables::prohibitionAsciiControl, codePoint, "Prohibited ASCII control");
    checkProhibited(options.contains(Option.FORBID_NON_ASCII_CONTROL),
        Tables::prohibitionNonAsciiControl, codePoint, "Prohibited non-ASCII control");
    checkProhibited(options.contains(Option.FORBID_PRIVATE_USE),
        Tables::prohibitionPrivateUse, codePoint, "Prohibited private use character");
    checkProhibited(options.contains(Option.FORBID_NON_CHARACTER),
        Tables::prohibitionNonCharacterCodePoints, codePoint, "Prohibited non-character code point");
    checkProhibited(options.contains(Option.FORBID_SURROGATE),
        Tables::prohibitionSurrogateCodes, codePoint, SURROGATE_MESSAGE);
    checkProhibited(options.contains(Option.FORBID_INAPPROPRIATE_FOR_PLAIN_TEXT),
        Tables::prohibitionInappropriatePlainText, codePoint, "Prohibited plain text code point");
    checkProhibited(options.contains(Option.FORBID_INAPPROPRIATE_FOR_CANON_REP),
        Tables::prohibitionInappropriateCanonicalRepresentation, codePoint, "Prohibited non-canonical code point");
    checkProhibited(options.contains(Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED),
        Tables::prohibitionChangeDisplayProperties, codePoint, "Prohibited control character");
    checkProhibited(options.contains(Option.FORBID_TAGGING),
        Tables::prohibitionTaggingCharacters, codePoint, "Prohibited tagging character");

    // All code points not assigned in the character repertoire named in a
    // stringprep profile are called "unassigned code points". Stored
    // strings using the profile MUST NOT contain any unassigned code
    // points. Queries for matching strings MAY contain unassigned code
    // points.
    checkProhibited(forbidUnassigned,
        Tables::unassignedCodePoints, codePoint, UNASSIGNED_MESSAGE);
  }

  private static void checkProhibited(boolean forbid, IntPredicate tableCheck, int codePoint,
      String msg) {
    if (forbid && tableCheck.test(codePoint)) {
      throw new IllegalArgumentException(
          String.format(Locale.ROOT, "%s \"0x%04X\"", msg, codePoint));
    }
  }

}
