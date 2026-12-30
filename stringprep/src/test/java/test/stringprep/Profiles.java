/*
 * Copyright (c) 2026 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package test.stringprep;

import java.util.Arrays;
import java.util.EnumSet;

import com.ongres.stringprep.Option;
import com.ongres.stringprep.Profile;

/**
 * Helper to create on-the-fly profiles.
 */
final class Profiles {

  private Profiles() {
    throw new AssertionError();
  }

  static Profile of(Option... options) {
    EnumSet<Option> set = EnumSet.noneOf(Option.class);
    set.addAll(Arrays.asList(options));
    return () -> set;
  }

  static boolean rejectsQuery(int codePoint, Option option) {
    try {
      of(option).prepareQuery(Character.toChars(codePoint));
      return false;
    } catch (IllegalArgumentException e) {
      return true;
    }
  }

}
