/*
 * Copyright (c) 2026 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package test.stringprep;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.stream.Stream;

import com.ongres.stringprep.Option;
import com.ongres.stringprep.Tables;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Compares the generated tables with the text of the RFC 3454, for all the code points.
 *
 * <p>The files are the same used to generate the tables, but they are parsed here without using any
 * code of the generator.
 */
class TablesRfcTest {

  static Stream<Arguments> codePointTables() {
    return Stream.of(
        table("a1", 396, Tables::unassignedCodePoints),
        table("b1", 27, Tables::mapToNothing),
        table("c1.1", 1, Tables::prohibitionAsciiSpace),
        table("c1.2", 17, Tables::prohibitionNonAsciiSpace),
        table("c2.1", 2, Tables::prohibitionAsciiControl),
        table("c2.2", 16, Tables::prohibitionNonAsciiControl),
        table("c3", 3, Tables::prohibitionPrivateUse),
        table("c4", 18, Tables::prohibitionNonCharacterCodePoints),
        table("c5", 1, Tables::prohibitionSurrogateCodes),
        table("c6", 5, Tables::prohibitionInappropriatePlainText),
        table("c7", 1, Tables::prohibitionInappropriateCanonicalRepresentation),
        table("c8", 15, Tables::prohibitionChangeDisplayProperties),
        table("c9", 2, Tables::prohibitionTaggingCharacters),
        table("d1", 34, Tables::bidirectionalPropertyRorAL),
        table("d2", 360, Tables::bidirectionalPropertyL));
  }

  static Stream<Arguments> mappingTables() {
    return Stream.of(
        mapping("b2", 1371, Tables::mapWithNfkc),
        mapping("b3", 838, Tables::mapWithoutNormalization));
  }

  static Stream<Arguments> prohibitionOptions() {
    return Stream.of(
        arguments("c1.1", Option.FORBID_ASCII_SPACES),
        arguments("c1.2", Option.FORBID_NON_ASCII_SPACES),
        arguments("c2.1", Option.FORBID_ASCII_CONTROL),
        arguments("c2.2", Option.FORBID_NON_ASCII_CONTROL),
        arguments("c3", Option.FORBID_PRIVATE_USE),
        arguments("c4", Option.FORBID_NON_CHARACTER),
        arguments("c5", Option.FORBID_SURROGATE),
        arguments("c6", Option.FORBID_INAPPROPRIATE_FOR_PLAIN_TEXT),
        arguments("c7", Option.FORBID_INAPPROPRIATE_FOR_CANON_REP),
        arguments("c8", Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED),
        arguments("c9", Option.FORBID_TAGGING));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("codePointTables")
  void codePointsMatchTheRfc(String file, int lines, IntPredicate table) throws IOException {
    assertEquals(lines, readTable(file).size());
    BitSet expected = readCodePoints(file);
    BitSet actual = new BitSet();
    for (int cp = Character.MIN_CODE_POINT; cp <= Character.MAX_CODE_POINT; cp++) {
      actual.set(cp, table.test(cp));
    }
    actual.xor(expected);
    assertEquals("{}", actual.toString(), "Code points that differ from the RFC table " + file);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("mappingTables")
  void mappingsMatchTheRfc(String file, int lines, IntFunction<int[]> table) throws IOException {
    Map<Integer, int[]> expected = new HashMap<>();
    for (String line : readTable(file)) {
      String[] fields = line.split(";");
      expected.put(Integer.parseInt(fields[0].trim(), 16),
          Arrays.stream(fields[1].trim().split("\\s+"))
              .mapToInt(hex -> Integer.parseInt(hex, 16)).toArray());
    }
    assertEquals(lines, expected.size());
    for (int cp = Character.MIN_CODE_POINT; cp <= Character.MAX_CODE_POINT; cp++) {
      int codePoint = cp;
      assertArrayEquals(expected.getOrDefault(cp, new int[] {cp}), table.apply(cp),
          () -> file + ": " + Integer.toHexString(codePoint));
    }
  }

  @ParameterizedTest(name = "{0} {1}")
  @MethodSource("prohibitionOptions")
  void optionProhibitsOnlyItsTable(String file, Option option) throws IOException {
    BitSet expected = readCodePoints(file);
    BitSet actual = new BitSet();
    for (int cp = Character.MIN_CODE_POINT; cp <= Character.MAX_CODE_POINT; cp++) {
      actual.set(cp, Profiles.rejectsQuery(cp, option));
    }
    actual.xor(expected);
    assertEquals("{}", actual.toString(), "Code points that differ from the RFC table " + file);
  }

  private static Arguments table(String file, int lines, IntPredicate table) {
    return arguments(file, lines, table);
  }

  private static Arguments mapping(String file, int lines, IntFunction<int[]> table) {
    return arguments(file, lines, table);
  }

  private static BitSet readCodePoints(String file) throws IOException {
    BitSet codePoints = new BitSet();
    for (String line : readTable(file)) {
      String[] range = line.split(";")[0].trim().split("-");
      int first = Integer.parseInt(range[0], 16);
      int last = Integer.parseInt(range[range.length - 1], 16);
      codePoints.set(first, last + 1);
    }
    return codePoints;
  }

  private static List<String> readTable(String file) throws IOException {
    InputStream resource = TablesRfcTest.class.getResourceAsStream("/rfcs/" + file + ".txt");
    assertNotNull(resource, file);
    List<String> lines = new ArrayList<>();
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource, UTF_8))) {
      String line = reader.readLine();
      while (line != null) {
        if (!line.trim().isEmpty()) {
          lines.add(line);
        }
        line = reader.readLine();
      }
    }
    return lines;
  }

}
