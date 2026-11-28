package dev.runjar;

/**
 * Entry point for the runjar native CLI.
 */
public final class Main {

    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args) {
        CliArgs cliArgs;
        try {
            cliArgs = CliArgs.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println("Run 'runjar --help' for usage.");
            return 2;
        }

        if (cliArgs.help()) {
            System.out.print(CliArgs.usage());
            return 0;
        }

        if (cliArgs.version()) {
            System.out.println("runjar " + CliArgs.VERSION);
            return 0;
        }

        try {
            ClasspathResolver resolver = new ClasspathResolver();
            String classpath = resolver.resolve(cliArgs);

            if (cliArgs.printClasspath()) {
                System.out.println(classpath);
                return 0;
            }

            JavaLauncher launcher = new JavaLauncher();
            return launcher.launch(cliArgs, classpath);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Error: interrupted");
            return 130;
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            if (cliArgs.verbose()) {
                e.printStackTrace(System.err);
            }
            return 1;
        }
    }
}
