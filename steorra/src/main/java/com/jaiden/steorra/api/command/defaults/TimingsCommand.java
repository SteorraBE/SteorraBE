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
        return "/timings <on|off|reset|report|paste>";
    }

    @Override
    public void execute(CommandContext context) {
        CommandSender sender = context.getSender();
        String[] args = context.getArgs();

        if (args.length == 0) {
            sender.sendMessage("§eTimings profiler is currently " +
                    (TimingsProfiler.isEnabled() ? "§arunning" : "§cpaused") +
                    " §e(" + TimingsProfiler.getTickSamples() + " tick samples collected).");
            sender.sendMessage("§7Usage: " + getUsage());
            return;
        }

        switch (args[0].toLowerCase()) {
            case "on", "start" -> {
                TimingsProfiler.startSampling();
                sender.sendMessage("§aStarted a new timings sampling window.");
            }
            case "off", "stop", "pause" -> {
                TimingsProfiler.setEnabled(false);
                sender.sendMessage("§cPaused the timings profiler. Data is kept - run §f/timings report§c to view it.");
            }
            case "reset", "clear" -> {
                TimingsProfiler.reset();
                sender.sendMessage("§eCleared all collected timings data.");
            }
            case "report", "view" -> sender.sendMessage(TimingsProfiler.buildReport());
            case "paste", "upload" -> uploadReport(sender);
            default -> sender.sendMessage("§cUnknown subcommand. Usage: " + getUsage());
        }
    }

    private void uploadReport(CommandSender sender) {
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
