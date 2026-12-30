# Stringprep (RFC 3454) Java implementation

![Maven Central Version](https://img.shields.io/maven-central/v/com.ongres.stringprep/stringprep-aggregator)
[![Reproducible Builds](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/jvm-repo-rebuild/reproducible-central/master/content/com/ongres/stringprep/badge.json)](https://github.com/jvm-repo-rebuild/reproducible-central/blob/master/content/com/ongres/stringprep/README.md)
![GitHub License](https://img.shields.io/github/license/ongres/stringprep)

> Preparation of Internationalized Strings ("stringprep")

## Overview

This project implements the [RFC 3454](https://tools.ietf.org/html/rfc3454) Preparation of Internationalized Strings ("stringprep") in pure Java.

[![Maven Central](https://img.shields.io/badge/maven--central-stringprep-informational?style=for-the-badge&logo=apache-maven&logoColor=red)](https://maven-badges.herokuapp.com/maven-central/com.ongres.stringprep/stringprep)

The stringprep protocol does not stand on its own; it has to be used by other protocols at precisely-defined places in those other protocols.

## Profiles

### SASLprep (RFC 4013)

`SASLprep` is a profile of stringprep for user names and passwords ([RFC 4013](https://tools.ietf.org/html/rfc4013)).

Import Maven dependency:

[![Maven Central](https://img.shields.io/badge/maven--central-saslprep-informational?style=for-the-badge&logo=apache-maven&logoColor=red)](https://maven-badges.herokuapp.com/maven-central/com.ongres.stringprep/saslprep)

```xml
<dependency>
  <groupId>com.ongres.stringprep</groupId>
  <artifactId>saslprep</artifactId>
  <version>2.5</version>
</dependency>
```

### Nameprep (RFC 3491)

`Nameprep` is a Stringprep Profile for Internationalized Domain Names (IDN) ([RFC 3491](https://tools.ietf.org/html/rfc3491)).

Import Maven dependency:

[![Maven Central](https://img.shields.io/badge/maven--central-nameprep-informational?style=for-the-badge&logo=apache-maven&logoColor=red)](https://maven-badges.herokuapp.com/maven-central/com.ongres.stringprep/nameprep)

```xml
<dependency>
  <groupId>com.ongres.stringprep</groupId>
  <artifactId>nameprep</artifactId>
  <version>2.5</version>
</dependency>
```

## Usage

The normal usage is to import the dependency of the Stringprep profile to use, and lookup the provider service that contains the profile.

### Example

Import the `SASLprep` dependency, this transitively imports the `Stringprep` dependency.

```xml
<dependency>
  <groupId>com.ongres.stringprep</groupId>
  <artifactId>saslprep</artifactId>
  <version>2.5</version>
</dependency>
```

Get the `SASLprep` provider service:

```java
Profile saslPrep = Stringprep.getProvider("SASLprep");
String prepared = saslPrep.prepareStored("I\u00ADX \u2168");
prepared.equals("IX IX"); // true
```

Some characters are mapped to nothing, so the prepared string can be empty even if the input was not. Stringprep doesn't consider it an error, but most of the protocols do, so check for empty user names or passwords _after_ the preparation:

```java
saslPrep.prepareStored("\u00AD").isEmpty(); // true
```

The library doesn't limit the length of the input. Limit it before preparing strings from untrusted sources, the time needed to normalize a long sequence of combining marks grows quadratically.

You could also (only) use the stringprep dependency to create your own profiles by implementing the `Profile` interface, just override the `profile()` method with the set of options.

Anonymous on-the-fly profile usage, this one doesn't prohibit any character:

```java
Profile customProfile = () -> EnumSet.of(Option.NORMALIZE_KC, Option.MAP_TO_NOTHING);
String prepared = customProfile.prepareStored("I\u00ADX ⑳");
prepared.equals("IX 20"); // true
```

> Please note that when two protocols that use different profiles of stringprep interoperate, there may be conflict about what characters are and are not allowed in the final string.  Thus, protocol developers should strongly consider re-using existing profiles of stringprep.

### PostgreSQL compatibility

PostgreSQL prepares the SCRAM passwords with its own implementation of `SASLprep`. The method `prepareStored` of the `SASLprep` profile gives the same result as the implementation that follows the RFC, with the checks done after the normalization ([16951c4ef8](https://github.com/postgres/postgres/commit/16951c4ef8), newer than PostgreSQL 19), but the client has to do two things:

* If the password is rejected with an `IllegalArgumentException`, PostgreSQL uses the password as is, without preparation.
* If the prepared password is empty, PostgreSQL also rejects it and uses the password as is.

PostgreSQL 19 and older do the checks before the normalization, so the result is different for a few uncommon characters: `U+0340`, `U+0341`, the Hebrew symbols `U+2135` to `U+2138`, the Hebrew and some Arabic presentation forms, and the symbols that are normalized to letters inside of a right-to-left password. PostgreSQL 13 and older also limit the password to 1024 bytes.

### Java Modules (JPMS)

The Stringprep and profiles implementation are explicit Java modules with the names:

* `com.ongres.stringprep`
* `com.ongres.saslprep`
* `com.ongres.nameprep`

If you depend on a specific profile (`saslprep` or `nameprep`) there is an implied readability on `stringprep`, so you will only need to declare in your `module-info.java` the profile module and get the service from the provider.

Example `module-info.java`:

```java
module test.app {
  requires com.ongres.saslprep;
}
```

## Goals

This project aims to provide a implementation of these algorithms.
It is written in Java and provided in a modular, re-usable way, independent of other software or programs.

Current functionality includes:

* Parsers with the different steps for preparing string. The data is obtained from files with the rules of the RFC.
* Provide a `Profile` interface working as the base for implementing different profiles of Stringprep.
* Include the preparation of two types of strings "stored strings" and "queries".
* `SASLprep` profile with the specific options of Stringprep.
* `Nameprep` profile with the specific options of Stringprep.
* Tests with the RFC example and several tests of each steps.
* Multi-release Modular JARs, compatible with Java 8+.
* Zero-depdency, each profile depends only on the Stringprep module.
* New Stringprep profiles could be implemented easily and even "on-the-fly".
