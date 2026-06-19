import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String command = scanner.nextLine();

            if (command.equals("exit 0")) {
                break; // Exit the shell
            }

            System.out.println(command + ": command not found");
        }

        scanner.close();
    }
}