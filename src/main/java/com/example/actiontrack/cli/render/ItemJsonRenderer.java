package com.example.actiontrack.cli.render;

import com.example.actiontrack.service.ItemView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** {@code list --json}: same items and order as the table, keys in spec §10.2 order. */
public final class ItemJsonRenderer {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private ItemJsonRenderer() {}

  public static String render(List<ItemView> items) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (ItemView v : items) {
      Map<String, Object> owner = new LinkedHashMap<>();
      owner.put("state", v.ownerState().toLowerCase(Locale.ROOT));
      owner.put("name", v.ownerName().orElse(null));
      owner.put("raw", v.ownerRaw().orElse(null));
      owner.put("candidates", v.candidates());

      List<Map<String, Object>> mentions = new ArrayList<>();
      for (ItemView.Mention m : v.mentions()) {
        Map<String, Object> mm = new LinkedHashMap<>();
        mm.put("file", m.file());
        mm.put("meetingDate", m.meetingDate().toString());
        mm.put("line", m.line());
        mm.put("checked", m.checked());
        mentions.add(mm);
      }

      Map<String, Object> o = new LinkedHashMap<>();
      o.put("id", v.id());
      o.put("status", v.status());
      o.put("owner", owner);
      o.put("due", v.due().map(LocalDate::toString).orElse(null));
      o.put("dueRaw", v.dueRaw().orElse(null));
      o.put("task", v.task());
      o.put("source", v.source());
      o.put("closedManually", v.closedManually());
      o.put("lastFollowup", v.lastFollowup().map(LocalDate::toString).orElse(null));
      o.put("mentions", mentions);
      out.add(o);
    }
    DefaultIndenter indenter = new DefaultIndenter("  ", "\n");
    DefaultPrettyPrinter printer =
        new DefaultPrettyPrinter()
            .withSeparators(
                Separators.createDefaultInstance()
                    .withObjectFieldValueSpacing(Separators.Spacing.AFTER)
                    .withArrayEmptySeparator("")
                    .withObjectEmptySeparator(""));
    printer.indentObjectsWith(indenter);
    printer.indentArraysWith(indenter);
    try {
      return MAPPER.writer(printer).writeValueAsString(out) + "\n";
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
