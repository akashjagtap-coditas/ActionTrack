package com.example.actiontrack.cli;

import com.example.actiontrack.cli.render.ItemJsonRenderer;
import com.example.actiontrack.cli.render.ItemTableRenderer;
import com.example.actiontrack.service.ItemQueryService;
import com.example.actiontrack.service.ItemView;
import com.example.actiontrack.service.ListQuery;
import com.example.actiontrack.service.UsageException;
import com.example.actiontrack.service.UserDates;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code list}: delegates to {@link ItemQueryService}; prints a table or JSON (FR-2). */
@Command(
    name = "list",
    mixinStandardHelpOptions = true,
    description = "List action items (default: open, including overdue).")
public class ListCommand extends SubcommandBase implements Callable<Integer> {

  @Option(names = "--status", paramLabel = "open|done|overdue", description = "Filter by status.")
  String status;

  @Option(names = "--all", description = "Show open and done items.")
  boolean all;

  @Option(
      names = "--owner",
      paramLabel = "<name>",
      description = "Full name or alias, 'none' or 'ambiguous'.")
  String owner;

  @Option(names = "--due-before", paramLabel = "YYYY-MM-DD", description = "Due strictly before.")
  String dueBefore;

  @Option(names = "--today", paramLabel = "YYYY-MM-DD", description = "Use this date as today.")
  String today;

  @Option(names = "--json", description = "Print JSON instead of a table.")
  boolean json;

  private final ItemQueryService service;

  public ListCommand(ItemQueryService service) {
    this.service = service;
  }

  @Override
  public Integer call() {
    GlobalOptions.Effective g = global();
    if (status != null && all) {
      throw new UsageException("--status and --all cannot be used together.");
    }
    List<ItemView> items =
        service.list(
            new ListQuery(
                Optional.ofNullable(status),
                all,
                Optional.ofNullable(owner),
                UserDates.parseOptional(dueBefore),
                UserDates.parseOptional(today),
                g.db(),
                g.people()));
    if (json) {
      out().print(ItemJsonRenderer.render(items));
    } else if (items.isEmpty()) {
      out().println("No items match.");
    } else {
      out().print(ItemTableRenderer.render(items));
    }
    out().flush();
    return ExitCodes.OK;
  }
}
