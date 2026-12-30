/*
 * Copyright (c) 2019 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.saslprep;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import com.ongres.stringprep.Option;
import com.ongres.stringprep.Profile;
import com.ongres.stringprep.ProfileName;
import com.ongres.stringprep.Tables;

/**
 * SASLprep: Stringprep Profile for User Names and Passwords.
 *
 * <p>The use of simple user names and passwords in authentication and authorization is pervasive on
 * the Internet. To increase the likelihood that user name and password input and comparison work in
 * ways that make sense for typical users throughout the world, this document defines rules for
 * preparing internationalized user names and passwords for comparison. For simplicity and
 * implementation ease, a single algorithm is defined for both user names and passwords.
 */
@ProfileName("SASLprep")
public final class SASLprep implements Profile {

  private static final char FIRST_PRINTABLE_ASCII = ' ';
  private static final char LAST_PRINTABLE_ASCII = '~';

  private final Set<Option> saslprepProfile;

  /**
   * Construct an instance of the {@code SASLprep} profile.
   */
  public SASLprep() {
    this.saslprepProfile = Collections.unmodifiableSet(EnumSet.of(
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
        Option.CHECK_BIDI)); // Bidirectional Characters
  }

  @Override
  public Set<Option> profile() {
    return saslprepProfile;
  }

  @Override
  public char[] prepareQuery(char[] string) {
    return isPrintableAscii(string) ? string.clone() : Profile.super.prepareQuery(string);
  }

  @Override
  public char[] prepareStored(char[] string) {
    return isPrintableAscii(string) ? string.clone() : Profile.super.prepareStored(string);
  }

  /**
   * SASLprep never changes nor prohibits the printable US-ASCII characters, so there is nothing to
   * prepare, and the most common passwords don't get copied to other objects.
   */
  private static boolean isPrintableAscii(char[] string) {
    Objects.requireNonNull(string, "The string to prepare must not be null");
    for (char c : string) {
      if (c < FIRST_PRINTABLE_ASCII || c > LAST_PRINTABLE_ASCII) {
        return false;
      }
    }
    return true;
  }

  /**
   * Non-ASCII space characters that can be mapped to SPACE (U+0020).
   *
   * <p>ZERO WIDTH SPACE (U+200B) is a non-ASCII space [StringPrep, C.1.2] and is also commonly mapped
   * to nothing [StringPrep, B.1]. It's mapped to SPACE, the same as PostgreSQL does.
   */
  @Override
  public int[] additionalMappingTable(int codePoint) {
    // - non-ASCII space characters [StringPrep, C.1.2] that can be
    // mapped to SPACE (U+0020)
    return Tables.prohibitionNonAsciiSpace(codePoint)
        ? new int[] {0x0020}
        : new int[] {codePoint};
  }

}
