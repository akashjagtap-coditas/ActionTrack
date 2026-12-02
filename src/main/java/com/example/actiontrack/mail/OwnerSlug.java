package com.example.actiontrack.mail;

import java.text.Normalizer;
import java.util.Locale;

/** {@code Rahul Verma} → {@code rahul-verma} (spec §9.3). */
public final class OwnerSlug {

  private OwnerSlug() {}

  public static String of(String fullName) {
    String s = Normalizer.normalize(fullName, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
    s = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
    return s.replaceAll("^-+|-+$", "");
  }
}
