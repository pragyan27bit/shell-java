import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            // Print the shell prompt
            System.out.print("$ ");

            // Read the user's input
            String command = scanner.nextLine();

            // Print error message for every command
            System.out.println(command + ": command not found");
        }
    }
}