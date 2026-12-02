package com.example.actiontrack.parser;

/** Why a note was skipped as malformed (spec §4.1, §11.3). */
public enum SkipReason {
  UNREADABLE("could not be read: %s"),
  EMPTY("empty file"),
  NOT_TEXT("not readable text (binary or non-UTF-8 content)"),
  NO_DATE("no usable meeting date (no parsable Date line and no date in the file name)"),
  PARSE_ERROR("could not be parsed (internal error); run with --verbose for details");

  private final String message;

  SkipReason(String message) {
    this.message = message;
  }

  public String message(Object... args) {
    return args.length == 0 ? message : String.format(message, args);
  }
}
