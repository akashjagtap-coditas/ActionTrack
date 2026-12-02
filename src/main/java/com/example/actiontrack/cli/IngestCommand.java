package com.example.actiontrack.cli;

import com.example.actiontrack.cli.render.IngestSummaryRenderer;
import com.example.actiontrack.service.IngestReport;
import com.example.actiontrack.service.IngestService;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/** {@code ingest <folder>}: delegates to {@link IngestService} and prints the summary. */
@Command(
    name = "ingest",
    mixinStandardHelpOptions = true,
    description = "Read the meeting notes (*.md) in <folder> into the database.")
public class IngestCommand extends SubcommandBase implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "<folder>", description = "Folder with meeting notes.")
  Path folder;

  private final IngestService service;

  public IngestCommand(IngestService service) {
    this.service = service;
  }

  @Override
  public Integer call() {
    GlobalOptions.Effective g = global();
    IngestReport report = service.ingest(new IngestService.Request(folder, g.db(), g.people()));
    out().print(IngestSummaryRenderer.render(report));
    out().flush();
    return ExitCodes.OK;
  }
}
