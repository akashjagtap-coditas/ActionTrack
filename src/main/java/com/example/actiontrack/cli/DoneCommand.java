package com.example.actiontrack.cli;

import com.example.actiontrack.service.DoneResult;
import com.example.actiontrack.service.DoneService;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/** {@code done <id>}: delegates to {@link DoneService} (FR-3). */
@Command(name = "done", mixinStandardHelpOptions = true, description = "Mark an item as done.")
public class DoneCommand extends SubcommandBase implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "<id>", description = "Item id from 'actiontrack list'.")
  String id;

  private final DoneService service;

  public DoneCommand(DoneService service) {
    this.service = service;
  }

  @Override
  public Integer call() {
    GlobalOptions.Effective g = global();
    DoneResult r = service.markDone(DoneService.parseId(id), g.db());
    if (r.alreadyDone()) {
      out().println("#" + r.id() + " is already done: " + r.task());
    } else {
      out().println("Marked #" + r.id() + " done: " + r.task());
    }
    out().flush();
    return ExitCodes.OK;
  }
}
