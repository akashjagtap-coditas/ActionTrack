package com.example.actiontrack.parser;

/** Where a note's meeting date came from ({@code meeting_note.date_source}). */
public enum DateSource {
  FRONT_MATTER,
  DATE_LINE,
  FILENAME
}
