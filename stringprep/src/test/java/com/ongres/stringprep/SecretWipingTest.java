/*
 * Copyright (c) 2026 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.stringprep;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.EnumSet;

import org.junit.jupiter.api.Test;

/**
 * Checks that the intermediate arrays are zeroed out. It's in the same package because those arrays
 * are not reachable from the public API.
 */
class SecretWipingTest {

  private static final Profile PROFILE = () -> EnumSet.of(Option.NORMALIZE_KC,
      Option.FORBID_ASCII_CONTROL, Option.CHECK_BIDI);

  private final Stringprep stringprep = new Stringprep(PROFILE, true);

  @Test
  void closeWipesTheBuffer() {
    SecureStringBuilder builder = new SecureStringBuilder(4);
    builder.appendCodePoint('a');
    builder.appendCodePoint(0x1D11E);
    char[] buffer = builder.internalBuffer();
    assertArrayEquals(new char[] {'a', '\uD834', '\uDD1E', '\0'}, buffer);
    builder.close();
    assertArrayEquals(new char[4], buffer);
    assertThrows(IllegalStateException.class, () -> builder.appendCodePoint('a'));
    assertThrows(IllegalStateException.class, builder::toCharArray);
    builder.close(); // no-op
  }

  @Test
  void resizeWipesTheOldBuffer() {
    try (SecureStringBuilder builder = new SecureStringBuilder(2)) {
      builder.appendCodePoint('a');
      builder.appendCodePoint('b');
      char[] oldBuffer = builder.internalBuffer();
      builder.appendCodePoint('c');
      assertNotSame(oldBuffer, builder.internalBuffer());
      assertArrayEquals(new char[2], oldBuffer);
      assertArrayEquals("abc".toCharArray(), builder.toCharArray());
    }
  }

  @Test
  void growsFromZeroCapacity() {
    try (SecureStringBuilder builder = new SecureStringBuilder(0)) {
      assertArrayEquals(new char[0], builder.toCharArray());
      builder.appendCodePoint(0x1D11E);
      assertArrayEquals(Character.toChars(0x1D11E), builder.toCharArray());
    }
  }

  @Test
  void negativeCapacity() {
    assertThrows(IllegalArgumentException.class, () -> new SecureStringBuilder(-1));
  }

  @Test
  void returnedArrayIsNotWiped() {
    char[] mapped = "abc".toCharArray();
    assertSame(mapped, stringprep.prepareMapped(mapped));
    assertArrayEquals("abc".toCharArray(), mapped);
  }

  @Test
  void normalizedArrayIsWiped() {
    char[] mapped = "e\u0301".toCharArray();
    assertArrayEquals(new char[] {'\u00E9'}, stringprep.prepareMapped(mapped));
    assertArrayEquals(new char[2], mapped);
  }

  @Test
  void prohibitedArrayIsWiped() {
    char[] mapped = "abc\u0007".toCharArray();
    assertThrows(IllegalArgumentException.class, () -> stringprep.prepareMapped(mapped));
    assertArrayEquals(new char[4], mapped);
  }

  @Test
  void inputIsNeverModified() {
    char[] input = "\u0627\u00E9\u0627".toCharArray();
    assertThrows(IllegalArgumentException.class, () -> stringprep.prepare(input));
    assertArrayEquals("\u0627\u00E9\u0627".toCharArray(), input);
  }

}
