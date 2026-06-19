import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String command = scanner.nextLine();

            // exit builtin
            if (command.equals("exit")) {
                break;
            }

            // echo builtin
            if (command.startsWith("echo")) {
                if (command.length() > 4) {
                    System.out.println(command.substring(5));
                } else {
                    System.out.println();
                }
                continue;
            }

            // pwd builtin
            if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
                continue;
            }

            // type builtin
            if (command.startsWith("type ")) {
                String cmd = command.substring(5);

                if (cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type") || cmd.equals("pwd")) {
                    System.out.println(cmd + " is a shell builtin");
                } else {
                    String executablePath = findExecutable(cmd);

                    if (executablePath != null) {
                        System.out.println(cmd + " is " + executablePath);
                    } else {
                        System.out.println(cmd + ": not found");
                    }
                }

                continue;
            }

            // Run external programs
            String[] parts = command.split(" ");
            String programName = parts[0];

            String executablePath = findExecutable(programName);

            if (executablePath == null) {
                System.out.println(command + ": command not found");
                continue;
            }

            ProcessBuilder processBuilder = new ProcessBuilder(parts);
            processBuilder.inheritIO();

            Process process = processBuilder.start();
            process.waitFor();
        }

        scanner.close();
    }

    private static String findExecutable(String cmd) {
        String path = System.getenv("PATH");
        String[] directories = path.split(":");

        for (String dir : directories) {
            File file = new File(dir, cmd);

            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }
}