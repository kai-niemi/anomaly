package se.cloudneutral.anomaly.util;

import java.io.PrintStream;

import org.springframework.boot.ansi.AnsiColor;
import org.springframework.boot.ansi.AnsiOutput;
import org.springframework.stereotype.Component;

/**
 * Prints colored lines to standard out, the same stream as the progress bar in {@link AsciiArt}.
 * Whether colors are emitted is decided by {@link AnsiOutput} ({@code spring.output.ansi.enabled}).
 */
@Component
public class AnsiConsole {
    private final PrintStream out = System.out;

    public AnsiConsole cyan(String text) {
        return println(AnsiColor.BRIGHT_CYAN, text);
    }

    public AnsiConsole red(String text) {
        return println(AnsiColor.BRIGHT_RED, text);
    }

    public AnsiConsole green(String text) {
        return println(AnsiColor.BRIGHT_GREEN, text);
    }

    public AnsiConsole blue(String text) {
        return println(AnsiColor.BRIGHT_BLUE, text);
    }

    public AnsiConsole yellow(String text) {
        return println(AnsiColor.BRIGHT_YELLOW, text);
    }

    public AnsiConsole magenta(String text) {
        return println(AnsiColor.BRIGHT_MAGENTA, text);
    }

    public AnsiConsole println(AnsiColor color, String text) {
        out.println(AnsiOutput.toString(color, text, AnsiColor.DEFAULT));
        out.flush();
        return this;
    }

    public AnsiConsole nl() {
        out.println();
        out.flush();
        return this;
    }
}
