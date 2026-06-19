import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        File currentDirectory = new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            System.out.print("$ ");
            String command = scanner.nextLine();

            if (command.equals("exit")) break;

            if (command.startsWith("echo")) {
                System.out.println(command.length() > 4 ? command.substring(5) : "");
                continue;
            }

            if (command.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());
                continue;
            }

            if (command.startsWith("cd ")) {
                String path = command.substring(3);
                File newDir;

                if (path.equals("~")) {
                    newDir = new File(System.getenv("HOME"));
                } else if (path.startsWith("/")) {
                    newDir = new File(path);
                } else {
                    newDir = new File(currentDirectory, path);
                }

                newDir = newDir.getCanonicalFile();

                if (newDir.exists() && newDir.isDirectory()) {
                    currentDirectory = newDir;
                } else {
                    System.out.println("cd: " + path + ": No such file or directory");
                }
                continue;
            }

            if (command.startsWith("type ")) {
                String cmd = command.substring(5);

                if (cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type") || cmd.equals("pwd") || cmd.equals("cd")) {
                    System.out.println(cmd + " is a shell builtin");
                } else {
                    String executablePath = findExecutable(cmd);
                    System.out.println(executablePath != null ? cmd + " is " + executablePath : cmd + ": not found");
                }
                continue;
            }

            String[] parts = command.split(" ");
            String executablePath = findExecutable(parts[0]);

            if (executablePath == null) {
                System.out.println(command + ": command not found");
                continue;
            }

            ProcessBuilder processBuilder = new ProcessBuilder(parts);
            processBuilder.directory(currentDirectory);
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