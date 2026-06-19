import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

public class Main {
    static class Job {
        int id;
        Process process;
        String command;

        Job(int id, Process process, String command) {
            this.id = id;
            this.process = process;
            this.command = command;
        }
    }

    public static void main(String[] args) throws Exception {
        List<Job> jobs = new ArrayList<>();

        enableRawMode();
        Runtime.getRuntime().addShutdownHook(new Thread(Main::disableRawMode));

        File currentDirectory = new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            reapFinishedJobs(jobs);

            System.out.print("$ ");
            System.out.flush();

            String command = readLine();
            if (command == null) break;

            List<String> partsList = parseCommand(command);
            if (partsList.isEmpty()) continue;

            File stdoutFile = null;
            File stderrFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;

            for (int i = 0; i < partsList.size(); i++) {
                String token = partsList.get(i);

                if (token.equals(">") || token.equals("1>")) {
                    stdoutFile = resolvePath(currentDirectory, partsList.get(i + 1));
                    appendStdout = false;
                    partsList = new ArrayList<>(partsList.subList(0, i));
                    break;
                }

                if (token.equals(">>") || token.equals("1>>")) {
                    stdoutFile = resolvePath(currentDirectory, partsList.get(i + 1));
                    appendStdout = true;
                    partsList = new ArrayList<>(partsList.subList(0, i));
                    break;
                }

                if (token.equals("2>")) {
                    stderrFile = resolvePath(currentDirectory, partsList.get(i + 1));
                    appendStderr = false;
                    partsList = new ArrayList<>(partsList.subList(0, i));
                    break;
                }

                if (token.equals("2>>")) {
                    stderrFile = resolvePath(currentDirectory, partsList.get(i + 1));
                    appendStderr = true;
                    partsList = new ArrayList<>(partsList.subList(0, i));
                    break;
                }
            }

            if (partsList.isEmpty()) continue;

            boolean runInBackground = false;
            String originalCommand = command;

            if (partsList.size() > 0 && partsList.get(partsList.size() - 1).equals("&")) {
                runInBackground = true;
                partsList.remove(partsList.size() - 1);
            }

            String cmd = partsList.get(0);

            PrintStream out = System.out;
            if (stdoutFile != null) {
                out = new PrintStream(new FileOutputStream(stdoutFile, appendStdout));
            }

            if (stderrFile != null) {
                new FileOutputStream(stderrFile, appendStderr).close();
            }

            if (partsList.contains("|")) {
                List<List<String>> commands = new ArrayList<>();
                List<String> currentCmd = new ArrayList<>();

                for (String token : partsList) {
                    if (token.equals("|")) {
                        commands.add(currentCmd);
                        currentCmd = new ArrayList<>();
                    } else {
                        currentCmd.add(token);
                    }
                }
                commands.add(currentCmd);

                Process[] processes = new Process[commands.size()];
                String[] builtinOutputs = new String[commands.size()];

                boolean wasRaw = isRawMode;
                if (wasRaw) disableRawMode();

                try {
                    for (int i = 0; i < commands.size(); i++) {
                        List<String> cmdArgs = commands.get(i);
                        boolean isBuiltin = isBuiltin(cmdArgs.get(0));

                        if (isBuiltin) {
                            builtinOutputs[i] = runBuiltinForPipeline(cmdArgs, currentDirectory);
                        } else {
                            ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                            pb.directory(currentDirectory);
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                            if (i == 0) {
                                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                            } else {
                                pb.redirectInput(ProcessBuilder.Redirect.PIPE);
                            }

                            if (i == commands.size() - 1) {
                                if (stdoutFile != null) {
                                    pb.redirectOutput(appendStdout ? ProcessBuilder.Redirect.appendTo(stdoutFile) : ProcessBuilder.Redirect.to(stdoutFile));
                                } else {
                                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                                }
                                if (stderrFile != null) {
                                    pb.redirectError(appendStderr ? ProcessBuilder.Redirect.appendTo(stderrFile) : ProcessBuilder.Redirect.to(stderrFile));
                                } else {
                                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                                }
                            } else {
                                boolean nextIsBuiltin = isBuiltin(commands.get(i + 1).get(0));
                                if (nextIsBuiltin) {
                                    pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
                                } else {
                                    pb.redirectOutput(ProcessBuilder.Redirect.PIPE);
                                }
                            }

                            Process currentProcess = pb.start();
                            processes[i] = currentProcess;

                            if (i > 0) {
                                if (isBuiltin(commands.get(i - 1).get(0))) {
                                    final String prevOutput = builtinOutputs[i - 1];
                                    new Thread(() -> {
                                        try (java.io.OutputStream os = currentProcess.getOutputStream()) {
                                            os.write(prevOutput.getBytes());
                                            os.flush();
                                        } catch (Exception e) {
                                            // ignore
                                        }
                                    }).start();
                                } else {
                                    final Process prevProcess = processes[i - 1];
                                    new Thread(() -> {
                                        try (java.io.InputStream in = prevProcess.getInputStream();
                                             java.io.OutputStream outStream = currentProcess.getOutputStream()) {
                                            byte[] buffer = new byte[4096];
                                            int read;
                                            while ((read = in.read(buffer)) != -1) {
                                                outStream.write(buffer, 0, read);
                                                outStream.flush();
                                            }
                                        } catch (Exception e) {
                                            // ignore
                                        }
                                    }).start();
                                }
                            }
                        }
                    }

                    int lastProcessIndex = -1;
                    for (int i = processes.length - 1; i >= 0; i--) {
                        if (processes[i] != null) {
                            lastProcessIndex = i;
                            break;
                        }
                    }

                    if (lastProcessIndex != -1) {
                        processes[lastProcessIndex].waitFor();
                    }

                    for (int i = 0; i < processes.length; i++) {
                        if (processes[i] != null && processes[i].isAlive()) {
                            processes[i].destroy();
                        }
                    }

                    for (int i = 0; i < processes.length; i++) {
                        if (processes[i] != null) {
                            processes[i].waitFor();
                        }
                    }

                    if (isBuiltin(commands.get(commands.size() - 1).get(0))) {
                        String finalOutput = builtinOutputs[commands.size() - 1];
                        out.print(finalOutput);
                        out.flush();
                    }

                } catch (Exception e) {
                    // ignore
                }

                if (wasRaw) enableRawMode();

                if (stdoutFile != null) {
                    out.close();
                }
                continue;
            }

            if (cmd.equals("exit")) {
                if (stdoutFile != null) out.close();
                break;
            }

            if (cmd.equals("jobs")) {
                List<Job> display = new ArrayList<>();
                List<Job> remaining = new ArrayList<>();

                for (Job job : jobs) {
                    display.add(job);

                    if (job.process.isAlive()) {
                        remaining.add(job);
                    }
                }

                for (int i = 0; i < display.size(); i++) {
                    Job job = display.get(i);

                    String marker = " ";
                    if (i == display.size() - 1) {
                        marker = "+";
                    } else if (i == display.size() - 2) {
                        marker = "-";
                    }

                    String status = job.process.isAlive() ? "Running" : "Done";
                    String commandToPrint = job.command;
                    if (!job.process.isAlive() && commandToPrint.endsWith("&")) {
                        commandToPrint = commandToPrint.substring(0, commandToPrint.length() - 1).trim();
                    }

                    out.printf("[%d]%s  %-22s %s%n",
                            job.id,
                            marker,
                            status,
                            commandToPrint);
                }

                jobs.clear();
                jobs.addAll(remaining);

                if (stdoutFile != null) out.close();
                continue;
            }

            if (cmd.equals("echo")) {
                for (int i = 1; i < partsList.size(); i++) {
                    if (i > 1) out.print(" ");
                    out.print(partsList.get(i));
                }
                out.println();
                if (stdoutFile != null) out.close();
                continue;
            }

            if (cmd.equals("pwd")) {
                out.println(currentDirectory.getAbsolutePath());
                if (stdoutFile != null) out.close();
                continue;
            }

            if (cmd.equals("cd")) {
                String path = partsList.size() > 1 ? partsList.get(1) : System.getenv("HOME");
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

                if (stdoutFile != null) out.close();
                continue;
            }

            if (cmd.equals("type")) {
                String target = partsList.get(1);

                if (target.equals("echo") || target.equals("exit") || target.equals("type")
                        || target.equals("pwd") || target.equals("cd") || target.equals("jobs")) {
                    out.println(target + " is a shell builtin");
                } else {
                    String executablePath = findExecutable(target);
                    out.println(executablePath != null ? target + " is " + executablePath : target + ": not found");
                }

                if (stdoutFile != null) out.close();
                continue;
            }

            String executablePath = findExecutable(cmd);

            if (executablePath == null) {
                System.out.println(cmd + ": command not found");
                if (stdoutFile != null) out.close();
                continue;
            }



            ProcessBuilder processBuilder = new ProcessBuilder(partsList);
            processBuilder.directory(currentDirectory);
            processBuilder.redirectInput(ProcessBuilder.Redirect.INHERIT);

            if (stdoutFile != null) {
                processBuilder.redirectOutput(appendStdout ? ProcessBuilder.Redirect.appendTo(stdoutFile) : ProcessBuilder.Redirect.to(stdoutFile));
            } else {
                processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }

            if (stderrFile != null) {
                processBuilder.redirectError(appendStderr ? ProcessBuilder.Redirect.appendTo(stderrFile) : ProcessBuilder.Redirect.to(stderrFile));
            } else {
                processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            boolean wasRaw = isRawMode;
            if (wasRaw) disableRawMode();

            Process process = processBuilder.start();

            if (runInBackground) {
                int id;
                if (jobs.isEmpty()) {
                    id = 1;
                } else {
                    int max = 0;
                    for (Job j : jobs) {
                        max = Math.max(max, j.id);
                    }
                    id = max + 1;
                }

                Job job = new Job(id, process, originalCommand);
                jobs.add(job);
                System.out.println("[" + job.id + "] " + process.pid());
            } else {
                process.waitFor();
            }

            if (wasRaw) enableRawMode();
            if (stdoutFile != null) out.close();
        }
    }

