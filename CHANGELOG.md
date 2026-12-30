# Changelog

All notable changes to this project will be documented in this file.

## [Unreleased]

## [2.5] - 2026-12-30

### :boom: Behavior changes

These changes affect the result for some uncommon characters. A credential created by a previous version of this library from a user name or password that contains them could stop matching, and may need to be reset.

- The code points unassigned in Unicode 3.2 are now rejected in "stored strings" before the normalization, and are not normalized in "queries". Previously 698 code points like `U+1F130` or `U+1D31` were accepted because `java.text.Normalizer` uses a newer version of Unicode that maps them to other characters. The result no longer depends on the Unicode version of the running JDK.
- `SASLprep` maps `U+200B` (ZERO WIDTH SPACE) to a space, the same as PostgreSQL. Previously it was removed.
- The mapping of `Option.ADDITIONAL_MAPPING` takes precedence over `Option.MAP_TO_NOTHING` and the case-folding options. Previously it was ignored if a case-folding option was set.
- `SASLprep.profile()` and `Nameprep.profile()` return an unmodifiable set.

### :bug: Bug Fixes

- `Nameprep` could return uppercase characters, now the result is always case-folded.
- Reject the unpaired surrogates of the input, two of them could be joined if the characters between them were mapped to nothing.
- Accept a `Profile` that returns an empty set that is not an `EnumSet`.

### :lock: Security

- The `char[]` methods of `SASLprep` don't copy the printable US-ASCII strings to any other object than the returned array.
- The intermediate arrays are zeroed out also when the string is rejected.
- Document that the clearing of non-ASCII strings is a best effort, that the prepared string can be empty, and that the length of untrusted input should be limited.

### :rocket: Performance

- Avoid the normalization of US-ASCII strings, and don't normalize twice.
- Reduce the number of table lookups.

### :building_construction: Infrastructure & Build

- Build and test with JDK 21 and 25, each one has a different version of Unicode.
- Upgraded Maven to 3.10.3 and Maven Wrapper to 3.4.0.

### :ghost: Maintenance

- Updated project dependencies and Maven plugins to their latest stable versions.

## [2.4] - 2026-06-04

### :bug: Bug Fixes

- Fixed Reproducible Build.

### :ghost: Maintenance

- Updated project dependencies and Maven plugins to their latest stable versions.
- Remove sonar-maven-plugin and cyclonedx-maven-plugin.

## [2.3] - 2026-05-12

### :bug: Bug Fixes

- Fixed an `ArrayIndexOutOfBoundsException` that occurred when mapping characters to an empty output.
- Optimized throughput and reduced heap churn by utilizing `Normalizer.isNormalized()` to avoid unnecessary processing.

### :lock: Security

- Introduced `SecureStringBuilder` to safely handle sensitive data and allow for immediate memory clearing during stringprep operations.

### :building_construction: Infrastructure & Build

- Updated build environment to Java 25.
- Upgraded Maven wrapper/requirement to 3.9.15.

### :ghost: Maintenance

- Updated project dependencies and Maven plugins to their latest stable versions.
- Refactored Stringprep internal logic to store the EnumSet directly, replacing 18 individual boolean flags for better maintainability and reduced memory footprint.

## [2.2] - 2024-06-25

### :building_construction: Improvements

- Ensure the LICENSE file is included in the Jar file.
- Fix reproducible build.

### :ghost: Maintenance

- Migrate the main repo back to GitHub.
- Updated dependencies and maven plugins.

## [2.1] - 2024-04-01

### :bug: Bug Fixes

- `Stringprep::getProvider` was not working on the module path.

### :sparkles: New features

- The Profile interface now has overloaded methods with `char[]` versions.

### :building_construction: Improvements

- The Java modules profiles `com.ongres.saslprep` and `com.ongres.nameprep` have implied readability with `com.ongres.stringprep`.
- Exports the packages of the profiles in the module declaration to allow creating instances without the ServiceLoader lookup.
- Introduce the annotation `@ProfileName` to declare the name of the profile used for ServiceLoader lookup.
- Now the released jars are reproducible.
- Publish CycloneDX SBOM.

## [2.0] - 2021-02-01

### :boom: Breaking changes

- Full rewrite of the `stringprep` implementation, this release is compatible with Java 8+.

### :sparkles: New features

- The stringprep profiles can be created by implementing the `Profile` interface.
- New module `nameprep` implementing the stringprep `Profile`.
- Create Multi-release Modular JARs, the modules names are:
  - `com.ongres.stringprep`
  - `com.ongres.saslprep`
  - `com.ongres.nameprep`

### :building_construction: Improvements

- Refactor of the `stringprep` implementation to make it extensible and modular, now this implemenation is considered feature-complete.
- Change the module `saslprep` to implement the stringprep `Profile` interface.

[2.0]: https://github.com/ongres/stringprep/compare/1.1...2.0
[2.1]: https://github.com/ongres/stringprep/compare/2.0...2.1
[2.2]: https://github.com/ongres/stringprep/compare/2.1...2.2
[2.3]: https://github.com/ongres/stringprep/compare/2.2...2.3
[2.4]: https://github.com/ongres/stringprep/compare/2.3...2.4
[2.5]: https://github.com/ongres/stringprep/compare/2.4...2.5
[Unreleased]: https://github.com/ongres/stringprep/compare/2.5...main
