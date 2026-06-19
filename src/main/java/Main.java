import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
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

            // type builtin
            if (command.startsWith("type ")) {
                String cmd = command.substring(5);

                if (cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type")) {
                    System.out.println(cmd + " is a shell builtin");
                } else {
                    System.out.println(cmd + ": not found");
                }
                continue;
            }

            // Invalid command
            System.out.println(command + ": command not found");
        }

        scanner.close();
    }
}