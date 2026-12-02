package com.example.actiontrack.parser;

import com.example.actiontrack.parser.NoteHeaderParser.NoteHeader;
import com.example.actiontrack.resolver.MeetingDateParser;
import com.example.actiontrack.resolver.MeetingDateParser.MeetingDate;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Assembles a {@link ParsedNote} from decoded text; rule 4 ({@code NO_DATE}) of spec §4.1. */
public class NoteParser {

  private final MarkdownMasker masker = new MarkdownMasker();
  private final NoteHeaderParser headerParser = new NoteHeaderParser();
  private final ActionItemScanner scanner = new ActionItemScanner();
  private final OwnerPhraseParser ownerParser = new OwnerPhraseParser();
  private final DuePhraseExtractor dueExtractor = new DuePhraseExtractor();
  private final MeetingDateParser dateParser = new MeetingDateParser();

  public NoteReadResult parse(Path file, NoteReadResult.Text text) {
    String fileName = file.getFileName().toString();
    MaskedNote masked = masker.mask(text.lines());
    NoteHeader header = headerParser.parse(masked, fileName);
    Optional<MeetingDate> date =
        dateParser.resolve(header.dateValue(), header.dateSource(), fileName);
    if (date.isEmpty()) {
      return NoteReadResult.Malformed.of(SkipReason.NO_DATE);
    }

    List<ParsedNote.Item> items = new ArrayList<>();
    for (RawActionItem raw : scanner.scanAll(masked)) {
      items.add(split(raw));
    }

    MeetingDate d = date.get();
    return new NoteReadResult.Parsed(
        new ParsedNote(
            file,
            fileName,
            text.sha256(),
            header.title(),
            d.date(),
            d.source(),
            d.fallback(),
            d.fallback() ? header.dateValue() : Optional.empty(),
            header.dateLineNo(),
            header.attendees(),
            items));
  }

  ParsedNote.Item split(RawActionItem raw) {
    if (raw.kind() == ItemKind.TABLE_ROW) {
      Optional<OwnerPhrase> owner = ownerParser.parseCell(raw.ownerCell().orElse(""));
      String task =
          DuePhraseExtractor.clean(
              raw.body()
                  + owner.flatMap(OwnerPhrase::helper).map(h -> " (with " + h + ")").orElse(""));
      Optional<String> due = raw.dueCell().map(String::strip).filter(s -> !s.isEmpty());
      return new ParsedNote.Item(
          raw.lineNo(), raw.kind(), raw.rawLine(), false, owner, task, due, true);
    }
    OwnerPhraseParser.Split split = ownerParser.parse(raw.body());
    DuePhraseExtractor.Extraction ex =
        dueExtractor.extract(split.rest(), split.owner().flatMap(OwnerPhrase::helper));
    return new ParsedNote.Item(
        raw.lineNo(),
        raw.kind(),
        raw.rawLine(),
        raw.checked(),
        split.owner(),
        ex.task(),
        ex.due(),
        false);
  }
}
