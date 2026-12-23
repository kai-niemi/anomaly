package se.cloudneutral.anomaly;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Set;
import java.util.function.Consumer;

import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.data.jdbc.autoconfigure.DataJdbcRepositoriesAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.util.StringUtils;

import se.cloudneutral.anomaly.util.AnsiConsole;

@SpringBootApplication(exclude = {
        DataSourceAutoConfiguration.class,
        DataJdbcRepositoriesAutoConfiguration.class
})
@ConfigurationPropertiesScan(basePackageClasses = Application.class)
public class Application {
    private static void printHelpAndExit(Consumer<AnsiConsole> message) {
        message.accept(new AnsiConsole()
                .yellow("Usage: java -jar anomaly.jar [options] <profile> [args...]").nl()
                .cyan("Unrecognized options and arguments following <profile> "
                      + "are passed as arguments to the spring boot container.").nl()
                .green("Options include:")
                .green("--help                    this help")
                .green("--profiles [profile,..]   override spring profiles to activate")
                .green("--url <url>               override datasource URL, e.g 'jdbc:postgresql://localhost:5432/anomaly?sslmode=disable'")
                .green("--user <user>             override datasource user name")
                .green("--password <password>     override datasource password")
                .nl());
        System.exit(0);
    }

    public static void main(String[] args) {
        LinkedList<String> argsList = new LinkedList<>(Arrays.asList(args));
        LinkedList<String> passThroughArgs = new LinkedList<>();

        Set<String> profiles = new HashSet<>();

        while (!argsList.isEmpty()) {
            String arg = argsList.pop();
            if (arg.equals("--help")) {
                printHelpAndExit(console -> {
                });
            } else if (arg.equals("--verbose")) {
                profiles.add("verbose");
            } else if (arg.equals("--psql")) {
                profiles.add("psql");
            } else if (arg.equals("--mysql")) {
                profiles.add("mysql");
            } else if (arg.equals("--oracle")) {
                profiles.add("oracle");
            } else if (arg.equals("--profiles")) {
                if (argsList.isEmpty()) {
                    printHelpAndExit(console -> console.red("Expected list of profile names"));
                }
                profiles.addAll(StringUtils.commaDelimitedListToSet(argsList.pop()));
            } else if (arg.equals("--url")) {
                if (argsList.isEmpty()) {
                    printHelpAndExit(console -> console.red("Expected JDBC URL"));
                }
                System.setProperty("spring.datasource.url", argsList.pop());
            } else if (arg.equals("--user")) {
                if (argsList.isEmpty()) {
                    printHelpAndExit(console -> console.red("Expected username"));
                }
                System.setProperty("spring.datasource.username", argsList.pop());
            } else if (arg.equals("--password")) {
                if (argsList.isEmpty()) {
                    printHelpAndExit(console -> console.red("Expected password"));
                }
                System.setProperty("spring.datasource.password", argsList.pop());
            } else {
                if (arg.startsWith("--") || arg.startsWith("@")) {
                    passThroughArgs.add(arg);
                } else {
                    if (arg.contains(",")) {
                        printHelpAndExit(console -> console.red("Commas are not allowed"));
                    }
                    profiles.add(arg);
                }
            }
        }

        if (!profiles.isEmpty()) {
            System.setProperty("spring.profiles.active", String.join(",", profiles));
        }

        new SpringApplicationBuilder(Application.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.CONSOLE)
                .logStartupInfo(true)
                .profiles(profiles.toArray(new String[0]))
                .run(passThroughArgs.toArray(new String[] {}));
    }
}
