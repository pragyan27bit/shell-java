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

            // Invalid command
            System.out.println(command + ": command not found");
        }

        scanner.close();
    }
}