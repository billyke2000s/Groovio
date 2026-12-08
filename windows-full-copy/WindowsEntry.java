package com.groovio.windowsfull;

import java.nio.file.*;
import java.io.*;
import java.lang.reflect.*;

/**
 * Native JVM entry point only. Do not replace any of the original application's UI or logic.
 * This deliberately leaves Android framework incompatibilities visible for subsequent adaptation.
 */
public final class WindowsEntry {
    public static void main(String[] args) throws Exception {
        Path log = Path.of(System.getenv().getOrDefault("LOCALAPPDATA", System.getProperty("user.home")),
                "Groovio", "full-copy-startup.log");
        Files.createDirectories(log.getParent());
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(log))) {
            out.println("Launching the original Android application classes on the Windows JVM.");
            out.flush();
            try {
                Class<?> application = Class.forName("com.groovio.app.GroovioApplication");
                application.getDeclaredConstructor().newInstance();
                Class<?> activity = Class.forName("com.groovio.app.MainActivity");
                activity.getDeclaredConstructor().newInstance();
                // An Android Activity requires a platform lifecycle and Context. No replacement
                // screen or fabricated lifecycle is provided by this unadapted copy.
                throw new UnsupportedOperationException("Original Android Activity constructed; Windows lifecycle adapter is not implemented.");
            } catch (Throwable failure) {
                failure.printStackTrace(out);
                out.flush();
                System.exit(1);
            }
        }
    }
}
