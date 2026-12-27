package com.jaiden.steorra.api.command.defaults;

import com.jaiden.steorra.api.command.CommandContext;
import com.jaiden.steorra.api.command.CommandNode;
import com.jaiden.steorra.api.command.CommandSender;
import com.jaiden.steorra.api.scheduler.AsyncTask;
import com.jaiden.steorra.core.PasteUploader;
import com.jaiden.steorra.core.Server;
import com.jaiden.steorra.core.TimingsProfiler;

public class TimingsCommand extends CommandNode {
    public TimingsCommand() {
        super("timings", "Profile tick times, CPU, memory and garbage collection", "steorra.command.timings", "profiler");
    }

    @Override
    public String getUsage() {
        return "/timings <on|off|report|full|paste|reset|help>";
    }

    @Override
    public void execute(CommandContext context) {
        CommandSender sender = context.getSender();
        String[] args = context.getArgs();

        String action = args.length == 0 ? "help" : args[0].toLowerCase(java.util.Locale.ROOT);
        switch (action) {
            case "help", "status" -> {
                sender.sendMessage("§bSteorra timings  §7|  " + (TimingsProfiler.isEnabled() ? "§aRecording" : "§ePaused")
                        + " §7(" + TimingsProfiler.getTickSamples() + " ticks)");
                sender.sendMessage("§f/timings report §7  Check how the server is running now.");
                sender.sendMessage("§f/timings on §7  Start fresh. Previous results are cleared.");
                sender.sendMessage("§7Play for a minute, then use §f/timings off §7to keep the results.");
                sender.sendMessage("§f/timings paste §7  Upload to mclo.gs for a shareable chart.");
                sender.sendMessage("§f/timings full §7  Show all details locally. §f/timings reset §7clears them.");
            }
            case "on", "start" -> {
                TimingsProfiler.startSampling();
                sender.sendMessage("§aRecording from scratch. Play for a minute, then run §f/timings off§a.");
            }
            case "off", "stop", "pause" -> {
                TimingsProfiler.setEnabled(false);
                sender.sendMessage("§cPaused the timings profiler. Data is kept - run §f/timings report§c to view it.");
            }
            case "reset", "clear" -> {
                TimingsProfiler.reset();
                sender.sendMessage("§eCleared all collected timings data.");
            }
            case "report", "view" -> sender.sendMessage(TimingsProfiler.buildOverview());
            case "full", "details" -> sender.sendMessage(TimingsProfiler.buildReport());
            case "paste", "upload" -> uploadReport(sender);
            default -> sender.sendMessage("§cUnknown subcommand. Usage: " + getUsage());
        }
    }

    private void uploadReport(CommandSender sender) {
        if (TimingsProfiler.getTickSamples() == 0) {
            sender.sendMessage("§eNo ticks recorded. Run §f/timings on §eand play for a minute first.");
            return;
        }
        sender.sendMessage("§7Uploading timings report to mclo.gs...");
        String viewer = Server.getInstance().getTimingsViewerUrl();
        String report = TimingsProfiler.buildPlainReport();

        Server.getInstance().getScheduler().runAsyncTask(new AsyncTask() {
            @Override
            public void run() {
                try {
                    String url = PasteUploader.viewerLink(viewer, PasteUploader.upload(report));
                    sender.sendMessage("§aView timings: §f" + url);
                } catch (Exception e) {
                    sender.sendMessage("§cFailed to upload timings report: " + e.getMessage());
                }
            }
        });
    }
}