    private static File resolvePath(File currentDirectory, String path) throws Exception {
        if (path.startsWith("/")) return new File(path).getCanonicalFile();
        return new File(currentDirectory, path).getCanonicalFile();
    }

    private static List<String> parseCommand(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (!inSingleQuote && !inDoubleQuote && ch == '\\') {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
            } else if (inDoubleQuote && ch == '\\') {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append('\\');
                }
            } else if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
            } else if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
            } else if ((ch == ' ' || ch == '\t') && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }

        if (current.length() > 0) parts.add(current.toString());
        return parts;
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

    private static void reapFinishedJobs(List<Job> jobs) {
        List<Job> remaining = new ArrayList<>();

        for (Job job : jobs) {
            if (job.process.isAlive()) {
                remaining.add(job);
            } else {
                String commandToPrint = job.command;
                if (commandToPrint.endsWith("&")) {
                    commandToPrint = commandToPrint.substring(0, commandToPrint.length() - 1).trim();
                }
                System.out.printf("[%d]+  Done                    %s%n", job.id, commandToPrint);
            }
        }

        jobs.clear();
        jobs.addAll(remaining);
    }

    private static boolean isBuiltin(String cmd) {
        return cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type")
                || cmd.equals("pwd") || cmd.equals("cd") || cmd.equals("jobs");
    }

    private static String runBuiltinForPipeline(List<String> command, File currentDirectory) throws Exception {
        if (command.isEmpty()) return "";

        String cmd = command.get(0);

        if (cmd.equals("echo")) {
            StringBuilder result = new StringBuilder();
            for (int i = 1; i < command.size(); i++) {
                if (i > 1) result.append(" ");
                result.append(command.get(i));
            }
            result.append("\n");
            return result.toString();
        }

        if (cmd.equals("pwd")) {
            return currentDirectory.getAbsolutePath() + "\n";
        }

        if (cmd.equals("type")) {
            String target = command.get(1);
            if (target.equals("echo") || target.equals("exit") || target.equals("type")
                    || target.equals("pwd") || target.equals("cd") || target.equals("jobs")) {
                return target + " is a shell builtin\n";
            }

            String executablePath = findExecutable(target);
            return executablePath != null
                    ? target + " is " + executablePath + "\n"
                    : target + ": not found\n";
        }

        return "";
    }

    private static boolean isRawMode = false;

    private static void enableRawMode() {
        try {
            ProcessBuilder pb = new ProcessBuilder("stty", "-icanon", "-echo");
            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            int exitCode = pb.start().waitFor();
            isRawMode = (exitCode == 0);
        } catch (Exception e) {
            isRawMode = false;
        }
    }

    private static void disableRawMode() {
        try {
            ProcessBuilder pb = new ProcessBuilder("stty", "sane");
            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            pb.start().waitFor();
        } catch (Exception e) {
            // Ignore
        }
        isRawMode = false;
    }

    private static String readLine() throws Exception {
        StringBuilder buffer = new StringBuilder();
        boolean hasChars = false;

        while (true) {
            int c = System.in.read();

            if (c == -1) {
                if (!hasChars) return null;
                break;
            }

            hasChars = true;

            if (c == '\n' || c == '\r') {
                if (isRawMode) {
                    System.out.print("\r\n");
                    System.out.flush();
                }
                break;
            } else if (c == '\t') {
                if (isRawMode) {
                    String prefix = buffer.toString();
                    List<String> candidates = List.of("echo", "exit");
                    List<String> matches = new ArrayList<>();

                    for (String builtin : candidates) {
                        if (builtin.startsWith(prefix)) {
                            matches.add(builtin);
                        }
                    }

                    if (matches.size() == 1) {
                        String match = matches.get(0);
                        String suffix = match.substring(prefix.length()) + " ";
                        buffer.append(suffix);
                        System.out.print(suffix);
                        System.out.flush();
                    } else if (matches.isEmpty()) {
                        System.out.print("\u0007");
                        System.out.flush();
                    }
                }
            } else if (c == 127 || c == 8) {
                if (buffer.length() > 0) {
                    buffer.deleteCharAt(buffer.length() - 1);
                    if (isRawMode) {
                        System.out.print("\b \b");
                        System.out.flush();
                    }
                }
            } else {
                buffer.append((char) c);
                if (isRawMode) {
                    System.out.print((char) c);
                    System.out.flush();
                }
            }
        }

        return buffer.toString();
    }
}