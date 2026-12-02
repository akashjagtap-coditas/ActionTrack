package com.example.actiontrack.parser;

import com.example.actiontrack.parser.FrontMatterParser.FrontMatter;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Title, raw date value and attendees of a note (FR-1.3, FR-1.4, spec §4.3). Front matter wins over
 * live {@code Date:}/{@code Attendees:} lines [A-7]; the title falls back to the file stem. The
 * date value is returned raw; {@code MeetingDateParser} parses it.
 */
public class NoteHeaderParser {

  private static final Pattern TITLE =
      Pattern.compile("^#\\s+(?:(?i:Meeting:)\\s*)?(?<title>.+?)\\s*#*\\s*$");
  private static final Pattern DATE_LINE = Pattern.compile("^\\s*(?i:Date):\\s*(?<value>.+?)\\s*$");
  private static final Pattern ATTENDEES_LINE =
      Pattern.compile("^\\s*(?i:Attendees):\\s*(?<value>.+?)\\s*$");
  private static final Pattern TRAILING_PARENTHETICAL = Pattern.compile("\\s*\\([^)]*\\)\\s*$");

  private final FrontMatterParser frontMatterParser;

  public NoteHeaderParser() {
    this(new FrontMatterParser());
  }

  public NoteHeaderParser(FrontMatterParser frontMatterParser) {
    this.frontMatterParser = frontMatterParser;
  }

  /**
   * @param dateValue raw date text, if any
   * @param dateSource {@code FRONT_MATTER} or {@code DATE_LINE} when a date value exists
   * @param dateLineNo line of the {@code Date:} line (or 1 for front matter), if any
   */
  public record NoteHeader(
      String title,
      Optional<String> dateValue,
      Optional<DateSource> dateSource,
      Optional<Integer> dateLineNo,
      List<String> attendees) {

    public NoteHeader {
      attendees = List.copyOf(attendees);
    }
  }

  public NoteHeader parse(MaskedNote note, String fileName) {
    FrontMatter fm = note.frontMatter().map(frontMatterParser::parse).orElse(FrontMatter.EMPTY);

    String lineTitle = null;
    String lineDate = null;
    Integer lineDateNo = null;
    String lineAttendees = null;
    for (int n = 1; n <= note.size(); n++) {
      String live = note.live(n);
      if (live.isEmpty()) {
        continue;
      }
      Matcher m;
      if (lineTitle == null && (m = TITLE.matcher(live)).matches()) {
        lineTitle = m.group("title");
      } else if (lineDate == null && (m = DATE_LINE.matcher(live)).matches()) {
        lineDate = m.group("value");
        lineDateNo = n;
      } else if (lineAttendees == null && (m = ATTENDEES_LINE.matcher(live)).matches()) {
        lineAttendees = m.group("value");
      }
    }

    String title = fm.title().orElse(lineTitle != null ? lineTitle : stem(fileName));

    Optional<String> dateValue;
    Optional<DateSource> dateSource;
    Optional<Integer> dateLineNo;
    if (fm.date().isPresent()) {
      dateValue = fm.date();
      dateSource = Optional.of(DateSource.FRONT_MATTER);
      dateLineNo = Optional.of(1);
    } else if (lineDate != null) {
      dateValue = Optional.of(lineDate);
      dateSource = Optional.of(DateSource.DATE_LINE);
      dateLineNo = Optional.of(lineDateNo);
    } else {
      dateValue = Optional.empty();
      dateSource = Optional.empty();
      dateLineNo = Optional.empty();
    }

    List<String> attendees;
    if (fm.attendees().isPresent() && !fm.attendees().get().isEmpty()) {
      attendees = cleanAttendees(fm.attendees().get());
    } else if (lineAttendees != null) {
      attendees = cleanAttendees(Arrays.asList(lineAttendees.split("[,;]")));
    } else {
      attendees = List.of();
    }

    return new NoteHeader(title.strip(), dateValue, dateSource, dateLineNo, attendees);
  }

  /**
   * Trim, drop empties, drop a trailing parenthetical such as {@code (remote)}, collapse spaces.
   */
  public static List<String> cleanAttendees(List<String> raw) {
    return raw.stream()
        .map(s -> TRAILING_PARENTHETICAL.matcher(s.strip()).replaceAll(""))
        .map(s -> s.strip().replaceAll("\\s+", " "))
        .filter(s -> !s.isEmpty())
        .distinct()
        .toList();
  }

  static String stem(String fileName) {
    int dot = fileName.lastIndexOf('.');
    return dot > 0 ? fileName.substring(0, dot) : fileName;
  }
}
