package ua.kpi.archiver.core.adapter;

import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.visitor.EntryVerifier;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Результат команди тестування консольної утиліти ({@code rar t}, {@code unace t}), розібраний по записах.
 * Вивід локалізований, тому використовуються лише незалежні від мови ознаки: рядок з іменем, що закінчується
 * на {@code OK}, означає цілий запис, а рядок «ім'я - повідомлення» — пошкоджений.
 */
class CliTestVerifier implements EntryVerifier {

    private final int exitCode;
    private final List<String> lines;
    private final String exitDescription;
    private boolean entryProblemFound;

    CliTestVerifier(ProcessRunner.Result result, String exitDescription) {
        this.exitCode = result.exitCode();
        this.exitDescription = exitDescription;
        this.lines = result.output().replace("\b", "").lines().map(String::stripTrailing).toList();
    }

    @Override
    public String verify(FileEntry entry) {
        if (exitCode == 0) {
            return null;
        }
        String name = Pattern.quote(EntrySupport.toNative(entry.getRelativePath()));
        Pattern damaged = Pattern.compile("^\\s*" + name + "\\s+-\\s+(.+)$");
        Pattern ok = Pattern.compile("(^|\\s)" + name + "\\s+(\\d{1,3}%\\s*)?OK$");
        for (String line : lines) {
            Matcher m = damaged.matcher(line);
            if (m.matches()) {
                entryProblemFound = true;
                return m.group(1).strip();
            }
        }
        if (lines.stream().anyMatch(l -> ok.matcher(l).find())) {
            return null;
        }
        entryProblemFound = true;
        return "запис не пройшов перевірку";
    }

    @Override
    public String archiveError() {
        if (exitCode == 0 || entryProblemFound) {
            return null;
        }
        List<String> meaningful = lines.stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
        String tail = String.join("\n", meaningful.subList(Math.max(0, meaningful.size() - 3), meaningful.size()));
        return exitDescription + (tail.isEmpty() ? "" : ":\n" + tail);
    }
}
