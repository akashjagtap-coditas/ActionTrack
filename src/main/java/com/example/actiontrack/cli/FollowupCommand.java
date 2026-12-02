package com.example.actiontrack.cli;

import com.example.actiontrack.cli.render.DraftConsoleRenderer;
import com.example.actiontrack.service.FollowupResult;
import com.example.actiontrack.service.FollowupService;
import com.example.actiontrack.service.UserDates;
import com.example.actiontrack.service.Workspace;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** {@code followup <owner>}: delegates to {@link FollowupService}; drafts only (FR-4). */
@Command(
    name = "followup",
    mixinStandardHelpOptions = true,
    description = "Write a follow-up email draft for one person's open items.")
public class FollowupCommand extends SubcommandBase implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "<owner>", description = "Full name or unique alias.")
  String owner;

  @Option(names = "--today", paramLabel = "YYYY-MM-DD", description = "Use this date as today.")
  String today;

  private final FollowupService service;
  private final Workspace workspace;

  public FollowupCommand(FollowupService service, Workspace workspace) {
    this.service = service;
    this.workspace = workspace;
  }

  @Override
  public Integer call() {
    GlobalOptions.Effective g = global();
    FollowupResult r =
        service.followup(
            new FollowupService.Request(owner, UserDates.parseOptional(today), g.db(), g.people()));
    String path =
        r.draftPath().map(workspace::display).map(p -> p.replaceFirst("^\\./", "")).orElse("");
    out().print(DraftConsoleRenderer.render(r, path));
    out().flush();
    return ExitCodes.OK;
  }
}
